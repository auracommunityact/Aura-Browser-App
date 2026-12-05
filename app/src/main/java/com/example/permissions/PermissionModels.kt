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
