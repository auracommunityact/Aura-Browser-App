package com.example.ui.pcmode

import android.os.Handler
import android.os.Looper
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.WebExtension
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Multi-state PC cursor icons rendered dynamically based on what sits directly under
 * the virtual cursor in webpages, iframes (`document.elementFromPoint`), or native desktop UI.
 */
enum class PcCursorType(val cssToken: String) {
    DEFAULT("default"),
    POINTER("pointer"),
    TEXT("text"),
    MOVE("move"),
    EW_RESIZE("ew-resize"),
    NS_RESIZE("ns-resize"),
    NWSE_RESIZE("nwse-resize"),
    NESW_RESIZE("nesw-resize");

    companion object {
        fun fromCssToken(raw: String?): PcCursorType {
            return when (raw?.trim()?.lowercase(Locale.US)) {
                "pointer" -> POINTER
                "text", "vertical-text" -> TEXT
                "move", "grab", "grabbing", "all-scroll" -> MOVE
                "ew-resize", "col-resize", "e-resize", "w-resize" -> EW_RESIZE
                "ns-resize", "row-resize", "n-resize", "s-resize" -> NS_RESIZE
                "nwse-resize", "nw-resize", "se-resize" -> NWSE_RESIZE
                "nesw-resize", "ne-resize", "sw-resize" -> NESW_RESIZE
                else -> DEFAULT
            }
        }
    }
}

/**
 * Native Kotlin bridge to VEYRA's built-in PC Mode WebExtension (`veyra-pcmode@veyra.aurastudio`).
 *
 * Responsibilities:
 * 1. Installs and connects to the PC Mode WebExtension running across all pages & iframes.
 * 2. Synchronizes PC Mode active state (`pc_state`) so zoom locking and `inputmode="none"`
 *    apply strictly when PC Mode is active and restore cleanly when PC Mode is off.
 * 3. Relays explicit manual `unlock_keyboard` / `lock_keyboard` commands from the Veyra
 *    Floating Action Ball Menu into the active webpage/iframe.
 * 4. Streams real-time DOM cursor type changes (`default`, `pointer`, `text`, `move`,
 *    `ew-resize`, `ns-resize`, `nwse-resize`, `nesw-resize`) to [webCursorType].
 */
object GeckoPcModeBridge {

    private const val TAG = "GeckoPcModeBridge"
    private const val EXTENSION_LOCATION = "resource://android/assets/extensions/veyra_pcmode/"
    private const val EXTENSION_ID = "veyra-pcmode@veyra.aurastudio"
    private const val NATIVE_APP_NAME = "veyraPcMode"

    private val extensionInstalled = AtomicBoolean(false)
    private val extensionInstalling = AtomicBoolean(false)
    private val activePortRef = AtomicReference<WebExtension.Port?>(null)

    @Volatile
    private var pcModeEnabled: Boolean = false

    @Volatile
    private var keyboardUnlocked: Boolean = false

    private val _webCursorType = MutableStateFlow(PcCursorType.DEFAULT)
    val webCursorType: StateFlow<PcCursorType> = _webCursorType.asStateFlow()

    private val _hasFocusedWebInput = MutableStateFlow(false)
    val hasFocusedWebInput: StateFlow<Boolean> = _hasFocusedWebInput.asStateFlow()

    private val _keyboardRelockedCounter = MutableStateFlow(0)
    val keyboardRelockedCounter: StateFlow<Int> = _keyboardRelockedCounter.asStateFlow()

    private val _stickyConsumedCounter = MutableStateFlow(0)
    val stickyConsumedCounter: StateFlow<Int> = _stickyConsumedCounter.asStateFlow()

    private val _isTaskbarAutoHidden = MutableStateFlow(false)
    val isTaskbarAutoHidden: StateFlow<Boolean> = _isTaskbarAutoHidden.asStateFlow()

    @Volatile
    var onWebClipboardCopy: ((String) -> Unit)? = null

    fun syncWithRuntime(
        runtime: GeckoRuntime?,
        enabled: Boolean,
        isKeyboardUnlocked: Boolean = keyboardUnlocked
    ) {
        pcModeEnabled = enabled
        keyboardUnlocked = enabled && isKeyboardUnlocked
        if (!enabled) {
            _webCursorType.value = PcCursorType.DEFAULT
            _hasFocusedWebInput.value = false
            _isTaskbarAutoHidden.value = false
        }
        if (runtime == null) return

        runOnMainThread {
            ensureBuiltInExtensionInstalled(runtime)
            pushPcState()
        }
    }

    fun unlockWebKeyboard() {
        if (!pcModeEnabled) return
        keyboardUnlocked = true
        runOnMainThread {
            postJson(JSONObject().put("type", "unlock_keyboard"))
        }
    }

    fun lockWebKeyboard() {
        keyboardUnlocked = false
        runOnMainThread {
            postJson(JSONObject().put("type", "lock_keyboard"))
        }
    }

    fun syncStickyModifiers(state: StickyModifiersState) {
        runOnMainThread {
            postJson(
                JSONObject()
                    .put("type", "sticky_modifiers")
                    .put("ctrl", state.ctrl.isActive)
                    .put("alt", state.alt.isActive)
                    .put("shift", state.shift.isActive)
                    .put("ctrlLocked", state.ctrl.isLocked)
                    .put("altLocked", state.alt.isLocked)
                    .put("shiftLocked", state.shift.isLocked)
            )
        }
    }

