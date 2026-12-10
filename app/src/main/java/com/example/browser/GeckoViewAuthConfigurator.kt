package com.example.browser

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.view.View
import org.mozilla.geckoview.GeckoView
import java.lang.ref.WeakReference

/**
 * Configures a [GeckoView] surface for modern Android authentication, passkeys,
 * Android Credential Manager, and Password Manager / Autofill compatibility.
 *
 * - Enables GeckoView's built-in Android Autofill virtual structure (`isAutofillEnabled = true`)
 *   so Google Password Manager, Android Credential Manager, and third-party password managers
 *   (Bitwarden, 1Password, KeePassDX, etc.) can provide autofill and passkey suggestions.
 * - Marks the view `IMPORTANT_FOR_AUTOFILL_YES` on Android 8+ (API 26+).
 * - Attaches a leak-safe [GeckoView.ActivityContextDelegate] backed by a [WeakReference] to
 *   the host [Activity] so GeckoView's credential, biometric, and autofill flows always resolve
 *   the live Activity context without retaining destroyed Activity instances.
 */
object GeckoViewAuthConfigurator {

    fun configureForAuthAndAutofill(
        geckoView: GeckoView,
        hostContext: Context,
        isIncognito: Boolean = false
    ) {
        val allowAutofill = !isIncognito
        geckoView.autofillEnabled = allowAutofill
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            geckoView.importantForAutofill = if (allowAutofill) {
                View.IMPORTANT_FOR_AUTOFILL_YES
            } else {
                View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            }
        }
        val activity = findActivity(hostContext)
        if (activity != null) {
            val activityRef = WeakReference(activity)
            geckoView.setActivityContextDelegate {
                val resolved = activityRef.get()
                if (resolved != null && !resolved.isFinishing && !resolved.isDestroyed) {
                    resolved
                } else {
                    null
                }
            }
        }
    }

    fun clearActivityContextDelegate(geckoView: GeckoView) {
        geckoView.setActivityContextDelegate(null)
    }

    internal fun findActivity(context: Context?): Activity? {
        var current = context
        var depth = 0
        while (current is ContextWrapper && depth < 12) {
            if (current is Activity) return current
            current = current.baseContext
            depth++
        }
        return current as? Activity
    }
}
