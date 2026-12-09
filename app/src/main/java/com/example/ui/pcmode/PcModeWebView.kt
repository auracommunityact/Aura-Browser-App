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

    @Volatile
    var allowDirectTouchLongPress: Boolean = true

    init {
        isFocusable = true
        isFocusableInTouchMode = true
        isLongClickable = true
    }

    override fun onCheckIsTextEditor(): Boolean {
        return if (suppressSystemIme) false else super.onCheckIsTextEditor()
    }

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection? {
        return if (suppressSystemIme) null else super.onCreateInputConnection(outAttrs)
    }

    /**
     * Ensures:
     * 1. Real physical Bluetooth/USB mouse events (`SOURCE_MOUSE` / `TOOL_TYPE_MOUSE`) ALWAYS pass
     *    directly and natively to GeckoView (left/right/middle click, drag & drop, selection).
     * 2. Trusted synthetic `SOURCE_MOUSE` events from the Virtual Touchpad pass directly to GeckoView.
     * 3. Native touchscreen pinch-zoom, tap, scroll, drag & drop, and long-press work untouched in
     *    Touch Mode and PC Mode – Touchscreen.
     */
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (ExternalMouseDetector.isPhysicalMouseMotionEvent(event)) {
            return super.onTouchEvent(event)
        }
        if (!SyntheticPointerDispatch.isActive && suppressSystemIme && !allowPinchZoom && event.pointerCount > 1) {
            return true
        }
        return super.onTouchEvent(event)
    }

    /**
     * Preserves native hardware mouse hover (`ACTION_HOVER_MOVE`), scroll wheel (`ACTION_SCROLL`),
     * and secondary/tertiary button actions cleanly inside GeckoView.
     */
    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if (ExternalMouseDetector.isPhysicalMouseMotionEvent(event)) {
            return super.onGenericMotionEvent(event)
        }
        return super.onGenericMotionEvent(event)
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
