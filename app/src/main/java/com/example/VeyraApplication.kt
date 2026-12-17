package com.example

import android.app.Application
import com.example.ai.runtime.VeyraAIManager

/**
 * Application-scoped entry point that initializes and retains process-wide VEYRA singletons
 * (including [VeyraAIManager] for persistent one-time Gemma 4 runtime management).
 */
class VeyraApplication : Application() {

    lateinit var aiManager: VeyraAIManager
        private set

    override fun onCreate() {
        super.onCreate()
        aiManager = VeyraAIManager.initialize(this)
    }
}