    fun dispatchPcHardwareKey(
        spec: PcHardwareKeySpec,
        ctrlKey: Boolean,
        altKey: Boolean,
        shiftKey: Boolean,
        metaKey: Boolean
    ) {
        runOnMainThread {
            postJson(
                JSONObject()
                    .put("type", "dispatch_pc_key")
                    .put("key", spec.domKey)
                    .put("code", spec.domCode)
                    .put("keyCode", spec.keyCode)
                    .put("ctrlKey", ctrlKey)
                    .put("altKey", altKey)
                    .put("shiftKey", shiftKey)
                    .put("metaKey", metaKey)
                    .put("sendKeyPress", spec.sendKeyPress)
            )
        }
    }

    fun dispatchWebEditCommand(command: String, text: String = "") {
        if (!pcModeEnabled) return
        runOnMainThread {
            postJson(
                JSONObject()
                    .put("type", "web_edit_command")
                    .put("command", command)
                    .put("text", text)
            )
        }
    }

    fun probeWebCursorAt(normX: Float, normY: Float) {
        if (!pcModeEnabled) return
        runOnMainThread {
            postJson(
                JSONObject()
                    .put("type", "probe_cursor")
                    .put("nx", normX.coerceIn(0f, 1f).toDouble())
                    .put("ny", normY.coerceIn(0f, 1f).toDouble())
            )
        }
    }

    fun resetWebCursor() {
        _webCursorType.value = PcCursorType.DEFAULT
    }

    fun resetTaskbarAutoHide() {
        _isTaskbarAutoHidden.value = false
    }

    private fun ensureBuiltInExtensionInstalled(runtime: GeckoRuntime) {
        if (extensionInstalled.get() || !extensionInstalling.compareAndSet(false, true)) {
            return
        }
        runOnMainThread {
            try {
                runtime.webExtensionController
                    .ensureBuiltIn(EXTENSION_LOCATION, EXTENSION_ID)
                    .accept(
                        { extension ->
                            extensionInstalling.set(false)
                            if (extension != null) {
                                extensionInstalled.set(true)
                                bindExtensionMessaging(extension)
                            }
                        },
                        { error ->
                            extensionInstalling.set(false)
                            PcModeCrashLogger.logWarning(
                                phase = "gecko_pcmode_ext_install",
                                message = "Built-in PC Mode WebExtension unavailable",
                                throwable = error
                            )
                        }
                    )
            } catch (t: Throwable) {
                extensionInstalling.set(false)
                PcModeCrashLogger.logError(
                    phase = "gecko_pcmode_ext_ensure",
                    message = "Failed ensuring built-in PC Mode WebExtension",
                    throwable = t
                )
            }
        }
    }

    private fun bindExtensionMessaging(extension: WebExtension) {
        val messageDelegate = object : WebExtension.MessageDelegate {
            override fun onConnect(port: WebExtension.Port) {
                activePortRef.set(port)
                port.setDelegate(object : WebExtension.PortDelegate {
                    override fun onPortMessage(message: Any, port: WebExtension.Port) {
                        handleExtensionMessage(message)
                    }

                    override fun onDisconnect(port: WebExtension.Port) {
                        activePortRef.compareAndSet(port, null)
                    }
                })
                pushPcState()
            }
        }
        try {
            extension.setMessageDelegate(messageDelegate, NATIVE_APP_NAME)
        } catch (t: Throwable) {
            PcModeCrashLogger.logError(
                phase = "gecko_pcmode_ext_delegate",
                message = "Failed binding PC Mode WebExtension message delegate",
                throwable = t
            )
        }
    }

    private fun handleExtensionMessage(rawMessage: Any) {
        val json = rawMessage as? JSONObject ?: return
        when (json.optString("type")) {
            "ready" -> pushPcState()
            "cursor_change" -> {
                if (pcModeEnabled) {
                    _webCursorType.value = PcCursorType.fromCssToken(json.optString("cursor"))
                }
            }
            "editable_focus" -> {
                _hasFocusedWebInput.value = json.optBoolean("focused", false)
            }
            "keyboard_relocked" -> {
                keyboardUnlocked = false
                _keyboardRelockedCounter.value = _keyboardRelockedCounter.value + 1
            }
            "sticky_consumed" -> {
                _stickyConsumedCounter.value = _stickyConsumedCounter.value + 1
            }
            "clipboard_copy_text" -> {
                val copied = json.optString("text", "")
                if (copied.isNotEmpty()) {
                    onWebClipboardCopy?.invoke(copied)
                }
            }
            "scroll_direction" -> {
                if (pcModeEnabled) {
                    _isTaskbarAutoHidden.value = json.optBoolean("hiding", false)
                }
            }
        }
    }

    private fun pushPcState() {
        postJson(
            JSONObject()
                .put("type", "pc_state")
                .put("enabled", pcModeEnabled)
                .put("keyboardUnlocked", keyboardUnlocked)
        )
    }

    private fun postJson(payload: JSONObject) {
        val port = activePortRef.get() ?: return
        runCatching {
            port.postMessage(payload)
        }.onFailure { err ->
            PcModeCrashLogger.logWarning(
                phase = "gecko_pcmode_ext_post",
                message = "Failed posting message to PC Mode extension",
                throwable = err
            )
        }
    }

    private fun runOnMainThread(action: () -> Unit) {
        val mainLooper = Looper.getMainLooper()
        if (mainLooper == null || Looper.myLooper() == mainLooper) {
            action()
        } else {
            Handler(mainLooper).post(action)
        }
    }
}
