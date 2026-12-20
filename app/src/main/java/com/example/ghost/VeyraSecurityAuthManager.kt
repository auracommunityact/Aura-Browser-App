package com.example.ghost

import android.app.KeyguardManager
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.util.Base64
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

enum class BiometricAvailability {
    AVAILABLE,
    NONE_ENROLLED,
    NO_HARDWARE,
    TEMPORARILY_UNAVAILABLE
}

sealed interface AuthOutcome {
    data object Success : AuthOutcome
    data object Cancelled : AuthOutcome
    data class Failed(val message: String, val retryAfterSeconds: Int = 0) : AuthOutcome
    data class HardwareUnavailable(val message: String) : AuthOutcome
}

/**
 * Abstraction over AndroidX [BiometricPrompt] so production uses real hardware biometrics /
 * device credential and JVM/Robolectric tests can inject deterministic auth outcomes.
 */
interface BiometricAuthenticator {
    fun getAvailability(context: Context): BiometricAvailability
    fun canUseDeviceCredential(context: Context): Boolean
    fun authenticate(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        negativeButtonText: String,
        allowDeviceCredentialFallback: Boolean,
        onResult: (AuthOutcome) -> Unit
    )
}

object AndroidXBiometricAuthenticator : BiometricAuthenticator {
    private const val BIOMETRIC_AUTHENTICATORS =
        BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.BIOMETRIC_WEAK

    override fun getAvailability(context: Context): BiometricAvailability {
        val manager = BiometricManager.from(context.applicationContext)
        return when (manager.canAuthenticate(BIOMETRIC_AUTHENTICATORS)) {
            BiometricManager.BIOMETRIC_SUCCESS -> BiometricAvailability.AVAILABLE
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> BiometricAvailability.NONE_ENROLLED
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE,
            BiometricManager.BIOMETRIC_ERROR_UNSUPPORTED -> BiometricAvailability.NO_HARDWARE
            else -> BiometricAvailability.TEMPORARILY_UNAVAILABLE
        }
    }

    override fun canUseDeviceCredential(context: Context): Boolean {
        val appCtx = context.applicationContext
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            BiometricManager.from(appCtx).canAuthenticate(BiometricManager.Authenticators.DEVICE_CREDENTIAL) ==
                BiometricManager.BIOMETRIC_SUCCESS
        } else {
            val km = appCtx.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
            runCatching { km?.isDeviceSecure == true }.getOrDefault(false)
        }
    }

    override fun authenticate(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        negativeButtonText: String,
        allowDeviceCredentialFallback: Boolean,
        onResult: (AuthOutcome) -> Unit
    ) {
        val availability = getAvailability(activity)
        val canDeviceCred = allowDeviceCredentialFallback && canUseDeviceCredential(activity)
        if (availability != BiometricAvailability.AVAILABLE && !canDeviceCred) {
            val reason = when (availability) {
                BiometricAvailability.NONE_ENROLLED ->
                    "No biometrics enrolled on this device. Set a VEYRA PIN or enroll a fingerprint in Android Settings."
                BiometricAvailability.NO_HARDWARE ->
                    "Biometric hardware is unavailable on this device. Use a VEYRA PIN instead."
                else ->
                    "Biometric authentication is temporarily unavailable."
            }
            onResult(AuthOutcome.HardwareUnavailable(reason))
            return
        }

        val executor = ContextCompat.getMainExecutor(activity)
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                onResult(AuthOutcome.Success)
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                when (errorCode) {
                    BiometricPrompt.ERROR_USER_CANCELED,
                    BiometricPrompt.ERROR_NEGATIVE_BUTTON,
                    BiometricPrompt.ERROR_CANCELED -> onResult(AuthOutcome.Cancelled)
                    BiometricPrompt.ERROR_HW_NOT_PRESENT,
                    BiometricPrompt.ERROR_HW_UNAVAILABLE,
                    BiometricPrompt.ERROR_NO_BIOMETRICS,
                    BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL ->
                        onResult(AuthOutcome.HardwareUnavailable(errString.toString()))
                    else -> onResult(AuthOutcome.Failed(errString.toString()))
                }
            }

            override fun onAuthenticationFailed() {
                // Keep prompt open for retry; OS displays native feedback
            }
        }

        runCatching {
            val prompt = BiometricPrompt(activity, executor, callback)
            val infoBuilder = BiometricPrompt.PromptInfo.Builder()
                .setTitle(title)
                .setSubtitle(subtitle)
            if (canDeviceCred) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    infoBuilder.setAllowedAuthenticators(
                        BiometricManager.Authenticators.BIOMETRIC_STRONG or
                            BiometricManager.Authenticators.DEVICE_CREDENTIAL
                    )
                } else {
                    @Suppress("DEPRECATION")
                    infoBuilder.setDeviceCredentialAllowed(true)
                }
            } else {
                infoBuilder.setAllowedAuthenticators(BIOMETRIC_AUTHENTICATORS)
                infoBuilder.setNegativeButtonText(negativeButtonText)
            }
            prompt.authenticate(infoBuilder.build())
        }.onFailure { err ->
            onResult(AuthOutcome.HardwareUnavailable(err.message ?: "Unable to launch BiometricPrompt"))
        }
    }
}

