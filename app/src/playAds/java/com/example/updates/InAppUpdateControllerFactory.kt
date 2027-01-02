package com.example.updates

import android.content.Context

object InAppUpdateControllerFactory {
    fun create(context: Context): InAppUpdateController {
        return PlayInAppUpdateController(context.applicationContext)
    }
}
