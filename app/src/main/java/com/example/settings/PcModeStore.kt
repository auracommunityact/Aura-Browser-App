package com.example.settings

import android.content.Context

/**
 * Synchronous persistent storage for VEYRA PC Mode (Ubuntu/Xfce Desktop Environment).
 * Mirrors the DataStore preference so MainActivity.onCreate() can immediately lock
 * landscape orientation, apply fullscreen immersive mode, and play the 1.5s Ubuntu
 * boot splash on relaunch before the first Compose frame renders.
 */
object PcModeStore {

    private const val PREFS_NAME = "veyra_pc_mode_prefs"
    private const val KEY_PC_MODE = "pcMode"
    private const val KEY_PENDING_BOOT_SPLASH = "pc_mode_pending_boot_splash"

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
            .putBoolean(KEY_PENDING_BOOT_SPLASH, enabled)
            .commit()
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
