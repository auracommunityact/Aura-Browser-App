package com.example.permissions

import android.Manifest
import android.os.Build
import android.webkit.PermissionRequest
import java.util.UUID

enum class PermissionState(val displayName: String) {
    ALLOW("Allow"),
    BLOCK("Block"),
    ASK("Ask");

    companion object {
        fun fromRaw(raw: String?): PermissionState =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: ASK
    }
}

enum class PermissionDecision {
    ALLOW_THIS_VISIT,
    ALLOW_WHILE_USING,
    BLOCK
}

enum class WebsitePermissionType(
    val displayName: String,
    val explanation: String,
    val requiresSecureOrigin: Boolean,
    val defaultState: PermissionState,
    val supportsAskState: Boolean
) {
    CAMERA(
        displayName = "Camera",
        explanation = "Access your device camera for photos, scanning, or video calls.",
        requiresSecureOrigin = true,
        defaultState = PermissionState.ASK,
        supportsAskState = true
    ),
    MICROPHONE(
        displayName = "Microphone",
        explanation = "Access your device microphone for audio recording or voice calls.",
        requiresSecureOrigin = true,
        defaultState = PermissionState.ASK,
        supportsAskState = true
    ),
    LOCATION(
        displayName = "Location",
        explanation = "Know your device's location to provide local maps, weather, or nearby results.",
        requiresSecureOrigin = true,
        defaultState = PermissionState.ASK,
        supportsAskState = true
    ),
    NOTIFICATIONS(
        displayName = "Notifications",
        explanation = "Send alerts and updates to your Aura Notification Center while visiting this site.",
        requiresSecureOrigin = true,
        defaultState = PermissionState.ASK,
        supportsAskState = true
    ),
    CLIPBOARD(
        displayName = "Clipboard",
        explanation = "Read or write text via the system clipboard when interacting with the page.",
        requiresSecureOrigin = true,
        defaultState = PermissionState.ASK,
        supportsAskState = true
    ),
    PROTECTED_MEDIA(
        displayName = "Protected Media",
        explanation = "Verify device playback keys for DRM-protected audio or video content.",
        requiresSecureOrigin = true,
        defaultState = PermissionState.ASK,
        supportsAskState = true
    ),
    JAVASCRIPT(
        displayName = "JavaScript",
        explanation = "Allow interactive scripts and web applications to run on this website.",
        requiresSecureOrigin = false,
        defaultState = PermissionState.ALLOW,
        supportsAskState = false
    ),
    IMAGES(
        displayName = "Images",
        explanation = "Automatically load and display images on this website.",
        requiresSecureOrigin = false,
        defaultState = PermissionState.ALLOW,
        supportsAskState = false
    ),
    POPUPS(
        displayName = "Pop-ups & Redirects",
        explanation = "Allow this website to open additional windows or script-initiated pop-ups.",
        requiresSecureOrigin = false,
        defaultState = PermissionState.BLOCK,
        supportsAskState = false
    ),
    AUTO_DOWNLOADS(
        displayName = "Automatic Downloads",
        explanation = "Allow this website to start file downloads without asking each time.",
        requiresSecureOrigin = false,
        defaultState = PermissionState.ASK,
        supportsAskState = true
    );

    fun requiredAndroidPermissions(): List<String> = when (this) {
        CAMERA -> listOf(Manifest.permission.CAMERA)
        MICROPHONE -> listOf(Manifest.permission.RECORD_AUDIO)
        LOCATION -> listOf(
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.ACCESS_FINE_LOCATION
        )
        NOTIFICATIONS -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            listOf(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            emptyList()
        }
        else -> emptyList()
    }

    companion object {
        fun fromRaw(raw: String?): WebsitePermissionType? =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }

        fun fromWebViewResource(resource: String): WebsitePermissionType? = when (resource) {
            PermissionRequest.RESOURCE_VIDEO_CAPTURE -> CAMERA
            PermissionRequest.RESOURCE_AUDIO_CAPTURE -> MICROPHONE
            PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID -> PROTECTED_MEDIA
            else -> null
        }

        fun toWebViewResource(type: WebsitePermissionType): String? = when (type) {
            CAMERA -> PermissionRequest.RESOURCE_VIDEO_CAPTURE
            MICROPHONE -> PermissionRequest.RESOURCE_AUDIO_CAPTURE
            PROTECTED_MEDIA -> PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID
            else -> null
        }
    }
}

