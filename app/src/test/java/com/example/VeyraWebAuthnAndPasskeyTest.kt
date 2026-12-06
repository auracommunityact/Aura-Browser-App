package com.example

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.os.Build
import android.os.Looper
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.example.browser.GeckoRuntimeProvider
import com.example.browser.GeckoViewAuthConfigurator
import com.example.browser.GeckoWebAuthnActivityDelegate
import com.example.browser.WebAuthDetector
import com.example.browser.WebAuthDiagnostics
import com.example.browser.WebAuthnErrorKind
import com.example.browser.WebAuthnSecurityPolicy
import com.example.settings.BrowserPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.geckoview.GeckoView
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.util.concurrent.CancellationException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VeyraWebAuthnAndPasskeyTest {

    private val appContext: Context
        get() = ApplicationProvider.getApplicationContext()

    private fun idleMainLooper() {
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    private fun dummyPendingIntent(): PendingIntent {
        val intent = Intent("com.veyra.aurastudio.TEST_WEBAUTHN")
        return PendingIntent.getActivity(
            appContext,
            1001,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    @Test
    fun activityDelegate_completesSuccessfullyOnResultOkWithRawIntent() {
        val delegate = GeckoWebAuthnActivityDelegate(mainThreadDispatcher = { it.run() })
        var launchedCount = 0
        delegate.bindLauncher { _ -> launchedCount++ }

        val geckoResult = delegate.onStartActivityForResult(dummyPendingIntent())
        assertEquals(1, launchedCount)
        assertTrue(delegate.hasPendingRequest())

        var receivedIntent: Intent? = null
        var receivedError: Throwable? = null
        geckoResult.accept(
            { receivedIntent = it },
            { receivedError = it }
        )

        val fidoResult = Intent().apply {
            putExtra("FIDO2_CREDENTIAL_EXTRA", byteArrayOf(1, 2, 3, 4))
        }
        delegate.onActivityResult(Activity.RESULT_OK, fidoResult)
        idleMainLooper()

        assertFalse(delegate.hasPendingRequest())
        assertNull(receivedError)
        assertSame(fidoResult, receivedIntent)
    }

    @Test
    fun activityDelegate_completesWithCancellationOnResultCanceled() {
        val delegate = GeckoWebAuthnActivityDelegate(mainThreadDispatcher = { it.run() })
        delegate.bindLauncher { _ -> }

        val geckoResult = delegate.onStartActivityForResult(dummyPendingIntent())
        var receivedError: Throwable? = null
        geckoResult.accept(
            { throw AssertionError("Expected cancellation, got success") },
            { receivedError = it }
        )

        delegate.onActivityResult(Activity.RESULT_CANCELED, null)
        idleMainLooper()

        assertFalse(delegate.hasPendingRequest())
        assertTrue(receivedError is CancellationException)
    }

    @Test
    fun activityDelegate_handlesSecurityExceptionAndSendIntentExceptionCleanly() {
        val delegate = GeckoWebAuthnActivityDelegate(mainThreadDispatcher = { it.run() })
        delegate.bindLauncher { _ ->
            throw SecurityException("Caller not in privileged browser allowlist")
        }

        val secResult = delegate.onStartActivityForResult(dummyPendingIntent())
        var secError: Throwable? = null
        secResult.accept({}, { secError = it })
        idleMainLooper()
        assertTrue(secError is SecurityException)
        assertFalse(delegate.hasPendingRequest())

        delegate.bindLauncher { _ ->
            throw IntentSender.SendIntentException("Stale PendingIntent")
        }
        val sendResult = delegate.onStartActivityForResult(dummyPendingIntent())
        var sendError: Throwable? = null
        sendResult.accept({}, { sendError = it })
        idleMainLooper()
        assertTrue(sendError is IntentSender.SendIntentException)
        assertFalse(delegate.hasPendingRequest())
    }

    @Test
    fun activityDelegate_failsImmediatelyWhenNoActivityBound_andCancelsOnDestroy() {
        val delegate = GeckoWebAuthnActivityDelegate(mainThreadDispatcher = { it.run() })
        assertFalse(delegate.isBoundToActivity)

        var unboundError: Throwable? = null
        delegate.onStartActivityForResult(dummyPendingIntent()).accept({}, { unboundError = it })
        idleMainLooper()
        assertTrue(unboundError is IllegalStateException)

        val launcher = GeckoWebAuthnActivityDelegate.IntentSenderLauncher { }
        delegate.bindLauncher(launcher)
        assertTrue(delegate.isBoundToActivity)

        var destroyError: Throwable? = null
        delegate.onStartActivityForResult(dummyPendingIntent()).accept({}, { destroyError = it })
        delegate.unbindLauncher(launcher, cancelInFlight = true)
        idleMainLooper()

        assertFalse(delegate.isBoundToActivity)
        assertFalse(delegate.hasPendingRequest())
        assertTrue(destroyError is CancellationException)
    }

    @Test
    fun webAuthnSecurityPolicy_enforcesSecureContextsAndValidRpIds() {
        // Valid HTTPS origins & RP IDs
        assertTrue(WebAuthnSecurityPolicy.isSecureWebAuthnOrigin("https://accounts.google.com"))
        assertTrue(WebAuthnSecurityPolicy.isValidRelyingPartyId("https://accounts.google.com", "accounts.google.com"))
        assertTrue(WebAuthnSecurityPolicy.isValidRelyingPartyId("https://accounts.google.com", "google.com"))
        assertTrue(WebAuthnSecurityPolicy.isValidRelyingPartyId("http://localhost:8080", "localhost"))

        // Reject insecure HTTP non-localhost origins
        assertFalse(WebAuthnSecurityPolicy.isSecureWebAuthnOrigin("http://example.com"))
        assertFalse(WebAuthnSecurityPolicy.isValidRelyingPartyId("http://example.com", "example.com"))

        // Reject cross-domain, prefix spoofing, single-label TLDs, and IP literals
        assertFalse(WebAuthnSecurityPolicy.isValidRelyingPartyId("https://evilgoogle.com", "google.com"))
        assertFalse(WebAuthnSecurityPolicy.isValidRelyingPartyId("https://accounts.google.com", "com"))
        assertFalse(WebAuthnSecurityPolicy.isValidRelyingPartyId("https://accounts.google.com", "github.com"))
        assertFalse(WebAuthnSecurityPolicy.isValidRelyingPartyId("https://192.168.1.10", "192.168.1.10"))
        assertFalse(WebAuthnSecurityPolicy.isValidRelyingPartyId("https://[::1]", "::1"))
    }

    @Test
    fun webAuthnSecurityPolicy_classifiesErrorsAccuratelyAndInspectsRealCapabilities() {
        val cancelled = WebAuthnSecurityPolicy.classifyError(CancellationException("user_canceled"))
        assertEquals(WebAuthnErrorKind.USER_CANCELLED, cancelled.kind)
        assertFalse(cancelled.suggestCustomTabFallback)

        val allowlist = WebAuthnSecurityPolicy.classifyError(SecurityException("CREDENTIAL_MANAGER_SET_ORIGIN not allowlisted"))
        assertEquals(WebAuthnErrorKind.PRIVILEGED_ALLOWLIST_OR_ORIGIN_DENIED, allowlist.kind)
        assertTrue(allowlist.suggestCustomTabFallback)

        val report = WebAuthnSecurityPolicy.inspectCapabilities(
            context = appContext,
            httpsOnlyEnabled = true,
            activityDelegateBound = true
        )
        assertTrue(report.geckoActivityDelegateBound)
        assertTrue(report.fido2LibraryAvailable)
        assertTrue(report.httpsOnlyEnabled)
        assertTrue(report.privilegedBrowserAllowlistNotice.contains(report.packageName))
    }

    @Test
    fun webAuthDiagnostics_redactsWebAuthnChallengesPasskeysOtpsAndRecoveryCodes() {
        val raw = "challenge=abc123XYZ totp=482910 backup_code=9988-7766 password=mySecret123 " +
            "clientDataJSON=eyJ0eXBlIjoid2ViYXV0aG4ifQ attestationObject=o2NmbXQg pin=1234"
        val sanitized = WebAuthDiagnostics.sanitizeText(raw)

        assertFalse(sanitized.contains("abc123XYZ"))
        assertFalse(sanitized.contains("482910"))
        assertFalse(sanitized.contains("9988-7766"))
        assertFalse(sanitized.contains("mySecret123"))
        assertFalse(sanitized.contains("eyJ0eXBlIjoid2ViYXV0aG4ifQ"))
        assertFalse(sanitized.contains("o2NmbXQg"))
        assertFalse(sanitized.contains("1234"))
        assertTrue(sanitized.contains("[REDACTED]"))
    }

    @Test
    fun webAuthDetector_recognizesGoogle2svAndWebAuthnPasskeyFlows() {
        assertTrue(
            WebAuthDetector.isGoogleTwoStepVerificationUrl(
                "https://accounts.google.com/v3/signin/challenge/pk?TL=secret"
            )
        )
        assertTrue(
            WebAuthDetector.isGoogleTwoStepVerificationUrl(
                "https://accounts.google.com/signin/v2/challenge/totp"
            )
        )
        assertTrue(
            WebAuthDetector.isGoogleTwoStepVerificationUrl(
                "https://myaccount.google.com/signinoptions/two-step-verification"
            )
        )
        assertTrue(
            WebAuthDetector.isWebAuthnOrPasskeyFlowUrl(
                "https://github.com/sessions/two-factor/webauthn"
            )
        )
        assertTrue(
            WebAuthDetector.isLikelyAuthFlowUrl(
                "https://accounts.google.com/v3/signin/challenge/sk"
            )
        )
        assertFalse(
            WebAuthDetector.isGoogleTwoStepVerificationUrl(
                "https://www.wikipedia.org/wiki/Passkey"
            )
        )
    }

    @Test
    fun geckoRuntimeSettings_enablesLoginAutofillAndWebManifestSafely() {
        val settings = GeckoRuntimeProvider.buildRuntimeSettings(BrowserPreferences())
        assertTrue(settings.loginAutofillEnabled)
        assertTrue(settings.webManifestEnabled)
    }

    @Test
    fun geckoViewAuthConfigurator_enablesAutofillAndBindsLeakSafeActivityContext() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val geckoView = GeckoView(activity)

        GeckoViewAuthConfigurator.configureForAuthAndAutofill(geckoView, activity)

        assertTrue(geckoView.autofillEnabled)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            assertEquals(View.IMPORTANT_FOR_AUTOFILL_YES, geckoView.importantForAutofill)
        }
        assertNotNull(geckoView.activityContextDelegate)
        assertSame(activity, geckoView.activityContextDelegate?.activityContext)

        GeckoViewAuthConfigurator.clearActivityContextDelegate(geckoView)
        assertNull(geckoView.activityContextDelegate)
    }
}
