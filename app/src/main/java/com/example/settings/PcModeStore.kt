package com.example.settings

import android.content.Context
import com.example.FeatureFlags

/**
 * Three-tier pointer / cursor control modes for VEYRA PC Mode:
 * - [NORMAL]: Direct native touch, custom PC arrow cursor hidden.
 * - [CLASSIC]: Custom PC arrow cursor + draggable Virtual Mouse / Trackpad widget.
 * - [ADVANCE]: Custom PC arrow cursor + invisible full-screen laptop touchpad gestures.
 */
enum class PcPointerMode(
    val storageKey: String,
    val label: String,
    val shortDescription: String
) {
    NORMAL(
        storageKey = "normal",
        label = "Normal",
        shortDescription = "Direct mobile/tablet touch across desktop UI and webpages"
    ),
    CLASSIC(
        storageKey = "classic",
        label = "Classic",
        shortDescription = "Virtual Mouse & Trackpad widget with Left/Right-Click & Scroll"
    ),
    ADVANCE(
        storageKey = "advance",
        label = "Advance",
        shortDescription = "Full-screen invisible touchpad: 1-finger move/tap, 2-finger scroll/right-click"
    );

    companion object {
        fun fromRaw(raw: String?): PcPointerMode {
            return entries.firstOrNull {
                it.storageKey.equals(raw?.trim(), ignoreCase = true) ||
                    it.name.equals(raw?.trim(), ignoreCase = true)
            } ?: CLASSIC
        }
    }
}

/**
 * Unified Four-Mode Input Control System for VEYRA Browser:
 * 1. [TOUCH_MOBILE]: Default mobile browsing with direct touchscreen interaction.
 * 2. [PC_TOUCHSCREEN]: Desktop rendering & User-Agent with direct native touchscreen interaction
 *    (text selection, long press, drag & drop, pinch-to-zoom; no virtual cursor).
 * 3. [PC_VIRTUAL_TOUCHPAD]: Desktop browsing with a laptop-style floating virtual touchpad
 *    and simulated in-browser desktop pointer.
 * 4. [EXTERNAL_MOUSE]: Desktop browsing optimized for real Bluetooth / USB mice using the
 *    native Android OS pointer and GeckoView hardware mouse events (simulated cursor hidden).
 */
enum class BrowserInputMode(
    val storageKey: String,
    val label: String,
    val shortLabel: String,
    val shortDescription: String
) {
    TOUCH_MOBILE(
        storageKey = "touch_mobile",
        label = "Touch Mode",
        shortLabel = "Mobile Touch",
        shortDescription = "Normal mobile browsing with direct touchscreen controls"
    ),
    PC_TOUCHSCREEN(
        storageKey = "pc_touchscreen",
        label = "Direct Touch Mode",
        shortLabel = "Direct Touch",
        shortDescription = "Interact directly with desktop webpages without a mouse cursor"
    ),
    PC_VIRTUAL_TOUCHPAD(
        storageKey = "pc_virtual_touchpad",
        label = "Precision Touchpad Mode",
        shortLabel = "Touchpad",
        shortDescription = "Transparent full-screen laptop touchpad with finger gestures and mouse cursor"
    ),
    EXTERNAL_MOUSE(
        storageKey = "external_mouse",
        label = "External Mouse",
        shortLabel = "USB/BT Mouse",
        shortDescription = "Native Bluetooth/USB mouse with Android OS pointer, wheel, hover & right-click"
    );

    val requiresPcMode: Boolean
        get() = this != TOUCH_MOBILE

    val usesSimulatedBrowserCursor: Boolean
        get() = this == PC_VIRTUAL_TOUCHPAD

    val usesNativeOsPointer: Boolean
        get() = this == EXTERNAL_MOUSE

    fun toCompatiblePointerMode(): PcPointerMode = when (this) {
        TOUCH_MOBILE -> PcPointerMode.NORMAL
        PC_TOUCHSCREEN -> PcPointerMode.NORMAL
        PC_VIRTUAL_TOUCHPAD -> PcPointerMode.CLASSIC
        EXTERNAL_MOUSE -> PcPointerMode.NORMAL
    }

    companion object {
        fun fromRawOrNull(raw: String?): BrowserInputMode? {
            val cleaned = raw?.trim().orEmpty()
            if (cleaned.isEmpty()) return null
            return entries.firstOrNull {
                it.storageKey.equals(cleaned, ignoreCase = true) ||
                    it.name.equals(cleaned, ignoreCase = true)
            }
        }

        fun resolve(
            raw: String?,
            pcModeEnabled: Boolean,
            pointerMode: PcPointerMode
        ): BrowserInputMode {
            val explicit = fromRawOrNull(raw)
            if (explicit != null) {
                return if (!pcModeEnabled) {
                    TOUCH_MOBILE
                } else if (explicit == TOUCH_MOBILE) {
                    // PC mode is active; preserve a PC input mode
                    if (pointerMode == PcPointerMode.NORMAL) PC_TOUCHSCREEN else PC_VIRTUAL_TOUCHPAD
                } else {
                    explicit
                }
            }
            if (!pcModeEnabled) return TOUCH_MOBILE
            return when (pointerMode) {
                PcPointerMode.NORMAL -> PC_TOUCHSCREEN
                PcPointerMode.CLASSIC, PcPointerMode.ADVANCE -> PC_VIRTUAL_TOUCHPAD
            }
        }
    }
}

