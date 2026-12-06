package com.example.browser

import android.app.Activity
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.IntentSender
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.lifecycle.Lifecycle
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import java.lang.ref.WeakReference
import java.util.concurrent.CancellationException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * Sanitized user-facing feedback emitted when a WebAuthn / Passkey / FIDO2 platform flow
 * fails, is cancelled, or cannot launch. Never carries raw credentials, challenges, or tokens.
 */
data class WebAuthnUserFeedback(
    val kind: WebAuthnErrorKind,
    val message: String,
    val suggestCustomTabFallback: Boolean
)

/**
 * Production [GeckoRuntime.ActivityDelegate] bridging Mozilla GeckoView's WebAuthn / FIDO2
 * [PendingIntent] flows (Google Password Manager, Play Services FIDO2, hardware security keys,
 * cross-device hybrid passkeys, and Android <14 passkey fallback) to the active Android Activity.
 *
 * Crash-Prevention, Security & Lifecycle Guarantees:
 * - Never inspects, logs, or mutates FIDO2 / WebAuthn credential extras or challenges.
 * - Tracks the host [Activity] via a leak-safe [WeakReference] and verifies the Activity is
 *   alive (`!isFinishing && !isDestroyed`, non-destroyed [Lifecycle]) before launching any prompt.
 * - Always dispatches [IntentSenderRequest] launches and [GeckoResult] completions safely to
 *   the Android UI thread even if GeckoView invokes [onStartActivityForResult] from a worker thread.
 * - Guards every [GeckoResult] with an [AtomicBoolean] single-completion lock so double-completion
 *   `IllegalStateException` crashes are impossible across rapid taps, cancellations, or OEM quirks.
 * - Handles [Activity.RESULT_CANCELED], null [Intent] payloads, [SecurityException],
 *   [IntentSender.SendIntentException], [ActivityNotFoundException], unregistered launcher
 *   [IllegalStateException], and Activity destruction cleanly, surfacing sanitized user feedback.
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
        @Throws(
            IntentSender.SendIntentException::class,
            SecurityException::class,
            ActivityNotFoundException::class,
            IllegalStateException::class
        )
        fun launch(request: IntentSenderRequest)
    }

    private data class BoundHost(
        val launcher: IntentSenderLauncher,
        val activityRef: WeakReference<Activity>? = null
    ) {
        fun isActivityAlive(): Boolean {
            val ref = activityRef ?: return true
            val activity = ref.get() ?: return false
            if (activity.isFinishing || activity.isDestroyed) return false
            if (activity is ComponentActivity) {
                if (activity.lifecycle.currentState == Lifecycle.State.DESTROYED) return false
            }
            return true
        }
    }

    private data class PendingAuthRequest(
        val id: Long,
        val result: GeckoResult<Intent>,
        val completed: AtomicBoolean = AtomicBoolean(false),
        val dispatchOnMain: (Runnable) -> Unit
    ) {
        fun completeSuccess(data: Intent) {
            if (completed.compareAndSet(false, true)) {
                dispatchOnMain {
                    runCatching { result.complete(data) }
                }
            }
        }

        fun completeFailure(error: Throwable) {
            if (completed.compareAndSet(false, true)) {
                dispatchOnMain {
                    runCatching { result.completeExceptionally(error) }
                }
            }
        }
    }

    private val activeHost = AtomicReference<BoundHost?>(null)
    private val pendingRequest = AtomicReference<PendingAuthRequest?>(null)
    private val requestIdSequence = AtomicLong(0L)

    private val _userFeedbackEvents = MutableSharedFlow<WebAuthnUserFeedback>(extraBufferCapacity = 4)
    val userFeedbackEvents: SharedFlow<WebAuthnUserFeedback> = _userFeedbackEvents.asSharedFlow()

    @Volatile
    private var lastOutcomeSummary: String = "Ready"

    val isBoundToActivity: Boolean
        get() = activeHost.get()?.isActivityAlive() == true

    val lastStatusSummary: String
        get() = lastOutcomeSummary

    /**
     * Binds an [Activity] (held via [WeakReference] to prevent leaks) together with its
     * `StartIntentSenderForResult` launcher.
     */
    fun bindActivity(activity: Activity, launcher: IntentSenderLauncher) {
        activeHost.set(BoundHost(launcher = launcher, activityRef = WeakReference(activity)))
        lastOutcomeSummary = "Bound to active Activity"
    }

    /**
     * Binds an [IntentSenderLauncher] directly (convenience overload for unit tests and callers
     * without an explicit [Activity] reference).
     */
    fun bindLauncher(launcher: IntentSenderLauncher) {
        activeHost.set(BoundHost(launcher = launcher, activityRef = null))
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
            activeHost.set(null)
        } else {
            val current = activeHost.get()
            if (current != null && current.launcher === launcher) {
                activeHost.compareAndSet(current, null)
            }
        }
        if (cancelInFlight) {
            cancelPendingRequest("Authentication interrupted because browser screen closed.")
        }
    }

    override fun onStartActivityForResult(intent: PendingIntent): GeckoResult<Intent> {
        val mainLooper = Looper.getMainLooper()
        val result = if (mainLooper != null) {
            GeckoResult<Intent>(Handler(mainLooper))
        } else {
            GeckoResult<Intent>()
        }
        val host = activeHost.get()
        if (host == null || !host.isActivityAlive()) {
            val error = IllegalStateException(
                "Browser Activity is not active or has been destroyed; cannot display passkey prompt."
            )
            lastOutcomeSummary = "No active Activity available"
            WebAuthDiagnostics.logAuthError(
                category = "WebAuthnBridge",
                message = "Cannot launch WebAuthn PendingIntent: Activity unbound or destroyed"
            )
            emitFeedback(error)
            mainThreadDispatcher {
                runCatching { result.completeExceptionally(error) }
            }
            return result
        }

        val nextPending = PendingAuthRequest(
            id = requestIdSequence.incrementAndGet(),
            result = result,
            dispatchOnMain = mainThreadDispatcher
        )
        val superseded = pendingRequest.getAndSet(nextPending)
        superseded?.completeFailure(
            CancellationException("Superseded by a newer WebAuthn authentication request.")
        )

        mainThreadDispatcher {
            // Re-verify Activity liveness on the UI thread immediately before launching
            val latestHost = activeHost.get()
            if (latestHost == null || !latestHost.isActivityAlive()) {
                pendingRequest.compareAndSet(nextPending, null)
                val error = IllegalStateException(
                    "Browser Activity became unavailable before passkey prompt could launch."
                )
                lastOutcomeSummary = "Activity became unavailable"
                WebAuthDiagnostics.logAuthError(
                    category = "WebAuthnBridge",
                    message = "Aborted WebAuthn launch on UI thread: Activity no longer alive"
                )
                emitFeedback(error)
                nextPending.completeFailure(error)
                return@mainThreadDispatcher
            }

            try {
                val request = IntentSenderRequest.Builder(intent.intentSender).build()
                WebAuthDiagnostics.logAuthEvent(
                    category = "WebAuthnBridge",
                    message = "Launching platform WebAuthn / FIDO2 authentication sheet on UI thread"
                )
                latestHost.launcher.launch(request)
            } catch (sec: SecurityException) {
                pendingRequest.compareAndSet(nextPending, null)
                lastOutcomeSummary = "Blocked by platform security / privileged allowlist"
                WebAuthDiagnostics.logAuthError(
                    category = "WebAuthnBridge",
                    message = "WebAuthn launch rejected by SecurityException"
                )
                emitFeedback(sec)
                nextPending.completeFailure(sec)
            } catch (sendEx: IntentSender.SendIntentException) {
                pendingRequest.compareAndSet(nextPending, null)
                lastOutcomeSummary = "Authentication prompt could not be opened"
                WebAuthDiagnostics.logAuthError(
                    category = "WebAuthnBridge",
                    message = "WebAuthn PendingIntent failed: SendIntentException"
                )
                emitFeedback(sendEx)
                nextPending.completeFailure(sendEx)
            } catch (notFound: ActivityNotFoundException) {
                pendingRequest.compareAndSet(nextPending, null)
                lastOutcomeSummary = "No compatible passkey provider available"
                WebAuthDiagnostics.logAuthError(
                    category = "WebAuthnBridge",
                    message = "WebAuthn launch failed: ActivityNotFoundException"
                )
                emitFeedback(notFound)
                nextPending.completeFailure(notFound)
            } catch (illegalState: IllegalStateException) {
                pendingRequest.compareAndSet(nextPending, null)
                lastOutcomeSummary = "Activity launcher unavailable"
                WebAuthDiagnostics.logAuthError(
                    category = "WebAuthnBridge",
                    message = "WebAuthn launch failed: IllegalStateException"
                )
                emitFeedback(illegalState)
                nextPending.completeFailure(illegalState)
            } catch (t: Throwable) {
                pendingRequest.compareAndSet(nextPending, null)
                lastOutcomeSummary = "Unexpected WebAuthn launch error"
                WebAuthDiagnostics.logAuthError(
                    category = "WebAuthnBridge",
                    message = "WebAuthn launch failed: ${t.javaClass.simpleName}"
                )
                emitFeedback(t)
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
                val cancelError = CancellationException("User cancelled authentication.")
                current.completeFailure(cancelError)
            }
            else -> {
                lastOutcomeSummary = "Empty or non-OK result ($resultCode)"
                WebAuthDiagnostics.logAuthError(
                    category = "WebAuthnBridge",
                    message = "WebAuthn / FIDO2 returned resultCode=$resultCode with hasData=${data != null}"
                )
                val error = IllegalStateException(
                    "Authentication did not return credential data (code=$resultCode)."
                )
                emitFeedback(error)
                current.completeFailure(error)
            }
        }
    }

    fun cancelPendingRequest(reason: String) {
        val current = pendingRequest.getAndSet(null) ?: return
        lastOutcomeSummary = "Cancelled"
        current.completeFailure(CancellationException(reason))
    }

    fun hasPendingRequest(): Boolean = pendingRequest.get() != null

    private fun emitFeedback(error: Throwable) {
        val classified = WebAuthnSecurityPolicy.classifyError(error)
        _userFeedbackEvents.tryEmit(
            WebAuthnUserFeedback(
                kind = classified.kind,
                message = classified.userMessage,
                suggestCustomTabFallback = classified.suggestCustomTabFallback
            )
        )
    }
}
