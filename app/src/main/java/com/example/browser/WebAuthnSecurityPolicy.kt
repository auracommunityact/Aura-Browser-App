package com.example.browser

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.autofill.AutofillManager
import com.example.BuildConfig

/**
 * Real-time inspection of Android device & VEYRA Browser capabilities for WebAuthn / Passkeys,
 * Android Credential Manager, FIDO2, Device Biometrics / Screen Lock, and Autofill.
 */
data class PasskeyCapabilityReport(
    val androidApiLevel: Int,
    val credentialManagerApiAvailable: Boolean,
    val setOriginPermissionDeclared: Boolean,
    val fido2LibraryAvailable: Boolean,
    val geckoActivityDelegateBound: Boolean,
    val deviceScreenLockConfigured: Boolean,
    val autofillSupported: Boolean,
    val autofillEnabled: Boolean,
    val httpsOnlyEnabled: Boolean,
    val packageName: String,
    val credentialManagerFeatureSupported: Boolean = credentialManagerApiAvailable
) {
    val summaryLabel: String
        get() = when {
            !deviceScreenLockConfigured -> "Screen lock required for device passkeys"
            geckoActivityDelegateBound && credentialManagerApiAvailable && credentialManagerFeatureSupported && setOriginPermissionDeclared ->
                "WebAuthn + Android Credential Manager active"
            geckoActivityDelegateBound && fido2LibraryAvailable ->
                "WebAuthn + FIDO2 bridge active"
            else -> "WebAuthn bridge initializing"
        }

    val privilegedBrowserAllowlistNotice: String
        get() = "On Android, Google Password Manager and Play Services FIDO2 enforce a privileged-browser allowlist " +
            "for third-party browsers calling setOrigin(). Package \"$packageName\" must be registered with Google " +
            "(or enabled in your chosen third-party passkey provider's privileged browser list) for cross-origin " +
            "passkey requests to be trusted by that provider."
}

enum class WebAuthnErrorKind {
    USER_CANCELLED,
    PRIVILEGED_ALLOWLIST_OR_ORIGIN_DENIED,
    INSECURE_CONTEXT,
    UNSUPPORTED_AUTHENTICATOR,
    NO_CREDENTIALS_FOUND,
    INVALID_STATE_OR_CREDENTIAL,
    ACTIVITY_UNAVAILABLE,
    NETWORK_OR_TIMEOUT,
    UNKNOWN
}

data class WebAuthnClassifiedError(
    val kind: WebAuthnErrorKind,
    val userMessage: String,
    val suggestCustomTabFallback: Boolean
)

/**
 * Security validation, capability reporting, and error classification for WebAuthn / Passkeys,
 * Google 2-Step Verification, and Password Manager Autofill.
 */
object WebAuthnSecurityPolicy {

    const val PERMISSION_CREDENTIAL_MANAGER_SET_ORIGIN =
        "android.permission.CREDENTIAL_MANAGER_SET_ORIGIN"

    const val FEATURE_CREDENTIALS = "android.software.credentials"

    private val ipv4Regex = Regex("^\\d{1,3}(\\.\\d{1,3}){3}$")
    private val publicSuffixBlockedSingleLabels = setOf(
        "com", "org", "net", "edu", "gov", "io", "co", "app", "dev", "ai", "in", "uk", "de", "jp", "fr"
    )

    /**
     * Inspects live device and browser capabilities without fabricating any status.
     */
    fun inspectCapabilities(
        context: Context,
        httpsOnlyEnabled: Boolean,
        activityDelegateBound: Boolean
    ): PasskeyCapabilityReport {
        val apiLevel = Build.VERSION.SDK_INT
        val credManFeature = apiLevel >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
            runCatching { context.packageManager.hasSystemFeature(FEATURE_CREDENTIALS) }.getOrDefault(false)
        val credManAvailable = apiLevel >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
            runCatching { context.getSystemService("credential") != null }.getOrDefault(false)

        val setOriginDeclared = hasDeclaredPermission(context, PERMISSION_CREDENTIAL_MANAGER_SET_ORIGIN)
        val fido2Available = runCatching {
            Class.forName("com.google.android.gms.fido.Fido")
            true
        }.getOrDefault(false)

        val keyguard = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val isDeviceSecure = runCatching { keyguard?.isDeviceSecure == true }.getOrDefault(false)

        var autofillSupported = false
        var autofillEnabled = false
        if (apiLevel >= Build.VERSION_CODES.O) {
            val afm = context.getSystemService(AutofillManager::class.java)
            autofillSupported = runCatching { afm?.isAutofillSupported == true }.getOrDefault(false)
            autofillEnabled = runCatching { afm?.isEnabled == true }.getOrDefault(false)
        }

        return PasskeyCapabilityReport(
            androidApiLevel = apiLevel,
            credentialManagerApiAvailable = credManAvailable,
            setOriginPermissionDeclared = setOriginDeclared,
            fido2LibraryAvailable = fido2Available,
            geckoActivityDelegateBound = activityDelegateBound,
            deviceScreenLockConfigured = isDeviceSecure,
            autofillSupported = autofillSupported,
            autofillEnabled = autofillEnabled,
            httpsOnlyEnabled = httpsOnlyEnabled,
            packageName = context.packageName.ifBlank { BuildConfig.APPLICATION_ID },
            credentialManagerFeatureSupported = credManFeature
        )
    }

