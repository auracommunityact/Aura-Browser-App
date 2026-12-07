package com.example.settings

import android.content.Context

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
 * Synchronous persistent storage for VEYRA PC Mode (Ubuntu/Xfce Desktop Environment),
 * pointer mode, and cursor sensitivity. Mirrors DataStore so MainActivity.onCreate()
 * immediately locks landscape, enters fullscreen, and plays the 1.5s Ubuntu boot splash.
 */
object PcModeStore {

    private const val PREFS_NAME = "veyra_pc_mode_prefs"
    private const val KEY_PC_MODE = "pcMode"
    private const val KEY_POINTER_MODE = "pcPointerMode"
    private const val KEY_LAST_VIRTUAL_POINTER_MODE = "pcLastVirtualPointerMode"
    private const val KEY_CURSOR_SENSITIVITY = "pcCursorSensitivity"
    private const val KEY_CURSOR_SIZE = "pcCursorSize"
    private const val KEY_PENDING_BOOT_SPLASH = "pc_mode_pending_boot_splash"

    const val DEFAULT_SENSITIVITY = 1.6f
    const val MIN_SENSITIVITY = 0.8f
    const val MAX_SENSITIVITY = 3.0f

    const val DEFAULT_CURSOR_SIZE = 1.0f
    const val MIN_CURSOR_SIZE = 0.75f
    const val MAX_CURSOR_SIZE = 1.80f

    fun isPcModeEnabled(context: Context): Boolean {
        return context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_PC_MODE, false)
    }

    fun setPcModeEnabled(context: Context, enabled: Boolean) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_PC_MODE, enabled)
            .putBoolean(KEY_PENDING_BOOT_SPLASH, true)
            .commit()
    }

    fun getPointerMode(context: Context): PcPointerMode {
        val raw = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_POINTER_MODE, PcPointerMode.CLASSIC.storageKey)
        return PcPointerMode.fromRaw(raw)
    }

    fun setPointerMode(context: Context, mode: PcPointerMode) {
        val editor = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_POINTER_MODE, mode.storageKey)
        if (mode != PcPointerMode.NORMAL) {
            editor.putString(KEY_LAST_VIRTUAL_POINTER_MODE, mode.storageKey)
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

    fun getCursorSize(context: Context): Float {
        return context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getFloat(KEY_CURSOR_SIZE, DEFAULT_CURSOR_SIZE)
            .coerceIn(MIN_CURSOR_SIZE, MAX_CURSOR_SIZE)
    }

    fun setCursorSize(context: Context, size: Float) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putFloat(KEY_CURSOR_SIZE, size.coerceIn(MIN_CURSOR_SIZE, MAX_CURSOR_SIZE))
            .apply()
    }

    fun consumePendingBootSplash(context: Context): Boolean {
        val prefs = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val pending = prefs.getBoolean(KEY_PENDING_BOOT_SPLASH, false)
        if (pending) {
            prefs.edit().putBoolean(KEY_PENDING_BOOT_SPLASH, false).apply()
        }
        return pending
    }
}
