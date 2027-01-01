package com.example

import android.app.Application
import com.example.ads.VeyraAdMobManager
import com.example.ai.runtime.VeyraAIManager
import com.example.update.InAppUpdateManager

/**
 * Application-scoped entry point that initializes and retains process-wide VEYRA singletons
 * (including [VeyraAIManager] for persistent one-time Gemma 4 runtime management,
 * asynchronous [VeyraAdMobManager] setup, and Google Play [InAppUpdateManager]).
 */
class VeyraApplication : Application() {

    lateinit var aiManager: VeyraAIManager
        private set

    lateinit var inAppUpdateManager: InAppUpdateManager
        private set

    override fun onCreate() {
        super.onCreate()
        aiManager = VeyraAIManager.initialize(this)
        inAppUpdateManager = InAppUpdateManager(this)
        VeyraAdMobManager.initializeAsync(this)
    }
}
