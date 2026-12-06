package com.example.browser

import android.app.Activity
import android.app.PendingIntent
import android.content.Intent
import android.content.IntentSender
import android.os.Handler
import android.os.Looper
import androidx.activity.result.ActivityResult
import androidx.activity.result.IntentSenderRequest
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import java.util.concurrent.CancellationException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Production [GeckoRuntime.ActivityDelegate] bridging Mozilla GeckoView's WebAuthn / FIDO2
 * [PendingIntent] flows (Google Password Manager, Play Services FIDO2, hardware security keys,
 * cross-device hybrid passkeys, and Android <14 passkey fallback) to the active Android Activity.
 *
 * Security & Lifecycle Guarantees:
 * - Never inspects, logs, or mutates FIDO2 / WebAuthn credential extras or challenges.
 * - Uses a thread-safe [AtomicReference] for the active [GeckoResult] so every request is
 *   completed at most once (avoiding GeckoView promise hangs or double-completion crashes).
 * - Handles [Activity.RESULT_CANCELED], [IntentSender.SendIntentException], [SecurityException],
 *   and Activity destruction cleanly by completing exceptionally so websites receive a standard
 *   WebAuthn cancellation/error instead of hanging indefinitely.
 */
class GeckoWebAuthnActivityDelegate(
    private val mainThreadDispatcher: (Runnable) -> Unit = { runnable ->
        val mainLooper = Looper.getMainLooper()
        if (mainLooper == null || Looper.myLooper() == mainLooper) {
            runnable.run()
        } else {
            Handler(mainLooper).post(runnable)
        }
    }
) : GeckoRuntime.ActivityDelegate {

    fun interface IntentSenderLauncher {
        @Throws(IntentSender.SendIntentException::class, SecurityException::class)
        fun launch(request: IntentSenderRequest)
    }

    private data class PendingAuthRequest(
        val result: GeckoResult<Intent>,
        val completed: AtomicBoolean = AtomicBoolean(false)
    ) {
        fun completeSuccess(data: Intent) {
            if (completed.compareAndSet(false, true)) {
                result.complete(data)
            }
        }

        fun completeFailure(error: Throwable) {
            if (completed.compareAndSet(false, true)) {
                result.completeExceptionally(error)
            }
        }
    }

    private val activeLauncher = AtomicReference<IntentSenderLauncher?>(null)
    private val pendingRequest = AtomicReference<PendingAuthRequest?>(null)

    @Volatile
    private var lastOutcomeSummary: String = "Ready"

    val isBoundToActivity: Boolean
        get() = activeLauncher.get() != null

    val lastStatusSummary: String
        get() = lastOutcomeSummary

    /**
     * Binds an [IntentSenderLauncher] backed by `ComponentActivity.registerForActivityResult(
     * ActivityResultContracts.StartIntentSenderForResult())`.
     */
    fun bindLauncher(launcher: IntentSenderLauncher) {
        activeLauncher.set(launcher)
        lastOutcomeSummary = "Bound to active Activity"
    }

    /**
     * Unbinds the current Activity launcher.
     *
     * @param cancelInFlight Pass `true` when the Activity is genuinely finishing (not merely
     *   undergoing a configuration change) so any in-flight WebAuthn prompt fails cleanly.
     */
    fun unbindLauncher(launcher: IntentSenderLauncher? = null, cancelInFlight: Boolean = false) {
        if (launcher == null) {
            activeLauncher.set(null)
        } else {
            activeLauncher.compareAndSet(launcher, null)
        }
        if (cancelInFlight) {
            cancelPendingRequest("Authentication interrupted because browser screen closed.")
        }
    }

    override fun onStartActivityForResult(intent: PendingIntent): GeckoResult<Intent> {
        val result = GeckoResult<Intent>()
        val launcher = activeLauncher.get()
        if (launcher == null) {
            lastOutcomeSummary = "No active Activity available"
            WebAuthDiagnostics.logAuthError(
                category = "WebAuthnBridge",
                message = "Cannot launch WebAuthn PendingIntent: no active Activity bound"
            )
            result.completeExceptionally(
                IllegalStateException("Browser Activity is not available to display authentication prompt.")
            )
            return result
        }

        val nextPending = PendingAuthRequest(result = result)
        val superseded = pendingRequest.getAndSet(nextPending)
        superseded?.completeFailure(
            CancellationException("Superseded by a newer WebAuthn authentication request.")
        )

        mainThreadDispatcher {
            try {
                val request = IntentSenderRequest.Builder(intent.intentSender).build()
                WebAuthDiagnostics.logAuthEvent(
                    category = "WebAuthnBridge",
                    message = "Launching platform WebAuthn / FIDO2 authentication sheet"
                )
                launcher.launch(request)
            } catch (sec: SecurityException) {
                pendingRequest.compareAndSet(nextPending, null)
                lastOutcomeSummary = "Blocked by platform security / privileged allowlist"
                WebAuthDiagnostics.logAuthError(
                    category = "WebAuthnBridge",
                    message = "WebAuthn launch rejected by SecurityException"
                )
                nextPending.completeFailure(sec)
            } catch (sendEx: IntentSender.SendIntentException) {
                pendingRequest.compareAndSet(nextPending, null)
                lastOutcomeSummary = "Authentication prompt could not be opened"
                WebAuthDiagnostics.logAuthError(
                    category = "WebAuthnBridge",
                    message = "WebAuthn PendingIntent failed: SendIntentException"
                )
                nextPending.completeFailure(sendEx)
            } catch (t: Throwable) {
                pendingRequest.compareAndSet(nextPending, null)
                lastOutcomeSummary = "Unexpected WebAuthn launch error"
                WebAuthDiagnostics.logAuthError(
                    category = "WebAuthnBridge",
                    message = "WebAuthn launch failed: ${t.javaClass.simpleName}"
                )
                nextPending.completeFailure(t)
            }
        }

        return result
    }

    /**
     * Receives the Android ActivityResult from `StartIntentSenderForResult` and forwards it
     * directly back to GeckoView without inspecting or logging sensitive credential payloads.
     */
    fun onActivityResult(activityResult: ActivityResult) {
        onActivityResult(activityResult.resultCode, activityResult.data)
    }

    fun onActivityResult(resultCode: Int, data: Intent?) {
        val current = pendingRequest.getAndSet(null) ?: return
        when {
            resultCode == Activity.RESULT_OK && data != null -> {
                lastOutcomeSummary = "Completed"
                WebAuthDiagnostics.logAuthEvent(
                    category = "WebAuthnBridge",
                    message = "WebAuthn / FIDO2 platform result returned to GeckoView"
                )
                // Forward raw Intent directly to GeckoView — never read or log FIDO2_CREDENTIAL_EXTRA
                current.completeSuccess(data)
            }
            resultCode == Activity.RESULT_CANCELED -> {
                lastOutcomeSummary = "Cancelled by user"
                WebAuthDiagnostics.logAuthEvent(
                    category = "WebAuthnBridge",
                    message = "WebAuthn / FIDO2 prompt cancelled by user"
                )
                current.completeFailure(CancellationException("User cancelled authentication."))
            }
            else -> {
                lastOutcomeSummary = "Empty or non-OK result ($resultCode)"
                WebAuthDiagnostics.logAuthError(
                    category = "WebAuthnBridge",
                    message = "WebAuthn / FIDO2 returned resultCode=$resultCode with hasData=${data != null}"
                )
                current.completeFailure(
                    IllegalStateException("Authentication did not return credential data (code=$resultCode).")
                )
            }
        }
    }

    fun cancelPendingRequest(reason: String) {
        val current = pendingRequest.getAndSet(null) ?: return
        lastOutcomeSummary = "Cancelled"
        current.completeFailure(CancellationException(reason))
    }

    fun hasPendingRequest(): Boolean = pendingRequest.get() != null
}