/**
 * Persisted configuration for PC Mode – Virtual Touchpad gestures and cursor motion.
 */
data class TouchpadSettings(
    val pointerSpeed: Float = PcModeStore.DEFAULT_POINTER_SPEED,
    val pointerSensitivity: Float = PcModeStore.DEFAULT_SENSITIVITY,
    val tapToClick: Boolean = true,
    val naturalScrolling: Boolean = true,
    val twoFingerScrolling: Boolean = true,
    val rightClickGesture: Boolean = true,
    val dragAndDrop: Boolean = true,
    val showClickButtons: Boolean = false,
    val threeFingerHoldExit: Boolean = true
) {
    fun sanitized(): TouchpadSettings = copy(
        pointerSpeed = pointerSpeed.coerceIn(PcModeStore.MIN_POINTER_SPEED, PcModeStore.MAX_POINTER_SPEED),
        pointerSensitivity = pointerSensitivity.coerceIn(PcModeStore.MIN_SENSITIVITY, PcModeStore.MAX_SENSITIVITY)
    )
}

/**
 * Synchronous persistent storage for VEYRA PC Mode (Ubuntu/Xfce Desktop Environment),
 * four-mode input selection, pointer mode, and virtual touchpad settings.
 * Mirrors DataStore so MainActivity.onCreate() immediately locks landscape and restores state.
 */
object PcModeStore {

    private const val PREFS_NAME = "veyra_pc_mode_prefs"
    private const val KEY_PC_MODE = "pcMode"
    private const val KEY_INPUT_MODE = "browserInputMode"
    private const val KEY_LAST_PC_INPUT_MODE = "lastPcInputMode"
    private const val KEY_POINTER_MODE = "pcPointerMode"
    private const val KEY_LAST_VIRTUAL_POINTER_MODE = "pcLastVirtualPointerMode"
    private const val KEY_CURSOR_SENSITIVITY = "pcCursorSensitivity"
    private const val KEY_POINTER_SPEED = "pcPointerSpeed"
    private const val KEY_TAP_TO_CLICK = "tpTapToClick"
    private const val KEY_NATURAL_SCROLLING = "tpNaturalScrolling"
    private const val KEY_TWO_FINGER_SCROLLING = "tpTwoFingerScrolling"
    private const val KEY_RIGHT_CLICK_GESTURE = "tpRightClickGesture"
    private const val KEY_DRAG_AND_DROP = "tpDragAndDrop"
    private const val KEY_SHOW_CLICK_BUTTONS = "tpShowClickButtons"
    private const val KEY_THREE_FINGER_HOLD_EXIT = "tpThreeFingerHoldExit"
    private const val KEY_PC_ONBOARDING_COMPLETED = "pcModeOnboardingCompleted"
    private const val KEY_CURSOR_SIZE_PERCENT = "pcCursorSizePercent"
    private const val KEY_CURSOR_SIZE_PX = "pcCursorSizePx"
    private const val KEY_PENDING_BOOT_SPLASH = "pc_mode_pending_boot_splash"