/**
 * Process-wide authenticated unlock gate shared with [com.example.privatestorage.VeyraPrivateDocumentsProvider].
 *
 * Ensures the native Android Files app (DocumentsUI) cannot read or write encrypted files inside
 * VEYRA PRIVATE STORAGE unless the user has actively unlocked Private Storage via BiometricPrompt
 * or their VEYRA PIN within the active unlock window.
 */
object VaultAuthGate {
    private const val DEFAULT_UNLOCK_WINDOW_MS = 10 * 60_000L

    @Volatile
    private var privateStorageUnlockedUntilMs: Long = 0L

    @Volatile
    private var lockRequired: Boolean = true

    fun setLockRequired(required: Boolean) {
        lockRequired = required
        if (!required) {
            privateStorageUnlockedUntilMs = Long.MAX_VALUE
        }
    }

    fun markPrivateStorageUnlocked(windowMs: Long = DEFAULT_UNLOCK_WINDOW_MS, nowMs: Long = System.currentTimeMillis()) {
        privateStorageUnlockedUntilMs = if (windowMs == Long.MAX_VALUE) Long.MAX_VALUE else nowMs + windowMs
    }

    fun lockPrivateStorageNow() {
        privateStorageUnlockedUntilMs = 0L
    }

    fun isPrivateStorageUnlocked(nowMs: Long = System.currentTimeMillis()): Boolean {
        if (!lockRequired) return true
        return nowMs < privateStorageUnlockedUntilMs
    }
}

/**
 * Production biometric & PIN security controller for both VEYRA GHOST MODE (Ghost Lock)
 * and VEYRA PRIVATE STORAGE.
 *
 * Security design:
 * - Uses AndroidX [BiometricPrompt] with `BIOMETRIC_STRONG or BIOMETRIC_WEAK` (plus optional
 *   `DEVICE_CREDENTIAL` fallback when no custom VEYRA PIN is configured).
 * - Custom VEYRA PIN is hashed with PBKDF2WithHmacSHA256 (120,000 iterations + 16-byte random salt)
 *   and verified in constant time via [MessageDigest.isEqual].
 * - Rate-limits failed PIN attempts (30-second cooldown after 5 consecutive failures).
 * - Never logs PINs, hashes, or cryptographic material.
 */
