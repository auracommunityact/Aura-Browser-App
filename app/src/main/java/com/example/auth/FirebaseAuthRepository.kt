package com.example.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.os.Build
import android.util.Base64
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.example.BuildConfig
import com.example.R
import com.example.search.SearchManager
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.google.firebase.Firebase
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import com.google.firebase.auth.userProfileChangeRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.security.MessageDigest

/**
 * Production Firebase Authentication + Jetpack Credential Manager repository for VEYRA Browser.
 *
 * Security guarantees:
 * - Never logs passwords, ID tokens, or raw OAuth credentials.
 * - Never stores plaintext passwords locally.
 * - Uses Android Jetpack Credential Manager with a single credential option per request.
 * - Preserves persistent sessions across restarts and handles network interruptions gracefully.
 */
class FirebaseAuthRepository(
    private val appContext: Context
) : AuthRepository {

    companion object {
        private const val TAG = "VeyraAuthRepo"
        private const val RESET_EMAIL_GENERIC_MESSAGE =
            "If an account exists for that email address, password reset instructions have been sent."
        private val PLAY_ERROR_CODE_REGEX = Regex("\\[(\\d{1,6})]")
        private const val MAX_UI_REASON_LEN = 80
    }

    private val signingCertSha1: String by lazy { resolveSigningCertSha1() }
    private val appVersionTag: String = "${BuildConfig.VERSION_NAME}(${BuildConfig.VERSION_CODE})"

    private fun getFirebaseAuth(): FirebaseAuth? = try {
        Firebase.auth
    } catch (e: Throwable) {
        Log.e(TAG, "stage=firebase_init_failed errorClass=${e.javaClass.simpleName}")
        null
    }

    override val currentUser: AuthUserProfile?
        get() = getFirebaseAuth()?.currentUser?.toAuthUserProfile()

    override fun observeAuthState(): Flow<AuthUserProfile?> = callbackFlow {
        val auth = getFirebaseAuth()
        if (auth == null) {
            trySend(null)
            close()
            return@callbackFlow
        }
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            trySend(firebaseAuth.currentUser?.toAuthUserProfile())
        }
        auth.addAuthStateListener(listener)
        trySend(auth.currentUser?.toAuthUserProfile())
        awaitClose {
            auth.removeAuthStateListener(listener)
        }
    }

    override suspend fun signInWithGoogle(activityContext: Context): AuthActionResult {
        if (!SearchManager.isNetworkAvailable(appContext)) {
            Log.w(TAG, "stage=google_start aborted=offline")
            return AuthActionResult.Failure("You appear to be offline. Connect to the internet to continue with Google.")
        }
        val auth = getFirebaseAuth()
            ?: return AuthActionResult.Failure("Authentication service is not configured for this build.")

        val webClientId = resolveWebClientId()
            ?: run {
                Log.e(TAG, "stage=web_client_id_missing pkg=${appContext.packageName}")
                return AuthActionResult.Failure(
                    "Google Sign-In is missing its Web Client ID configuration. Check Firebase setup."
                )
            }

        val resolvedContext = findActivity(activityContext) ?: activityContext
        val isActivity = resolvedContext is Activity
        val firebaseProjectId = runCatching { auth.app.options.projectId }.getOrNull().orEmpty()
        Log.i(
            TAG,
            "stage=google_start pkg=${appContext.packageName} ver=$appVersionTag " +
                "certSha1=$signingCertSha1 project=$firebaseProjectId " +
                "isActivity=$isActivity webClientIdHint=${maskClientId(webClientId)} " +
                "validWebClientIdFormat=${webClientId.endsWith(".apps.googleusercontent.com")}"
        )

        val credentialManager = CredentialManager.create(resolvedContext)
        val signInOption = GetSignInWithGoogleOption.Builder(webClientId).build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(signInOption)
            .build()

        return try {
            Log.i(TAG, "stage=credential_manager_request flow=explicit ver=$appVersionTag")
            val response = credentialManager.getCredential(
                request = request,
                context = resolvedContext
            )
            exchangeGoogleCredential(auth, response.credential, webClientId, flow = "explicit")
        } catch (e: CancellationException) {
            throw e
        } catch (e: GetCredentialCancellationException) {
            val rawMessage = sanitizeDiagnosticMessage(e.errorMessage?.toString() ?: e.message)
            val embeddedCode = extractPlayErrorCode(rawMessage)
            val isRealPlayError = embeddedCode != null || isDeveloperOrConfigError(rawMessage)
            Log.w(
                TAG,
                "stage=credential_cancelled flow=explicit ver=$appVersionTag " +
                    "certSha1=$signingCertSha1 class=${e.javaClass.simpleName} type=${e.type} " +
                    "errorCode=${embeddedCode ?: "none"} isRealError=$isRealPlayError msg=$rawMessage"
            )
            if (isRealPlayError) {
                val codeSuffix = embeddedCode?.let { " [$it]" } ?: ""
                val reasonSuffix = formatCompactReason(rawMessage, embeddedCode)
                AuthActionResult.Failure(
                    "Google sign-in could not be completed$codeSuffix$reasonSuffix. Please try again."
                )
            } else {
                AuthActionResult.Cancelled
            }
        } catch (e: NoCredentialException) {
            val rawMessage = sanitizeDiagnosticMessage(e.errorMessage?.toString() ?: e.message)
            Log.w(
                TAG,
                "stage=no_credential flow=explicit ver=$appVersionTag certSha1=$signingCertSha1 " +
                    "class=${e.javaClass.simpleName} type=${e.type} msg=$rawMessage"
            )
            AuthActionResult.Failure("No Google account is available on this device. Add a Google account in Android Settings or sign in with email.")
        } catch (e: GetCredentialException) {
            val rawMessage = sanitizeDiagnosticMessage(e.errorMessage?.toString() ?: e.message)
            val embeddedCode = extractPlayErrorCode(rawMessage)
            val codeTag = embeddedCode?.let { " [$it]" }
                ?: " (${e.type.substringAfterLast('.')})"
            val reasonSuffix = formatCompactReason(rawMessage, embeddedCode)
            Log.e(
                TAG,
                "stage=credential_error flow=explicit ver=$appVersionTag certSha1=$signingCertSha1 " +
                    "class=${e.javaClass.simpleName} type=${e.type} " +
                    "errorCode=${embeddedCode ?: "none"} " +
                    "cause=${e.cause?.javaClass?.simpleName ?: "none"} msg=$rawMessage"
            )
            AuthActionResult.Failure("Google sign-in could not be completed$codeTag$reasonSuffix. Please try again.")
        } catch (e: GoogleIdTokenParsingException) {
            Log.e(
                TAG,
                "stage=id_token_parse_error flow=explicit ver=$appVersionTag " +
                    "class=${e.javaClass.simpleName} cause=${e.cause?.javaClass?.simpleName ?: "none"} " +
                    "msg=${sanitizeDiagnosticMessage(e.message)}"
            )
            AuthActionResult.Failure("Received an invalid Google sign-in response. Please try again.")
        } catch (e: Exception) {
            logAuthException(stage = "firebase_sign_in", flow = "explicit", error = e)
            AuthActionResult.Failure(mapAuthException(e, isGoogleFlow = true))
        }
    }

    override suspend fun attemptSilentGoogleSignIn(activityContext: Context): AuthActionResult {
        val auth = getFirebaseAuth() ?: return AuthActionResult.Cancelled
        if (auth.currentUser != null) {
            return AuthActionResult.Success(auth.currentUser?.toAuthUserProfile())
        }
        if (!SearchManager.isNetworkAvailable(appContext)) {
            return AuthActionResult.Cancelled
        }
        val webClientId = resolveWebClientId() ?: return AuthActionResult.Cancelled
        val resolvedContext = findActivity(activityContext) ?: activityContext

        val credentialManager = CredentialManager.create(resolvedContext)
        val googleIdOption = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(true)
            .setServerClientId(webClientId)
            .setAutoSelectEnabled(true)
            .build()

        val request = GetCredentialRequest.Builder()
            .addCredentialOption(googleIdOption)
            .build()

        return try {
            Log.i(
                TAG,
                "stage=credential_manager_request flow=silent ver=$appVersionTag " +
                    "certSha1=$signingCertSha1 isActivity=${resolvedContext is Activity}"
            )
            val response = credentialManager.getCredential(
                request = request,
                context = resolvedContext
            )
            exchangeGoogleCredential(auth, response.credential, webClientId, flow = "silent")
        } catch (e: CancellationException) {
            throw e
        } catch (e: GetCredentialCancellationException) {
            val rawMessage = sanitizeDiagnosticMessage(e.errorMessage?.toString() ?: e.message)
            Log.d(
                TAG,
                "stage=credential_cancelled flow=silent ver=$appVersionTag " +
                    "class=${e.javaClass.simpleName} type=${e.type} " +
                    "errorCode=${extractPlayErrorCode(rawMessage) ?: "none"} msg=$rawMessage"
            )
            AuthActionResult.Cancelled
        } catch (_: NoCredentialException) {
            AuthActionResult.Cancelled
        } catch (e: GetCredentialException) {
            val rawMessage = sanitizeDiagnosticMessage(e.errorMessage?.toString() ?: e.message)
            Log.w(
                TAG,
                "stage=credential_error flow=silent ver=$appVersionTag certSha1=$signingCertSha1 " +
                    "class=${e.javaClass.simpleName} type=${e.type} " +
                    "errorCode=${extractPlayErrorCode(rawMessage) ?: "none"} msg=$rawMessage"
            )
            AuthActionResult.Cancelled
        } catch (e: Exception) {
            logAuthException(stage = "firebase_sign_in", flow = "silent", error = e)
            AuthActionResult.Cancelled
        }
    }

    private suspend fun exchangeGoogleCredential(
        auth: FirebaseAuth,
        credential: androidx.credentials.Credential,
        expectedWebClientId: String,
        flow: String
    ): AuthActionResult {
        Log.i(
            TAG,
            "stage=credential_received flow=$flow class=${credential.javaClass.simpleName} type=${credential.type}"
        )
        if (credential is CustomCredential &&
            credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
        ) {
            val googleIdTokenCredential = GoogleIdTokenCredential.createFrom(credential.data)
            val idToken = googleIdTokenCredential.idToken
            if (idToken.isBlank()) {
                Log.e(TAG, "stage=id_token_empty flow=$flow")
                return AuthActionResult.Failure("Received an empty Google sign-in token. Please try again.")
            }
            logSafeJwtDiagnostics(idToken = idToken, expectedWebClientId = expectedWebClientId, flow = flow)

            val firebaseCredential = GoogleAuthProvider.getCredential(idToken, null)
            Log.i(TAG, "stage=firebase_sign_in_start flow=$flow provider=${firebaseCredential.provider}")
            val authResult = auth.signInWithCredential(firebaseCredential).await()
            val user = authResult.user?.toAuthUserProfile()
                ?: run {
                    Log.e(TAG, "stage=firebase_sign_in_null_user flow=$flow")
                    return AuthActionResult.Failure("Google sign-in succeeded but no user profile was returned.")
                }
            Log.i(TAG, "stage=firebase_sign_in_success flow=$flow provider=${user.provider} verified=${user.isEmailVerified}")
            return AuthActionResult.Success(user = user, message = "Signed in as ${user.displayName.ifBlank { user.email }}")
        }
        Log.e(TAG, "stage=credential_unsupported flow=$flow type=${credential.type}")
        return AuthActionResult.Failure("Unsupported credential type returned during Google sign-in.")
    }

    override suspend fun signInWithEmail(email: String, password: String): AuthActionResult {
        if (!SearchManager.isNetworkAvailable(appContext)) {
            return AuthActionResult.Failure("You appear to be offline. Check your internet connection and try again.")
        }
        val auth = getFirebaseAuth()
            ?: return AuthActionResult.Failure("Authentication service is not configured for this build.")

        return try {
            val cleanEmail = email.trim()
            val result = auth.signInWithEmailAndPassword(cleanEmail, password).await()
            val user = result.user?.toAuthUserProfile()
                ?: return AuthActionResult.Failure("Sign-in did not return an active account.")
            AuthActionResult.Success(user = user, message = "Welcome back, ${user.displayName.ifBlank { user.email }}")
        } catch (e: Exception) {
            AuthActionResult.Failure(mapAuthException(e, isGoogleFlow = false))
        }
    }

    override suspend fun signUpWithEmail(fullName: String, email: String, password: String): AuthActionResult {
        if (!SearchManager.isNetworkAvailable(appContext)) {
            return AuthActionResult.Failure("You appear to be offline. Check your internet connection and try again.")
        }
        val auth = getFirebaseAuth()
            ?: return AuthActionResult.Failure("Authentication service is not configured for this build.")

        return try {
            val cleanEmail = email.trim()
            val cleanName = fullName.trim()
            val result = auth.createUserWithEmailAndPassword(cleanEmail, password).await()
            val firebaseUser = result.user
                ?: return AuthActionResult.Failure("Account creation did not return an active user.")
            if (cleanName.isNotEmpty()) {
                val profileUpdate = userProfileChangeRequest {
                    displayName = cleanName
                }
                runCatching { firebaseUser.updateProfile(profileUpdate).await() }
                runCatching { firebaseUser.reload().await() }
            }
            val updatedUser = (auth.currentUser ?: firebaseUser).toAuthUserProfile()
            AuthActionResult.Success(user = updatedUser, message = "Account created for ${updatedUser.displayName.ifBlank { updatedUser.email }}")
        } catch (e: Exception) {
            AuthActionResult.Failure(mapAuthException(e, isGoogleFlow = false))
        }
    }

    override suspend fun sendPasswordResetEmail(email: String): AuthActionResult {
        if (!SearchManager.isNetworkAvailable(appContext)) {
            return AuthActionResult.Failure("You appear to be offline. Connect to the internet to request a password reset.")
        }
        val auth = getFirebaseAuth()
            ?: return AuthActionResult.Failure("Authentication service is not configured for this build.")

        return try {
            auth.sendPasswordResetEmail(email.trim()).await()
            AuthActionResult.Success(message = RESET_EMAIL_GENERIC_MESSAGE)
        } catch (e: FirebaseAuthInvalidUserException) {
            // Do not expose whether an email address is registered.
            Log.i(TAG, "Password reset requested for unrecognized email")
            AuthActionResult.Success(message = RESET_EMAIL_GENERIC_MESSAGE)
        } catch (e: Exception) {
            AuthActionResult.Failure(mapAuthException(e, isGoogleFlow = false))
        }
    }

    override suspend fun signOut(): AuthActionResult = withContext(NonCancellable) {
        try {
            getFirebaseAuth()?.signOut()
            runCatching {
                val credentialManager = CredentialManager.create(appContext)
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            }.onFailure { err ->
                Log.w(TAG, "Credential Manager state clear skipped: ${err.javaClass.simpleName}")
            }
            AuthActionResult.Success(user = null, message = "You have been logged out.")
        } catch (e: Exception) {
            Log.e(TAG, "Sign-out failed: ${e.javaClass.simpleName}")
            AuthActionResult.Failure("Unable to complete logout right now. Please try again.")
        }
    }

    override suspend fun deleteAccount(): AuthActionResult {
        if (!SearchManager.isNetworkAvailable(appContext)) {
            return AuthActionResult.Failure("You appear to be offline. Connect to the internet to delete your account.")
        }
        val auth = getFirebaseAuth()
            ?: return AuthActionResult.Failure("Authentication service is not configured for this build.")
        val user = auth.currentUser
            ?: return AuthActionResult.Failure("No signed-in account found.")

        return try {
            user.delete().await()
            withContext(NonCancellable) {
                runCatching {
                    CredentialManager.create(appContext).clearCredentialState(ClearCredentialStateRequest())
                }
            }
            AuthActionResult.Success(user = null, message = "Your VEYRA account has been permanently deleted.")
        } catch (e: FirebaseAuthRecentLoginRequiredException) {
            AuthActionResult.Failure(
                message = "For your security, please log out and sign in again before deleting your account.",
                requiresRecentLogin = true
            )
        } catch (e: Exception) {
            AuthActionResult.Failure(mapAuthException(e, isGoogleFlow = false))
        }
    }

    override suspend fun refreshSession(): AuthActionResult {
        val auth = getFirebaseAuth() ?: return AuthActionResult.Success(null)
        val user = auth.currentUser ?: return AuthActionResult.Success(null)
        if (!SearchManager.isNetworkAvailable(appContext)) {
            // Preserve persisted session while offline
            return AuthActionResult.Success(user.toAuthUserProfile())
        }
        return try {
            user.reload().await()
            AuthActionResult.Success(auth.currentUser?.toAuthUserProfile())
        } catch (e: FirebaseAuthInvalidUserException) {
            Log.w(TAG, "Persisted session invalidated by server: ${e.errorCode}")
            signOut()
            AuthActionResult.Failure("Your session expired. Please sign in again.")
        } catch (e: FirebaseNetworkException) {
            AuthActionResult.Success(user.toAuthUserProfile())
        } catch (e: Exception) {
            Log.w(TAG, "Session refresh skipped: ${e.javaClass.simpleName}")
            AuthActionResult.Success(user.toAuthUserProfile())
        }
    }

    override suspend fun updateDisplayName(displayName: String): AuthActionResult {
        val cleanName = displayName.trim()
        val validationError = AuthValidator.validateFullName(cleanName)
        if (validationError != null) {
            return AuthActionResult.Failure(validationError)
        }
        if (!SearchManager.isNetworkAvailable(appContext)) {
            return AuthActionResult.Failure("You appear to be offline. Connect to the internet to update your profile.")
        }
        val auth = getFirebaseAuth()
            ?: return AuthActionResult.Failure("Authentication service is not configured for this build.")
        val user = auth.currentUser
            ?: return AuthActionResult.Failure("Sign in to update your profile.")

        return try {
            val request = userProfileChangeRequest {
                this.displayName = cleanName
            }
            user.updateProfile(request).await()
            runCatching { user.reload().await() }
            val updated = (auth.currentUser ?: user).toAuthUserProfile()
            AuthActionResult.Success(user = updated, message = "Profile updated.")
        } catch (e: Exception) {
            AuthActionResult.Failure(mapAuthException(e, isGoogleFlow = false))
        }
    }

    private fun resolveWebClientId(): String? {
        return runCatching {
            appContext.getString(R.string.default_web_client_id).trim()
        }.getOrNull()?.takeIf { it.isNotBlank() && !it.startsWith("YOUR_") }
    }

    private fun mapAuthException(error: Exception, isGoogleFlow: Boolean): String {
        return when (error) {
            is FirebaseNetworkException -> "Network connection failed. Check your internet connection and try again."
            is FirebaseAuthWeakPasswordException -> "Choose a stronger password with at least 8 characters."
            is FirebaseAuthUserCollisionException -> "An account with this email already exists. Try logging in instead."
            is FirebaseAuthInvalidCredentialsException -> {
                if (isGoogleFlow) {
                    "Google authentication credentials could not be verified (${error.errorCode}). Please try again."
                } else {
                    "Incorrect email or password. Please check your details and try again."
                }
            }
            is FirebaseAuthInvalidUserException -> {
                when (error.errorCode) {
                    "ERROR_USER_DISABLED" -> "This account has been disabled. Contact support for help."
                    else -> "Incorrect email or password. Please check your details and try again."
                }
            }
            is FirebaseAuthException -> {
                when (error.errorCode) {
                    "ERROR_INVALID_EMAIL" -> "Enter a valid email address."
                    "ERROR_TOO_MANY_REQUESTS" -> "Too many attempts. Please wait a moment and try again."
                    "ERROR_OPERATION_NOT_ALLOWED" -> if (isGoogleFlow) {
                        "Google Sign-In is not yet enabled in Firebase Console."
                    } else {
                        "Email & Password sign-in is not yet enabled in Firebase Console."
                    }
                    "ERROR_ACCOUNT_EXISTS_WITH_DIFFERENT_CREDENTIAL" ->
                        "An account already exists with this email using a different sign-in method."
                    else -> "Authentication failed (${error.errorCode}). Please try again."
                }
            }
            else -> "Unable to complete authentication right now. Please try again."
        }
    }

    private fun findActivity(context: Context): Activity? {
        var current: Context? = context
        var depth = 0
        while (current is ContextWrapper && depth < 12) {
            if (current is Activity) return current
            val base = current.baseContext
            if (base === current) break
            current = base
            depth++
        }
        return current as? Activity
    }

    private fun maskClientId(clientId: String): String {
        val clean = clientId.trim()
        return if (clean.length > 26) {
            "${clean.take(10)}...${clean.takeLast(14)}"
        } else {
            clean
        }
    }

    private fun extractPlayErrorCode(message: String): String? {
        return PLAY_ERROR_CODE_REGEX.find(message)?.groupValues?.getOrNull(1)
    }

    private fun isDeveloperOrConfigError(message: String): Boolean {
        val lower = message.lowercase()
        return lower.contains("developer") ||
            lower.contains("reauth") ||
            lower.contains("mismatch") ||
            lower.contains("unregistered") ||
            lower.contains("not configured") ||
            lower.contains("not set up") ||
            lower.contains("invalid") ||
            lower.contains("error")
    }

    private fun formatCompactReason(sanitizedMessage: String, embeddedCode: String?): String {
        if (sanitizedMessage.isBlank() || sanitizedMessage == "none") return ""
        var cleaned = sanitizedMessage.trim()
        if (!embeddedCode.isNullOrBlank()) {
            cleaned = cleaned.replaceFirst(Regex("^\\[$embeddedCode]\\s*"), "")
        }
        cleaned = cleaned
            .replace(Regex("\\s+"), " ")
            .trim()
            .trimEnd('.')
        if (cleaned.isBlank()) return ""
        val shortened = if (cleaned.length > MAX_UI_REASON_LEN) {
            cleaned.take(MAX_UI_REASON_LEN).trimEnd() + "…"
        } else {
            cleaned
        }
        return ": $shortened"
    }

    private fun resolveSigningCertSha1(): String {
        return runCatching {
            val pm = appContext.packageManager
            val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val info = pm.getPackageInfo(
                    appContext.packageName,
                    PackageManager.GET_SIGNING_CERTIFICATES
                )
                val signingInfo = info.signingInfo
                when {
                    signingInfo == null -> null
                    signingInfo.hasMultipleSigners() -> signingInfo.apkContentsSigners
                    else -> signingInfo.signingCertificateHistory
                }
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(
                    appContext.packageName,
                    PackageManager.GET_SIGNATURES
                ).signatures
            }
            if (signatures.isNullOrEmpty()) return@runCatching "unavailable"
            val digest = MessageDigest.getInstance("SHA-1")
            signatures.take(3).joinToString(",") { sig ->
                digest.reset()
                digest.digest(sig.toByteArray())
                    .joinToString(":") { byte -> "%02X".format(byte) }
            }
        }.getOrElse { err ->
            "unavailable:${err.javaClass.simpleName}"
        }
    }

    private fun sanitizeDiagnosticMessage(raw: String?): String {
        if (raw.isNullOrBlank()) return "none"
        // Redact email addresses or JWT-like strings if a provider ever echoes one back
        return raw
            .replace(Regex("eyJ[A-Za-z0-9_\\-]+\\.[A-Za-z0-9_\\-]+\\.[A-Za-z0-9_\\-]*"), "[REDACTED_JWT]")
            .replace(Regex("[A-Za-z0-9._%+\\-]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,}"), "[REDACTED_EMAIL]")
            .take(180)
    }

    private fun logSafeJwtDiagnostics(
        idToken: String,
        expectedWebClientId: String,
        flow: String
    ) {
        val parts = idToken.split('.')
        if (parts.size != 3) {
            Log.w(TAG, "stage=id_token_extracted flow=$flow validSegments=false segmentCount=${parts.size} tokenLen=${idToken.length}")
            return
        }
        runCatching {
            val payloadBytes = Base64.decode(parts[1], Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
            val payload = JSONObject(String(payloadBytes, Charsets.UTF_8))
            val iss = payload.optString("iss", "missing")
            val aud = payload.optString("aud", "")
            val azpPresent = payload.optString("azp", "").isNotBlank()
            val expSeconds = payload.optLong("exp", 0L)
            val nowSeconds = System.currentTimeMillis() / 1000L
            val clockDelta = if (expSeconds > 0L) expSeconds - nowSeconds else Long.MIN_VALUE
            Log.i(
                TAG,
                "stage=id_token_extracted flow=$flow validSegments=true tokenLen=${idToken.length} " +
                    "iss=$iss audMatchesWebClientId=${aud == expectedWebClientId} " +
                    "audHint=${if (aud.isNotBlank()) maskClientId(aud) else "missing"} " +
                    "azpPresent=$azpPresent expRemainingSec=$clockDelta"
            )
        }.onFailure { err ->
            Log.w(TAG, "stage=id_token_extracted flow=$flow validSegments=true payloadDecodeFailed=${err.javaClass.simpleName}")
        }
    }

    private fun logAuthException(stage: String, flow: String, error: Exception) {
        val code = (error as? FirebaseAuthException)?.errorCode ?: "none"
        Log.e(
            TAG,
            "stage=$stage flow=$flow ver=$appVersionTag certSha1=$signingCertSha1 " +
                "errorClass=${error.javaClass.simpleName} " +
                "firebaseCode=$code cause=${error.cause?.javaClass?.simpleName ?: "none"} " +
                "msg=${sanitizeDiagnosticMessage(error.message)}"
        )
    }

    private fun FirebaseUser.toAuthUserProfile(): AuthUserProfile {
        val providerIds = providerData.map { it.providerId }.toSet()
        val hasGoogle = GoogleAuthProvider.PROVIDER_ID in providerIds
        val hasPassword = EmailAuthProvider.PROVIDER_ID in providerIds
        val provider = when {
            hasGoogle && hasPassword -> AuthProviderType.MULTIPLE
            hasGoogle -> AuthProviderType.GOOGLE
            hasPassword -> AuthProviderType.EMAIL_PASSWORD
            else -> AuthProviderType.UNKNOWN
        }
        return AuthUserProfile(
            uid = uid,
            displayName = displayName.orEmpty().trim(),
            email = email.orEmpty().trim(),
            photoUrl = photoUrl?.toString(),
            provider = provider,
            isEmailVerified = isEmailVerified
        )
    }
}