    const val DEFAULT_POINTER_SPEED = 1.0f
    const val MIN_POINTER_SPEED = 0.5f
    const val MAX_POINTER_SPEED = 2.5f

    const val DEFAULT_SENSITIVITY = 1.6f
    const val MIN_SENSITIVITY = 0.8f
    const val MAX_SENSITIVITY = 3.0f

    const val DEFAULT_CURSOR_SIZE_PX = 24
    const val MIN_CURSOR_SIZE_PX = 16
    const val MAX_CURSOR_SIZE_PX = 48

    const val DEFAULT_CURSOR_SIZE_PERCENT = 50
    const val MIN_CURSOR_SIZE_PERCENT = 1
    const val MAX_CURSOR_SIZE_PERCENT = 100

    /**
     * Converts the user-selected PC Arrow Size (`16px`..`48px`, default `24px`) directly into a
     * crisp vector Canvas scale multiplier (`0.667x` at 16px -> `1.000x` at 24px -> `2.000x` at 48px).
     */
    fun cursorSizePxToScale(sizePx: Int): Float {
        val clamped = sizePx.coerceIn(MIN_CURSOR_SIZE_PX, MAX_CURSOR_SIZE_PX)
        return clamped.toFloat() / DEFAULT_CURSOR_SIZE_PX.toFloat()
    }

    /**
     * Maps a user-facing 1%..100% slider percentage smoothly to a crisp vector Canvas scale factor
     * (`0.40x` at 1% micro-pointer -> `~1.09x` at 50% standard desktop pointer -> `1.80x` at 100% XL).
     */
    fun cursorSizePercentToScale(percent: Int): Float {
        val clamped = percent.coerceIn(MIN_CURSOR_SIZE_PERCENT, MAX_CURSOR_SIZE_PERCENT)
        val normalized = (clamped - MIN_CURSOR_SIZE_PERCENT).toFloat() /
            (MAX_CURSOR_SIZE_PERCENT - MIN_CURSOR_SIZE_PERCENT).toFloat()
        return 0.40f + normalized * 1.40f
    }

