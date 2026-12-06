package com.example.shortcuts

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Receives Android's official pinned-shortcut confirmation callback from
 * `ShortcutManagerCompat.requestPinShortcut(...)` and notifies the browser UI cleanly.
 */
class ShortcutPinResultReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ACTION_SHORTCUT_PINNED) return
        val label = intent.getStringExtra(EXTRA_PINNED_LABEL).orEmpty().ifBlank { "Shortcut" }
        val kindName = intent.getStringExtra(EXTRA_PINNED_KIND).orEmpty()
        val kind = runCatching { ShortcutKind.valueOf(kindName) }
            .getOrDefault(ShortcutKind.HOME_SCREEN_SHORTCUT)
        _events.tryEmit(ShortcutPinnedEvent(label = label, kind = kind))
    }

    companion object {
        const val ACTION_SHORTCUT_PINNED = "com.veyra.aurastudio.action.SHORTCUT_PINNED"
        const val EXTRA_PINNED_LABEL = "extra_pinned_label"
        const val EXTRA_PINNED_KIND = "extra_pinned_kind"

        private val _events = MutableSharedFlow<ShortcutPinnedEvent>(extraBufferCapacity = 8)
        val events: SharedFlow<ShortcutPinnedEvent> = _events.asSharedFlow()
    }
}