data class AndroidPermissionStatus(
    val cameraGranted: Boolean = false,
    val microphoneGranted: Boolean = false,
    val preciseLocationGranted: Boolean = false,
    val approximateLocationGranted: Boolean = false,
    val notificationsGranted: Boolean = true,
    val notificationsRuntimeRequired: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
) {
    val anyLocationGranted: Boolean get() = preciseLocationGranted || approximateLocationGranted

    fun isSatisfiedFor(type: WebsitePermissionType): Boolean = when (type) {
        WebsitePermissionType.CAMERA -> cameraGranted
        WebsitePermissionType.MICROPHONE -> microphoneGranted
        WebsitePermissionType.LOCATION -> anyLocationGranted
        WebsitePermissionType.NOTIFICATIONS -> notificationsGranted
        else -> true
    }
}

data class PlatformPermissionCapability(
    val id: String,
    val displayName: String,
    val statusLabel: String,
    val description: String,
    val isSupported: Boolean
)

object WebsitePermissionCapabilities {
    /**
     * Honest runtime capability matrix reflecting what Android GeckoView / WebView
     * genuinely enforces vs. platform-restricted or unsupported APIs.
     */
    fun getAll(): List<PlatformPermissionCapability> = listOf(
        PlatformPermissionCapability(
            id = "camera",
            displayName = "Camera",
            statusLabel = "Supported",
            description = "Enforced via GeckoView onMediaPermissionRequest / WebChromeClient.onPermissionRequest + Android CAMERA.",
            isSupported = true
        ),
        PlatformPermissionCapability(
            id = "microphone",
            displayName = "Microphone",
            statusLabel = "Supported",
            description = "Enforced via GeckoView onMediaPermissionRequest / WebChromeClient.onPermissionRequest + Android RECORD_AUDIO.",
            isSupported = true
        ),
        PlatformPermissionCapability(
            id = "location",
            displayName = "Geolocation",
            statusLabel = "Supported",
            description = "Enforced per origin via GeckoView PERMISSION_GEOLOCATION / onGeolocationPermissionsShowPrompt + Android Location.",
            isSupported = true
        ),
        PlatformPermissionCapability(
            id = "notifications",
            displayName = "Foreground Notifications",
            statusLabel = "Supported",
            description = "Delivered natively via GeckoRuntime.webNotificationDelegate + Android NotificationManager + POST_NOTIFICATIONS.",
            isSupported = true
        ),
        PlatformPermissionCapability(
            id = "file_photo_picker",
            displayName = "File & Photo Selection",
            statusLabel = "System Picker",
            description = "Zero-permission Android SAF / Photo Picker invoked only on user tap; no broad storage permissions requested.",
            isSupported = true
        ),
        PlatformPermissionCapability(
            id = "protected_media",
            displayName = "Protected Media (DRM)",
            statusLabel = "Supported",
            description = "Gated per origin via PERMISSION_MEDIA_KEY_SYSTEM_ACCESS / RESOURCE_PROTECTED_MEDIA_ID.",
            isSupported = true
        ),
        PlatformPermissionCapability(
            id = "clipboard",
            displayName = "Clipboard",
            statusLabel = "Restricted",
            description = "Browser-enforced secure context & user-gesture restriction. Silent background clipboard reads are blocked.",
            isSupported = true
        ),
        PlatformPermissionCapability(
            id = "bluetooth",
            displayName = "Web Bluetooth",
            statusLabel = "Not Supported",
            description = "Not exposed by Mozilla GeckoView or Android System WebView. VEYRA never requests Bluetooth permissions or fakes device access.",
            isSupported = false
        ),
        PlatformPermissionCapability(
            id = "background_web_push",
            displayName = "Background Web Push",
            statusLabel = "Requires Push Relay",
            description = "Foreground & active-session notifications work natively. Closed-app Web Push for arbitrary websites requires a dedicated VAPID/Autopush/FCM relay server.",
            isSupported = false
        )
    )
}

data class PendingPermissionPrompt(
    val id: String = UUID.randomUUID().toString(),
    val tabId: String,
    val origin: String,
    val hostname: String,
    val permissionTypes: List<WebsitePermissionType>,
    val isIncognito: Boolean,
    val requiresAndroidPermission: Boolean,
    val customMessage: String? = null
)