    fun isPcModeEnabled(context: Context): Boolean {
        if (!FeatureFlags.isPcModeEnabled) return false
        return context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_PC_MODE, false)
    }

    fun setPcModeEnabled(context: Context, enabled: Boolean) {
        val prefs = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val editor = prefs.edit()
            .putBoolean(KEY_PC_MODE, enabled)
            .putBoolean(KEY_PENDING_BOOT_SPLASH, true)
        if (!enabled) {
            editor.putString(KEY_INPUT_MODE, BrowserInputMode.TOUCH_MOBILE.storageKey)
        } else {
            val current = BrowserInputMode.fromRawOrNull(prefs.getString(KEY_INPUT_MODE, null))
            if (current == null || current == BrowserInputMode.TOUCH_MOBILE) {
                val restored = getLastPcInputMode(context)
                editor.putString(KEY_INPUT_MODE, restored.storageKey)
            }
        }
        editor.commit()
    }

    /**
     * Non-blocking seamless PC Mode state persistence used for live in-app toggles.
     * Uses `apply()` so the main thread is never blocked by disk I/O and explicitly clears
     * `KEY_PENDING_BOOT_SPLASH` so future configuration/resume events never replay the boot splash.
     */
    fun setPcModeEnabledSeamlessly(
        context: Context,
        enabled: Boolean,
        resolvedInputMode: BrowserInputMode? = null
    ) {
        val prefs = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val editor = prefs.edit()
            .putBoolean(KEY_PC_MODE, enabled)
            .putBoolean(KEY_PENDING_BOOT_SPLASH, false)
        if (!enabled) {
            editor.putString(KEY_INPUT_MODE, BrowserInputMode.TOUCH_MOBILE.storageKey)
        } else {
            val targetInput = resolvedInputMode?.takeIf { it.requiresPcMode } ?: run {
                val current = BrowserInputMode.fromRawOrNull(prefs.getString(KEY_INPUT_MODE, null))
                if (current != null && current.requiresPcMode) current else getLastPcInputMode(context)
            }
            editor.putString(KEY_INPUT_MODE, targetInput.storageKey)
            editor.putString(KEY_LAST_PC_INPUT_MODE, targetInput.storageKey)
        }
        editor.apply()
    }

    fun getInputMode(context: Context): BrowserInputMode {
        if (!FeatureFlags.isPcModeEnabled) return BrowserInputMode.TOUCH_MOBILE
        val prefs = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val pcEnabled = prefs.getBoolean(KEY_PC_MODE, false)
        val rawInput = prefs.getString(KEY_INPUT_MODE, null)
        val pointerMode = getPointerMode(context)
        return BrowserInputMode.resolve(rawInput, pcEnabled, pointerMode)
    }

    fun getLastPcInputMode(context: Context): BrowserInputMode {
        val raw = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LAST_PC_INPUT_MODE, null)
        val parsed = BrowserInputMode.fromRawOrNull(raw)
        return if (parsed != null && parsed.requiresPcMode) {
            parsed
        } else {
            val ptr = getPointerMode(context)
            if (ptr == PcPointerMode.NORMAL) BrowserInputMode.PC_TOUCHSCREEN else BrowserInputMode.PC_VIRTUAL_TOUCHPAD
        }
    }

    fun setInputMode(context: Context, mode: BrowserInputMode) {
        val prefs = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val editor = prefs.edit()
            .putString(KEY_INPUT_MODE, mode.storageKey)
            .putBoolean(KEY_PC_MODE, mode.requiresPcMode)
            .putBoolean(KEY_PENDING_BOOT_SPLASH, false)
        if (mode.requiresPcMode) {
            editor.putString(KEY_LAST_PC_INPUT_MODE, mode.storageKey)
            val compatiblePointer = mode.toCompatiblePointerMode()
            editor.putString(KEY_POINTER_MODE, compatiblePointer.storageKey)
            if (compatiblePointer != PcPointerMode.NORMAL) {
                editor.putString(KEY_LAST_VIRTUAL_POINTER_MODE, compatiblePointer.storageKey)
            }
        }
        editor.apply()
    }

    fun getTouchpadSettings(context: Context): TouchpadSettings {
        val prefs = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return TouchpadSettings(
            pointerSpeed = prefs.getFloat(KEY_POINTER_SPEED, DEFAULT_POINTER_SPEED),
            pointerSensitivity = prefs.getFloat(KEY_CURSOR_SENSITIVITY, DEFAULT_SENSITIVITY),
            tapToClick = prefs.getBoolean(KEY_TAP_TO_CLICK, true),
            naturalScrolling = prefs.getBoolean(KEY_NATURAL_SCROLLING, true),
            twoFingerScrolling = prefs.getBoolean(KEY_TWO_FINGER_SCROLLING, true),
            rightClickGesture = prefs.getBoolean(KEY_RIGHT_CLICK_GESTURE, true),
            dragAndDrop = prefs.getBoolean(KEY_DRAG_AND_DROP, true),
            showClickButtons = prefs.getBoolean(KEY_SHOW_CLICK_BUTTONS, false),
            threeFingerHoldExit = prefs.getBoolean(KEY_THREE_FINGER_HOLD_EXIT, true)
        ).sanitized()
    }

    fun setTouchpadSettings(context: Context, settings: TouchpadSettings) {
        val clean = settings.sanitized()
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putFloat(KEY_POINTER_SPEED, clean.pointerSpeed)
            .putFloat(KEY_CURSOR_SENSITIVITY, clean.pointerSensitivity)
            .putBoolean(KEY_TAP_TO_CLICK, clean.tapToClick)
            .putBoolean(KEY_NATURAL_SCROLLING, clean.naturalScrolling)
            .putBoolean(KEY_TWO_FINGER_SCROLLING, clean.twoFingerScrolling)
            .putBoolean(KEY_RIGHT_CLICK_GESTURE, clean.rightClickGesture)
            .putBoolean(KEY_DRAG_AND_DROP, clean.dragAndDrop)
            .putBoolean(KEY_SHOW_CLICK_BUTTONS, clean.showClickButtons)
            .putBoolean(KEY_THREE_FINGER_HOLD_EXIT, clean.threeFingerHoldExit)
            .apply()
    }

    fun isPcOnboardingCompleted(context: Context): Boolean {
        return context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_PC_ONBOARDING_COMPLETED, false)
    }

    fun setPcOnboardingCompleted(context: Context, completed: Boolean) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_PC_ONBOARDING_COMPLETED, completed)
            .apply()
    }

    fun resetPcOnboarding(context: Context) {
        setPcOnboardingCompleted(context, false)
    }

    fun getPointerMode(context: Context): PcPointerMode {
        val raw = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_POINTER_MODE, PcPointerMode.CLASSIC.storageKey)
        return PcPointerMode.fromRaw(raw)
    }

    fun setPointerMode(context: Context, mode: PcPointerMode) {
        val prefs = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val editor = prefs.edit()
            .putString(KEY_POINTER_MODE, mode.storageKey)
        if (mode != PcPointerMode.NORMAL) {
            editor.putString(KEY_LAST_VIRTUAL_POINTER_MODE, mode.storageKey)
        }
        // Keep input mode synchronized when PC mode is enabled
        if (prefs.getBoolean(KEY_PC_MODE, false)) {
            val mappedInput = when (mode) {
                PcPointerMode.NORMAL -> BrowserInputMode.PC_TOUCHSCREEN
                PcPointerMode.CLASSIC, PcPointerMode.ADVANCE -> BrowserInputMode.PC_VIRTUAL_TOUCHPAD
            }
            editor.putString(KEY_INPUT_MODE, mappedInput.storageKey)
            editor.putString(KEY_LAST_PC_INPUT_MODE, mappedInput.storageKey)
        }
        editor.apply()
    }

    fun getLastActiveVirtualPointerMode(context: Context): PcPointerMode {
        val raw = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LAST_VIRTUAL_POINTER_MODE, PcPointerMode.CLASSIC.storageKey)
        val parsed = PcPointerMode.fromRaw(raw)
        return if (parsed == PcPointerMode.NORMAL) PcPointerMode.CLASSIC else parsed
    }

    fun getCursorSensitivity(context: Context): Float {
        return context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getFloat(KEY_CURSOR_SENSITIVITY, DEFAULT_SENSITIVITY)
            .coerceIn(MIN_SENSITIVITY, MAX_SENSITIVITY)
    }

    fun setCursorSensitivity(context: Context, sensitivity: Float) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putFloat(KEY_CURSOR_SENSITIVITY, sensitivity.coerceIn(MIN_SENSITIVITY, MAX_SENSITIVITY))
            .apply()
    }

    fun getCursorSizePx(context: Context): Int {
        return context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_CURSOR_SIZE_PX, DEFAULT_CURSOR_SIZE_PX)
            .coerceIn(MIN_CURSOR_SIZE_PX, MAX_CURSOR_SIZE_PX)
    }

    fun setCursorSizePx(context: Context, sizePx: Int) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_CURSOR_SIZE_PX, sizePx.coerceIn(MIN_CURSOR_SIZE_PX, MAX_CURSOR_SIZE_PX))
            .apply()
    }

    fun getCursorSizePercent(context: Context): Int {
        return context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_CURSOR_SIZE_PERCENT, DEFAULT_CURSOR_SIZE_PERCENT)
            .coerceIn(MIN_CURSOR_SIZE_PERCENT, MAX_CURSOR_SIZE_PERCENT)
    }

    fun setCursorSizePercent(context: Context, percent: Int) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_CURSOR_SIZE_PERCENT, percent.coerceIn(MIN_CURSOR_SIZE_PERCENT, MAX_CURSOR_SIZE_PERCENT))
            .apply()
    }

    fun consumePendingBootSplash(context: Context): Boolean {
        val prefs = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val pending = prefs.getBoolean(KEY_PENDING_BOOT_SPLASH, false)
        if (pending) {
            prefs.edit().putBoolean(KEY_PENDING_BOOT_SPLASH, false).apply()
        }
        return FeatureFlags.isPcModeEnabled && pending
    }
}