class VeyraSecurityAuthManager(
    context: Context,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val biometricAuthenticator: BiometricAuthenticator = AndroidXBiometricAuthenticator
) {
    private val appContext = context.applicationContext
    private val prefs: SharedPreferences = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _config = MutableStateFlow(loadConfig())
    val config: StateFlow<GhostSecurityConfig> = _config.asStateFlow()

    private val _isPrivateStorageUnlocked = MutableStateFlow(false)
    val isPrivateStorageUnlocked: StateFlow<Boolean> = _isPrivateStorageUnlocked.asStateFlow()

    private val _isSavedPasswordsUnlocked = MutableStateFlow(false)
    val isSavedPasswordsUnlocked: StateFlow<Boolean> = _isSavedPasswordsUnlocked.asStateFlow()

    @Volatile
    private var savedPasswordsUnlockedUntilMs: Long = 0L

    @Volatile
    private var biometricPromptInFlight: Boolean = false

    @Volatile
    private var consecutiveFailedPinAttempts: Int = 0

    @Volatile
    private var pinLockoutUntilMs: Long = 0L

    init {
        syncVaultAuthGate()
    }

    fun isBiometricPromptActive(): Boolean = biometricPromptInFlight

    fun getBiometricAvailability(): BiometricAvailability {
        return biometricAuthenticator.getAvailability(appContext)
    }

    fun canUseDeviceCredential(): Boolean {
        return biometricAuthenticator.canUseDeviceCredential(appContext)
    }

    fun hasPinConfigured(): Boolean {
        val hash = prefs.getString(KEY_PIN_HASH, null)
        val salt = prefs.getString(KEY_PIN_SALT, null)
        return !hash.isNullOrBlank() && !salt.isNullOrBlank()
    }

    fun hasAnyAuthenticationMethod(): Boolean {
        val cfg = _config.value
        val bioReady = cfg.biometricLockEnabled &&
            (getBiometricAvailability() == BiometricAvailability.AVAILABLE || canUseDeviceCredential())
        return bioReady || hasPinConfigured()
    }

    fun isSavedPasswordsLockRequired(): Boolean {
        val cfg = _config.value
        if (!cfg.savedPasswordsLockEnabled) return false
        val bioOrCredReady = getBiometricAvailability() == BiometricAvailability.AVAILABLE || canUseDeviceCredential()
        return bioOrCredReady || hasPinConfigured()
    }

    fun setPin(rawPin: String): Result<Unit> {
        val clean = rawPin.trim()
        if (clean.length !in 4..8 || !clean.all { it.isDigit() }) {
            return Result.failure(IllegalArgumentException("PIN must be 4 to 8 digits."))
        }
        val salt = ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }
        val derived = derivePinHash(clean, salt)
        prefs.edit()
            .putString(KEY_PIN_SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString(KEY_PIN_HASH, Base64.encodeToString(derived, Base64.NO_WRAP))
            .apply()
        consecutiveFailedPinAttempts = 0
        pinLockoutUntilMs = 0L
        _config.update { it.copy(pinConfigured = true) }
        syncVaultAuthGate()
        return Result.success(Unit)
    }

    fun clearPin() {
        prefs.edit()
            .remove(KEY_PIN_SALT)
            .remove(KEY_PIN_HASH)
            .apply()
        consecutiveFailedPinAttempts = 0
        pinLockoutUntilMs = 0L
        _config.update { it.copy(pinConfigured = false) }
        syncVaultAuthGate()
    }

    fun verifyPin(rawPin: String): AuthOutcome {
        val now = clock()
        if (now < pinLockoutUntilMs) {
            val waitSec = ((pinLockoutUntilMs - now + 999L) / 1000L).toInt().coerceAtLeast(1)
            return AuthOutcome.Failed("Too many failed attempts. Try again in ${waitSec}s.", retryAfterSeconds = waitSec)
        }
        val saltB64 = prefs.getString(KEY_PIN_SALT, null)
        val hashB64 = prefs.getString(KEY_PIN_HASH, null)
        if (saltB64.isNullOrBlank() || hashB64.isNullOrBlank()) {
            return AuthOutcome.Failed("No PIN is configured.")
        }
        val clean = rawPin.trim()
        if (clean.isEmpty()) {
            return AuthOutcome.Failed("Enter your PIN.")
        }
        val salt = runCatching { Base64.decode(saltB64, Base64.NO_WRAP) }.getOrNull()
            ?: return AuthOutcome.Failed("PIN storage error. Reconfigure your PIN.")
        val expected = runCatching { Base64.decode(hashB64, Base64.NO_WRAP) }.getOrNull()
            ?: return AuthOutcome.Failed("PIN storage error. Reconfigure your PIN.")
        val actual = derivePinHash(clean, salt)
        val matches = MessageDigest.isEqual(actual, expected)
        actual.fill(0)
        return if (matches) {
            consecutiveFailedPinAttempts = 0
            pinLockoutUntilMs = 0L
            AuthOutcome.Success
        } else {
            consecutiveFailedPinAttempts++
            if (consecutiveFailedPinAttempts >= MAX_PIN_ATTEMPTS) {
                pinLockoutUntilMs = now + PIN_LOCKOUT_MS
                consecutiveFailedPinAttempts = 0
                AuthOutcome.Failed("Too many failed attempts. Locked for 30s.", retryAfterSeconds = 30)
            } else {
                val remaining = MAX_PIN_ATTEMPTS - consecutiveFailedPinAttempts
                AuthOutcome.Failed("Incorrect PIN. $remaining attempt${if (remaining == 1) "" else "s"} remaining.")
            }
        }
    }

    /**
     * Launches Android's native [BiometricPrompt] on [activity].
     * Handles biometric hardware unavailability, cancellation, and error states cleanly.
     */
    fun authenticateWithBiometric(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        negativeButtonText: String = if (hasPinConfigured()) "Use VEYRA PIN" else "Cancel",
        allowDeviceCredentialFallback: Boolean = !hasPinConfigured(),
        onResult: (AuthOutcome) -> Unit
    ) {
        biometricPromptInFlight = true
        biometricAuthenticator.authenticate(
            activity = activity,
            title = title,
            subtitle = subtitle,
            negativeButtonText = negativeButtonText,
            allowDeviceCredentialFallback = allowDeviceCredentialFallback
        ) { outcome ->
            biometricPromptInFlight = false
            onResult(outcome)
        }
    }

    fun markPrivateStorageUnlocked() {
        VaultAuthGate.markPrivateStorageUnlocked(nowMs = clock())
        _isPrivateStorageUnlocked.value = true
        com.example.privatestorage.VeyraPrivateDocumentsProvider.notifyRootsChanged(appContext)
    }

    fun lockPrivateStorage() {
        VaultAuthGate.lockPrivateStorageNow()
        _isPrivateStorageUnlocked.value = false
        com.example.privatestorage.VeyraPrivateDocumentsProvider.notifyRootsChanged(appContext)
    }

    fun checkPrivateStorageUnlocked(): Boolean {
        val unlocked = VaultAuthGate.isPrivateStorageUnlocked(nowMs = clock())
        _isPrivateStorageUnlocked.value = unlocked
        return unlocked
    }

    fun markSavedPasswordsUnlocked(windowMs: Long = SAVED_PASSWORDS_UNLOCK_WINDOW_MS) {
        val now = clock()
        savedPasswordsUnlockedUntilMs = if (windowMs == Long.MAX_VALUE) Long.MAX_VALUE else now + windowMs
        _isSavedPasswordsUnlocked.value = true
    }

    fun lockSavedPasswords() {
        savedPasswordsUnlockedUntilMs = 0L
        _isSavedPasswordsUnlocked.value = false
    }

    fun checkSavedPasswordsUnlocked(): Boolean {
        val unlocked = if (!isSavedPasswordsLockRequired()) {
            true
        } else {
            clock() < savedPasswordsUnlockedUntilMs
        }
        _isSavedPasswordsUnlocked.value = unlocked
        return unlocked
    }

    fun updateConfig(transform: (GhostSecurityConfig) -> GhostSecurityConfig) {
        val updated = transform(_config.value).copy(pinConfigured = hasPinConfigured())
        _config.value = updated
        prefs.edit()
            .putBoolean(KEY_BIOMETRIC_ENABLED, updated.biometricLockEnabled)
            .putBoolean(KEY_AUTO_LOCK_BG, updated.autoLockOnBackground)
            .putBoolean(KEY_FLAG_SECURE, updated.flagSecureEnabled)
            .putBoolean(KEY_HIDE_RECENTS, updated.hideFromRecents)
            .putInt(KEY_SELF_DESTRUCT_MIN, updated.selfDestructDuration.minutes)
            .putBoolean(KEY_GHOST_SHIELD_ENABLED, updated.ghostShieldEnabled)
            .putBoolean(KEY_SAVED_PASSWORDS_LOCK_ENABLED, updated.savedPasswordsLockEnabled)
            .apply()
        syncVaultAuthGate()
        checkSavedPasswordsUnlocked()
    }

    private fun syncVaultAuthGate() {
        val requiresLock = hasAnyAuthenticationMethod()
        VaultAuthGate.setLockRequired(requiresLock)
        _isPrivateStorageUnlocked.value = VaultAuthGate.isPrivateStorageUnlocked(nowMs = clock())
        com.example.privatestorage.VeyraPrivateDocumentsProvider.notifyRootsChanged(appContext)
    }

    private fun loadConfig(): GhostSecurityConfig {
        return GhostSecurityConfig(
            biometricLockEnabled = prefs.getBoolean(KEY_BIOMETRIC_ENABLED, true),
            pinConfigured = hasPinConfigured(),
            autoLockOnBackground = prefs.getBoolean(KEY_AUTO_LOCK_BG, true),
            flagSecureEnabled = prefs.getBoolean(KEY_FLAG_SECURE, true),
            hideFromRecents = prefs.getBoolean(KEY_HIDE_RECENTS, true),
            selfDestructDuration = GhostSelfDestructDuration.fromMinutes(
                prefs.getInt(KEY_SELF_DESTRUCT_MIN, GhostSelfDestructDuration.FIFTEEN_MIN.minutes)
            ),
            ghostShieldEnabled = prefs.getBoolean(KEY_GHOST_SHIELD_ENABLED, true),
            savedPasswordsLockEnabled = prefs.getBoolean(KEY_SAVED_PASSWORDS_LOCK_ENABLED, true)
        )
    }

    private fun derivePinHash(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, PBKDF2_ITERATIONS, HASH_BITS)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    companion object {
        private const val PREFS_NAME = "veyra_ghost_security_prefs"
        private const val KEY_PIN_SALT = "pin_salt_b64"
        private const val KEY_PIN_HASH = "pin_hash_b64"
        private const val KEY_BIOMETRIC_ENABLED = "biometric_lock_enabled"
        private const val KEY_AUTO_LOCK_BG = "auto_lock_on_background"
        private const val KEY_FLAG_SECURE = "flag_secure_enabled"
        private const val KEY_HIDE_RECENTS = "hide_from_recents"
        private const val KEY_SELF_DESTRUCT_MIN = "self_destruct_minutes"
        private const val KEY_GHOST_SHIELD_ENABLED = "ghost_shield_enabled"
        private const val KEY_SAVED_PASSWORDS_LOCK_ENABLED = "saved_passwords_lock_enabled"
        private const val SALT_BYTES = 16
        private const val HASH_BITS = 256
        private const val PBKDF2_ITERATIONS = 120_000
        private const val MAX_PIN_ATTEMPTS = 5
        private const val PIN_LOCKOUT_MS = 30_000L
        const val SAVED_PASSWORDS_UNLOCK_WINDOW_MS = 5 * 60_000L

        private const val BIOMETRIC_AUTHENTICATORS =
            BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.BIOMETRIC_WEAK

        /**
         * Synchronizes [VaultAuthGate] if the process cold-starts directly inside
         * [com.example.privatestorage.VeyraPrivateDocumentsProvider] before MainActivity starts.
         * Remains fail-closed whenever PIN or Biometric/Device Credential protection is active.
         */
        fun syncColdStartAuthGate(context: Context) {
            runCatching {
                val appCtx = context.applicationContext
                val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                val hasPin = !prefs.getString(KEY_PIN_HASH, null).isNullOrBlank() &&
                    !prefs.getString(KEY_PIN_SALT, null).isNullOrBlank()
                val bioEnabled = prefs.getBoolean(KEY_BIOMETRIC_ENABLED, true)
                val manager = BiometricManager.from(appCtx)
                val bioOrCredReady = bioEnabled && (
                    manager.canAuthenticate(BIOMETRIC_AUTHENTICATORS) == BiometricManager.BIOMETRIC_SUCCESS ||
                        manager.canAuthenticate(BiometricManager.Authenticators.DEVICE_CREDENTIAL) == BiometricManager.BIOMETRIC_SUCCESS
                    )
                VaultAuthGate.setLockRequired(hasPin || bioOrCredReady)
            }
        }
    }
}
