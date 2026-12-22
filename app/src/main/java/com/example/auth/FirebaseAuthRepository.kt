package com.example.auth

import android.content.Context
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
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
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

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
    }

    private fun getFirebaseAuth(): FirebaseAuth? = try {
        Firebase.auth
    } catch (e: Throwable) {
        Log.e(TAG, "FirebaseAuth unavailable: ${e.javaClass.simpleName}")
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
            return AuthActionResult.Failure("You appear to be offline. Connect to the internet to continue with Google.")
        }
        val auth = getFirebaseAuth()
            ?: return AuthActionResult.Failure("Authentication service is not configured for this build.")

        val webClientId = resolveWebClientId()
            ?: return AuthActionResult.Failure(
                "Google Sign-In is missing its Web Client ID configuration. Check Firebase setup."
            )

        val credentialManager = CredentialManager.create(activityContext)
        val signInOption = GetSignInWithGoogleOption.Builder(webClientId).build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(signInOption)
            .build()

        return try {
            val response = credentialManager.getCredential(
                request = request,
                context = activityContext
            )
            exchangeGoogleCredential(auth, response.credential)
        } catch (e: GetCredentialCancellationException) {
            Log.w(TAG, "Google sign-in cancelled by user")
            AuthActionResult.Cancelled
        } catch (e: NoCredentialException) {
            Log.w(TAG, "No Google credentials available: ${e.javaClass.simpleName}")
            AuthActionResult.Failure("No Google account is available on this device. Add a Google account in Android Settings or sign in with email.")
        } catch (e: GetCredentialException) {
            Log.e(TAG, "Credential Manager error: ${e.type}")
            AuthActionResult.Failure("Google sign-in could not be completed. Please try again.")
        } catch (e: GoogleIdTokenParsingException) {
            Log.e(TAG, "Failed to parse Google ID token credential")
            AuthActionResult.Failure("Received an invalid Google sign-in response. Please try again.")
        } catch (e: Exception) {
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

        val credentialManager = CredentialManager.create(activityContext)
        val googleIdOption = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(true)
            .setServerClientId(webClientId)
            .setAutoSelectEnabled(true)
            .build()

        val request = GetCredentialRequest.Builder()
            .addCredentialOption(googleIdOption)
            .build()

        return try {
            val response = credentialManager.getCredential(
                request = request,
                context = activityContext
            )
            exchangeGoogleCredential(auth, response.credential)
        } catch (_: GetCredentialCancellationException) {
            AuthActionResult.Cancelled
        } catch (_: NoCredentialException) {
            AuthActionResult.Cancelled
        } catch (_: Exception) {
            AuthActionResult.Cancelled
        }
    }

    private suspend fun exchangeGoogleCredential(
        auth: FirebaseAuth,
        credential: androidx.credentials.Credential
    ): AuthActionResult {
        if (credential is CustomCredential &&
            credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
        ) {
            val googleIdTokenCredential = GoogleIdTokenCredential.createFrom(credential.data)
            val firebaseCredential = GoogleAuthProvider.getCredential(googleIdTokenCredential.idToken, null)
            val authResult = auth.signInWithCredential(firebaseCredential).await()
            val user = authResult.user?.toAuthUserProfile()
                ?: return AuthActionResult.Failure("Google sign-in succeeded but no user profile was returned.")
            return AuthActionResult.Success(user = user, message = "Signed in as ${user.displayName.ifBlank { user.email }}")
        }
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
                    "Google authentication credentials could not be verified. Please try again."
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
