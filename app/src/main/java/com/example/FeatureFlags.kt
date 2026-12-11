package com.example

import androidx.annotation.VisibleForTesting

/**
 * Centralized release feature flags for VEYRA Browser.
 *
 * For the v1.0.0 public release, incomplete PC Mode is temporarily hidden while preserving
 * its entire implementation (Ubuntu Desktop Shell, Virtual Touchpad, Cursor/Pointer engine,
 * WebExtension bridge, resources, and preferences). Flipping [PC_MODE_ENABLED] to `true` in a
 * future update restores all PC Mode entry points and settings cleanly.
 */
object FeatureFlags {

    /**
     * Master release flag controlling PC Mode visibility and accessibility.
     * Must remain `false` for v1.0.0 public release.
     */
    const val PC_MODE_ENABLED: Boolean = false

    @Volatile
    private var pcModeOverrideForTesting: Boolean? = null

    /**
     * Runtime gate respected by all PC Mode UI entry points, menus, settings, navigation,
     * and persistence reads. Always evaluates to [PC_MODE_ENABLED] in production builds.
     */
    val isPcModeEnabled: Boolean
        get() = pcModeOverrideForTesting ?: PC_MODE_ENABLED

    @VisibleForTesting
    internal fun setPcModeOverrideForTesting(enabled: Boolean?) {
        pcModeOverrideForTesting = enabled
    }
}