    /**
     * Checks whether the WebAuthn origin satisfies W3C Secure Context rules:
     * HTTPS is required for all public origins; HTTP is permitted strictly for localhost/loopback.
     */
    fun isSecureWebAuthnOrigin(rawOriginUrl: String?): Boolean {
        if (rawOriginUrl.isNullOrBlank()) return false
        val uri = runCatching { Uri.parse(rawOriginUrl.trim()) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase() ?: return false
        val host = uri.host?.lowercase()?.trimEnd('.') ?: return false
        if (host.isBlank()) return false
        return when (scheme) {
            "https" -> true
            "http" -> host == "localhost" || host == "127.0.0.1" || host == "::1" || host == "[::1]"
            else -> false
        }
    }

    /**
     * Validates a WebAuthn Relying Party ID (`rpId`) against the requesting website's origin
     * following W3C WebAuthn Level 2 / 3 rules:
     * 1. Origin must be a Secure Context (`https://` or `http://localhost`).
     * 2. IP addresses are not valid RP IDs for public domains.
     * 3. `rpId` must equal the origin host or be a registrable dot-separated parent suffix of it.
     * 4. Bare top-level / single-label public suffixes (e.g. "com", "org") are rejected.
     */
    fun isValidRelyingPartyId(rawOriginUrl: String?, rawRpId: String?): Boolean {
        if (!isSecureWebAuthnOrigin(rawOriginUrl)) return false
        val originHost = runCatching {
            Uri.parse(rawOriginUrl!!.trim()).host?.lowercase()?.trimEnd('.')
        }.getOrNull().orEmpty()
        val rpId = rawRpId?.trim()?.lowercase()?.trimEnd('.').orEmpty()
        if (originHost.isBlank() || rpId.isBlank()) return false
        if (rpId.contains("/") || rpId.contains(":") || rpId.contains(" ")) return false

        // Reject raw IP literals as RP IDs
        if (isIpAddressLiteral(originHost) || isIpAddressLiteral(rpId)) return false

        // Exact localhost match is permitted for local development
        if (originHost == "localhost" && rpId == "localhost") return true

        // Reject single-label domains/public suffixes like "com" or "google"
        if (!rpId.contains(".") || rpId in publicSuffixBlockedSingleLabels) return false

        // Exact host match or dot-boundary parent domain suffix match
        return originHost == rpId || originHost.endsWith(".$rpId")
    }

    /**
     * Classifies a WebAuthn / Credential Manager / FIDO2 failure into a safe, honest
     * user-facing message without exposing any cryptographic payload or secret.
     */
    fun classifyError(error: Throwable?): WebAuthnClassifiedError {
        val rawName = error?.javaClass?.simpleName.orEmpty().lowercase()
        val rawMsg = error?.message.orEmpty().lowercase()
        val combined = "$rawName $rawMsg"

        return when {
            error is java.util.concurrent.CancellationException ||
                combined.contains("cancel") ||
                combined.contains("abort_err") ||
                combined.contains("user_canceled") -> WebAuthnClassifiedError(
                kind = WebAuthnErrorKind.USER_CANCELLED,
                userMessage = "Passkey verification was cancelled.",
                suggestCustomTabFallback = false
            )

            error is SecurityException ||
                combined.contains("set_origin") ||
                combined.contains("not_allowed_err") ||
                combined.contains("privileged") ||
                combined.contains("calling package") ||
                combined.contains("not allowlisted") ||
                combined.contains("relying party") ||
                combined.contains("invalid rpid") -> WebAuthnClassifiedError(
                kind = WebAuthnErrorKind.PRIVILEGED_ALLOWLIST_OR_ORIGIN_DENIED,
                userMessage = "Your password manager did not trust this browser package for passkey origin verification. You can switch passkey provider in Android Settings or continue in a Chrome Custom Tab.",
                suggestCustomTabFallback = true
            )

            combined.contains("insecure") || combined.contains("https") -> WebAuthnClassifiedError(
                kind = WebAuthnErrorKind.INSECURE_CONTEXT,
                userMessage = "Passkeys require a secure HTTPS connection.",
                suggestCustomTabFallback = false
            )

            combined.contains("nocredential") ||
                combined.contains("no_credential") ||
                combined.contains("no credential") ||
                combined.contains("no_create_options") ||
                combined.contains("no passkey") -> WebAuthnClassifiedError(
                kind = WebAuthnErrorKind.NO_CREDENTIALS_FOUND,
                userMessage = "No saved passkey was found for this website. You can register a passkey or sign in another way.",
                suggestCustomTabFallback = false
            )

            error is android.content.ActivityNotFoundException ||
                combined.contains("not_supported_err") ||
                combined.contains("play services") ||
                (combined.contains("fido") && combined.contains("unavailable")) ||
                combined.contains("unsupported") -> WebAuthnClassifiedError(
                kind = WebAuthnErrorKind.UNSUPPORTED_AUTHENTICATOR,
                userMessage = "No compatible passkey or security key provider was available on this device.",
                suggestCustomTabFallback = true
            )

            error is IllegalStateException && (
                combined.contains("activity") ||
                    combined.contains("launcher") ||
                    combined.contains("destroyed") ||
                    combined.contains("background")
                ) -> WebAuthnClassifiedError(
                kind = WebAuthnErrorKind.ACTIVITY_UNAVAILABLE,
                userMessage = "Passkey prompt could not open right now. Return to the browser tab and try again.",
                suggestCustomTabFallback = false
            )

            combined.contains("invalid_state") || combined.contains("constraint") -> WebAuthnClassifiedError(
                kind = WebAuthnErrorKind.INVALID_STATE_OR_CREDENTIAL,
                userMessage = "This passkey is already registered or cannot be used for this account.",
                suggestCustomTabFallback = false
            )

            error is android.content.IntentSender.SendIntentException ||
                combined.contains("timeout") ||
                combined.contains("timed out") ||
                combined.contains("network") -> WebAuthnClassifiedError(
                kind = WebAuthnErrorKind.NETWORK_OR_TIMEOUT,
                userMessage = "Passkey verification timed out or could not open. Please try again.",
                suggestCustomTabFallback = false
            )

            else -> WebAuthnClassifiedError(
                kind = WebAuthnErrorKind.UNKNOWN,
                userMessage = "Passkey verification could not be completed. You can retry or use another sign-in method.",
                suggestCustomTabFallback = false
            )
        }
    }

    /**
     * Opens Android's system Autofill / Password & Passkey provider settings safely.
     */
    fun openSystemAutofillAndPasskeySettings(context: Context): Boolean {
        val candidates = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                add(
                    Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE).apply {
                        data = Uri.parse("package:${context.packageName}")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                )
            }
            add(
                Intent(Settings.ACTION_PRIVACY_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
            add(
                Intent(Settings.ACTION_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        }
        for (intent in candidates) {
            val launched = runCatching {
                context.startActivity(intent)
                true
            }.getOrDefault(false)
            if (launched) return true
        }
        return false
    }

    private fun hasDeclaredPermission(context: Context, permissionName: String): Boolean {
        return runCatching {
            val pm = context.packageManager
            val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
            }
            pkgInfo.requestedPermissions?.contains(permissionName) == true
        }.getOrDefault(false)
    }

    private fun isIpAddressLiteral(host: String): Boolean {
        val cleaned = host.removePrefix("[").removeSuffix("]")
        if (cleaned.contains(":")) return true // IPv6 literal
        if (!ipv4Regex.matches(cleaned)) return false
        return cleaned.split('.').all { part ->
            val n = part.toIntOrNull()
            n != null && n in 0..255
        }
    }
}
