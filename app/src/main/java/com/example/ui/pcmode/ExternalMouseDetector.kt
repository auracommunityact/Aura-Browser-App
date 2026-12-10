package com.example.ui.pcmode

import android.content.Context
import android.content.Intent
import android.hardware.input.InputManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.InputDevice
import android.view.MotionEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Snapshot describing a physical USB or Bluetooth pointing device detected via Android's
 * [InputManager] / [InputDevice] APIs.
 */
data class ConnectedExternalMouse(
    val deviceId: Int,
    val name: String,
    val isExternal: Boolean,
    val supportsRelativePointer: Boolean
)

/**
 * Real Android Hardware Mouse Detector using [InputManager] + [InputManager.InputDeviceListener].
 *
 * Key guarantees:
 * - Detects real connected USB & Bluetooth mice (`SOURCE_MOUSE` / `SOURCE_MOUSE_RELATIVE`)
 *   while excluding virtual Android input devices (`device.isVirtual`) and standard touchscreens.
 * - Live connect / disconnect monitoring via [start] and [stop] without requiring any dangerous
 *   Android Bluetooth or Location runtime permissions.
 * - Never auto-switches the user's selected [com.example.settings.BrowserInputMode]; exposes pure
 *   observable hardware connection status ([connectedMice], [hasExternalMouse]).
 * - Provides [openSystemBluetoothSettings] to launch Android's native Bluetooth settings screen
 *   when the user wants to pair a mouse (no fake in-app pairing UI).
 */
class ExternalMouseDetector(
    context: Context
) {
    private val appContext = context.applicationContext
    private val inputManager = appContext.getSystemService(Context.INPUT_SERVICE) as? InputManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _connectedMice = MutableStateFlow<List<ConnectedExternalMouse>>(emptyList())
    val connectedMice: StateFlow<List<ConnectedExternalMouse>> = _connectedMice.asStateFlow()

    private val _hasExternalMouse = MutableStateFlow(false)
    val hasExternalMouse: StateFlow<Boolean> = _hasExternalMouse.asStateFlow()

    @Volatile
    private var isListening = false

    private val deviceListener = object : InputManager.InputDeviceListener {
        override fun onInputDeviceAdded(deviceId: Int) = refreshConnectedMice()
        override fun onInputDeviceRemoved(deviceId: Int) = refreshConnectedMice()
        override fun onInputDeviceChanged(deviceId: Int) = refreshConnectedMice()
    }

    fun start() {
        if (isListening) {
            refreshConnectedMice()
            return
        }
        isListening = true
        refreshConnectedMice()
        runCatching {
            inputManager?.registerInputDeviceListener(deviceListener, mainHandler)
        }.onFailure { err ->
            PcModeCrashLogger.logWarning(
                phase = "external_mouse_register",
                message = "Unable to register InputManager device listener; continuing without live hotplug",
                throwable = err
            )
        }
    }

    fun stop() {
        if (!isListening) return
        isListening = false
        runCatching {
            inputManager?.unregisterInputDeviceListener(deviceListener)
        }.onFailure { err ->
            PcModeCrashLogger.logWarning(
                phase = "external_mouse_unregister",
                message = "Unable to unregister InputManager device listener",
                throwable = err
            )
        }
    }

    fun refreshConnectedMice() {
        val mgr = inputManager
        if (mgr == null) {
            updateDevices(emptyList())
            return
        }
        val deviceIds = runCatching { mgr.inputDeviceIds }.getOrNull() ?: intArrayOf()
        val detected = buildList {
            for (deviceId in deviceIds) {
                val device = runCatching { mgr.getInputDevice(deviceId) }.getOrNull() ?: continue
                if (runCatching { isPhysicalExternalMouse(device) }.getOrDefault(false)) {
                    val isExt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        runCatching { device.isExternal }.getOrDefault(false)
                    } else {
                        runCatching { !device.isVirtual }.getOrDefault(false)
                    }
                    val supportsRel = (device.sources and InputDevice.SOURCE_MOUSE_RELATIVE) ==
                        InputDevice.SOURCE_MOUSE_RELATIVE
                    add(
                        ConnectedExternalMouse(
                            deviceId = device.id,
                            name = device.name?.trim().takeUnless { it.isNullOrEmpty() } ?: "External Mouse",
                            isExternal = isExt,
                            supportsRelativePointer = supportsRel
                        )
                    )
                }
            }
        }
        updateDevices(detected)
    }

    internal fun updateDevices(devices: List<ConnectedExternalMouse>) {
        _connectedMice.value = devices
        _hasExternalMouse.value = devices.isNotEmpty()
    }

    companion object {
        /**
         * Pure classification helper usable in JVM/Robolectric unit tests and runtime scans.
         * Returns `true` strictly for non-virtual hardware pointing devices advertising
         * `SOURCE_MOUSE` or `SOURCE_MOUSE_RELATIVE` (including USB/Bluetooth mice & external trackpads).
         */
        fun isPhysicalMouseDescriptor(
            sources: Int,
            isVirtual: Boolean,
            name: String? = null
        ): Boolean {
            if (isVirtual) return false
            val hasMouseSource = (sources and InputDevice.SOURCE_MOUSE) == InputDevice.SOURCE_MOUSE ||
                (sources and InputDevice.SOURCE_MOUSE_RELATIVE) == InputDevice.SOURCE_MOUSE_RELATIVE
            if (!hasMouseSource) return false
            // Exclude Android's synthetic uinput/virtual-sensor stubs if any masquerade as non-virtual
            val lowerName = name?.lowercase().orEmpty()
            if (lowerName.contains("virtual") && lowerName.contains("touch")) return false
            return true
        }

        fun isPhysicalExternalMouse(device: InputDevice): Boolean {
            return isPhysicalMouseDescriptor(
                sources = device.sources,
                isVirtual = device.isVirtual,
                name = device.name
            )
        }

        /**
         * Identifies whether a live [MotionEvent] originated from a real hardware USB/Bluetooth
         * mouse (and NOT from VEYRA's own [SyntheticPointerDispatch] virtual cursor injection).
         */
        fun isPhysicalMouseMotionEvent(event: MotionEvent): Boolean {
            if (SyntheticPointerDispatch.isActive) return false
            val isMouseSource = event.isFromSource(InputDevice.SOURCE_MOUSE) ||
                event.isFromSource(InputDevice.SOURCE_MOUSE_RELATIVE)
            if (isMouseSource) return true
            if (event.pointerCount > 0) {
                for (i in 0 until event.pointerCount) {
                    if (event.getToolType(i) == MotionEvent.TOOL_TYPE_MOUSE) {
                        return true
                    }
                }
            }
            return false
        }

        /**
         * Opens Android's official system Bluetooth settings so the user can pair or manage
         * a Bluetooth mouse using the OS pairing workflow.
         */
        fun openSystemBluetoothSettings(context: Context): Boolean {
            val intent = Intent(Settings.ACTION_BLUETOOTH_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return runCatching {
                context.startActivity(intent)
                true
            }.getOrDefault(false)
        }
    }
}
