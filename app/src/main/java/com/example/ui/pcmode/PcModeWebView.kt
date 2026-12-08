package com.example.ui.pcmode

import android.annotation.SuppressLint
import android.content.Context
import android.util.AttributeSet
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import org.mozilla.geckoview.GeckoView

/**
 * Hardened GeckoView subclass for VEYRA PC Mode:
 * 1. Zero System Keyboard (IME): When [suppressSystemIme] is true, overrides
 *    [onCheckIsTextEditor] -> `false` and [onCreateInputConnection] -> `null` so Android's
 *    InputMethodManager NEVER pops up the mobile soft keyboard — even when tapping HTML
 *    `<input>`, `<textarea>`, `[contenteditable]`, or Photopea canvas text tools — while
 *    preserving full DOM element focus, blinking text carets, and native [dispatchKeyEvent].
 * 2. Prevents accidental multi-touch pinch-zoom while forwarding real trusted `SOURCE_MOUSE`
 *    synthetic events (hover, left/right/middle click, drag, wheel + Ctrl/Alt zoom) cleanly.
 */
class PcModeGeckoView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : GeckoView(context, attrs) {

    @Volatile
    var suppressSystemIme: Boolean = true

    @Volatile
    var allowPinchZoom: Boolean = true

    init {
        isFocusable = true
        isFocusableInTouchMode = true
        isLongClickable = false
    }

    override fun onCheckIsTextEditor(): Boolean {
        return if (suppressSystemIme) false else super.onCheckIsTextEditor()
    }

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection? {
        return if (suppressSystemIme) null else super.onCreateInputConnection(outAttrs)
    }

    /**
     * Ensures trusted synthetic `SOURCE_MOUSE` events bypass mobile touch interception
     * while allowing smooth pinch-to-zoom when [allowPinchZoom] is enabled (Normal/Classic mode)
     * and reserving multi-touch strictly for the virtual touchpad in Advance mode.
     */
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!SyntheticPointerDispatch.isActive && suppressSystemIme && !allowPinchZoom && event.pointerCount > 1) {
            return true
        }
        return super.onTouchEvent(event)
    }

    /**
     * Dispatches a native hardware/virtual-PC [KeyEvent] directly into GeckoView without
     * awakening the Android soft keyboard.
     */
    fun dispatchPcNativeKeyEvent(event: KeyEvent): Boolean {
        if (!hasFocus()) {
            requestFocus()
        }
        return runCatching { super.dispatchKeyEvent(event) }.getOrDefault(false)
    }
}
