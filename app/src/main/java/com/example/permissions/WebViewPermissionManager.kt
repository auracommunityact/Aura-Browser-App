package com.example.permissions

import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Dedicated WebViewPermissionManager implementing strict Two-Level Permission enforcement:
 * - Level A: Android OS runtime permissions (CAMERA, RECORD_AUDIO, LOCATION, POST_NOTIFICATIONS)
 * - Level B: Per-origin Website permissions stored in Room (Normal) or in-memory (Incognito)
 *
 * Supports both GeckoView's [GeckoSession.PermissionDelegate] and legacy WebView permission callbacks.
 */
class WebViewPermissionManager(
    private val repository: WebsitePermissionRepository,
    private val androidChecker: AndroidPermissionChecker,
    private val scope: CoroutineScope,
    private val onRequestAndroidPermissions: (permissions: List<String>, onResult: (Map<String, Boolean>) -> Unit) -> Unit,
    private val onStatusFeedback: (String) -> Unit
) {
    private sealed interface ActiveRequest {
        val prompt: PendingPermissionPrompt
        fun deny()

        data class WebResource(
            override val prompt: PendingPermissionPrompt,
            val request: PermissionRequest,
            val approvedResources: MutableList<String>,
            val pendingTypes: List<WebsitePermissionType>
        ) : ActiveRequest {
            override fun deny() {
                try {
                    request.deny()
                } catch (_: Exception) {
                }
            }
        }

        data class Geolocation(
            override val prompt: PendingPermissionPrompt,
            val rawOrigin: String,
            val callback: GeolocationPermissions.Callback
        ) : ActiveRequest {
            override fun deny() {
                try {
                    callback.invoke(rawOrigin, false, false)
                } catch (_: Exception) {
                }
            }
        }

        data class NotificationPermission(
            override val prompt: PendingPermissionPrompt,
            val onResolved: (PermissionState) -> Unit
        ) : ActiveRequest {
            override fun deny() {
                onResolved(PermissionState.BLOCK)
            }
        }

        data class AutoDownload(
            override val prompt: PendingPermissionPrompt,
            val onResolved: (Boolean) -> Unit
        ) : ActiveRequest {
            override fun deny() {
                onResolved(false)
            }
        }

        data class GeckoContent(
            override val prompt: PendingPermissionPrompt,
            val permissionType: WebsitePermissionType,
            val result: GeckoResult<Int>,
            val completed: AtomicBoolean = AtomicBoolean(false)
        ) : ActiveRequest {
            fun completeOnce(value: Int) {
                if (completed.compareAndSet(false, true)) {
                    result.complete(value)
                }
            }

            override fun deny() {
                completeOnce(GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY)
            }
        }

        data class GeckoMedia(
            override val prompt: PendingPermissionPrompt,
            val videoSource: GeckoSession.PermissionDelegate.MediaSource?,
            val audioSource: GeckoSession.PermissionDelegate.MediaSource?,
            val callback: GeckoSession.PermissionDelegate.MediaCallback,
            val pendingTypes: List<WebsitePermissionType>,
            val preApprovedVideo: Boolean,
            val preApprovedAudio: Boolean,
            val completed: AtomicBoolean = AtomicBoolean(false)
        ) : ActiveRequest {
            fun grantOnce(
                video: GeckoSession.PermissionDelegate.MediaSource?,
                audio: GeckoSession.PermissionDelegate.MediaSource?
            ) {
                if (completed.compareAndSet(false, true)) {
                    try {
                        callback.grant(video, audio)
                    } catch (_: Exception) {
                    }
                }
            }

            override fun deny() {
                if (completed.compareAndSet(false, true)) {
                    try {
                        callback.reject()
                    } catch (_: Exception) {
                    }
                }
            }
        }
    }

    private val pendingQueue = ArrayDeque<ActiveRequest>()
    private var currentActive: ActiveRequest? = null

    private val _activePrompt = MutableStateFlow<PendingPermissionPrompt?>(null)
    val activePrompt: StateFlow<PendingPermissionPrompt?> = _activePrompt.asStateFlow()

    private val _androidStatus = MutableStateFlow(androidChecker.checkStatus())
    val androidStatus: StateFlow<AndroidPermissionStatus> = _androidStatus.asStateFlow()

    fun refreshAndroidPermissionStatus() {
        _androidStatus.value = androidChecker.checkStatus()
    }

    /**
     * Handles WebChromeClient.onPermissionRequest() for Camera, Microphone, and Protected Media.
     */
    fun handleWebPermissionRequest(
        tabId: String,
        request: PermissionRequest,
        isIncognito: Boolean
    ) {
        val rawOrigin = request.origin?.toString()
        val normalizedOrigin = OriginNormalizer.normalizeOrigin(rawOrigin)
        if (normalizedOrigin == null || !OriginNormalizer.isSecureOrigin(normalizedOrigin)) {
            safeDeny(request)
            onStatusFeedback("Blocked permission request from an insecure or unknown origin")
            return
        }

        val requestedResources = request.resources ?: emptyArray()
        if (requestedResources.isEmpty()) {
            safeDeny(request)
            return
        }

        // Strict allowlist mapping: ignore & never grant any unsupported resource string
        val supportedPairs = requestedResources.mapNotNull { res ->
            val type = WebsitePermissionType.fromWebViewResource(res)
            if (type != null) type to res else null
        }

        if (supportedPairs.isEmpty()) {
            safeDeny(request)
            return
        }

        scope.launch {
            val alreadyApprovedResources = mutableListOf<String>()
            val typesNeedingPrompt = mutableListOf<WebsitePermissionType>()

            for ((type, resource) in supportedPairs) {
                val siteState = repository.resolvePermissionState(normalizedOrigin, type, tabId, isIncognito)
                when (siteState) {
                    PermissionState.BLOCK -> {
                        // Explicitly blocked: never grant this resource
                    }
                    PermissionState.ALLOW -> {
                        if (androidChecker.checkStatus().isSatisfiedFor(type)) {
                            alreadyApprovedResources.add(resource)
                        } else {
                            // Level B allowed, but Level A OS permission missing -> confirm & request OS dialog
                            typesNeedingPrompt.add(type)
                        }
                    }
                    PermissionState.ASK -> {
                        typesNeedingPrompt.add(type)
                    }
                }
            }

            withContext(Dispatchers.Main) {
                if (typesNeedingPrompt.isEmpty()) {
                    if (alreadyApprovedResources.isNotEmpty()) {
                        safeGrant(request, alreadyApprovedResources)
                    } else {
                        safeDeny(request)
                    }
                    return@withContext
                }

                val missingOs = androidChecker.missingPermissionsFor(typesNeedingPrompt)
                val prompt = PendingPermissionPrompt(
                    tabId = tabId,
                    origin = normalizedOrigin,
                    hostname = OriginNormalizer.extractDisplayHost(normalizedOrigin),
                    permissionTypes = typesNeedingPrompt.distinct(),
                    isIncognito = isIncognito,
                    requiresAndroidPermission = missingOs.isNotEmpty()
                )
                enqueueRequest(
                    ActiveRequest.WebResource(
                        prompt = prompt,
                        request = request,
                        approvedResources = alreadyApprovedResources,
                        pendingTypes = typesNeedingPrompt.distinct()
                    )
                )
            }
        }
    }

    /**
     * Handles WebChromeClient.onPermissionRequestCanceled().
     */
    fun handleWebPermissionRequestCanceled(tabId: String, request: PermissionRequest) {
        if (currentActive is ActiveRequest.WebResource && (currentActive as ActiveRequest.WebResource).request == request) {
            currentActive = null
            _activePrompt.value = null
            advanceQueue()
            return
        }
        val iterator = pendingQueue.iterator()
        while (iterator.hasNext()) {
            val item = iterator.next()
            if (item is ActiveRequest.WebResource && item.request == request && item.prompt.tabId == tabId) {
                iterator.remove()
            }
        }
    }

    /**
     * Handles WebChromeClient.onGeolocationPermissionsShowPrompt().
     */
    fun handleGeolocationPrompt(
        tabId: String,
        rawOrigin: String?,
        callback: GeolocationPermissions.Callback?,
        isIncognito: Boolean
    ) {
        if (callback == null || rawOrigin.isNullOrBlank()) return
        val normalizedOrigin = OriginNormalizer.normalizeOrigin(rawOrigin)
        if (normalizedOrigin == null || !OriginNormalizer.isSecureOrigin(normalizedOrigin)) {
            callback.invoke(rawOrigin, false, false)
            onStatusFeedback("Blocked location request from an insecure origin")
            return
        }

        scope.launch {
            val siteState = repository.resolvePermissionState(
                normalizedOrigin,
                WebsitePermissionType.LOCATION,
                tabId,
                isIncognito
            )
            val osGranted = androidChecker.checkStatus().anyLocationGranted

            withContext(Dispatchers.Main) {
                when {
                    siteState == PermissionState.BLOCK -> {
                        callback.invoke(rawOrigin, false, false)
                    }
                    siteState == PermissionState.ALLOW && osGranted -> {
                        // retain=false so Aura's Room DB remains the single source of truth
                        callback.invoke(rawOrigin, true, false)
                    }
                    else -> {
                        val prompt = PendingPermissionPrompt(
                            tabId = tabId,
                            origin = normalizedOrigin,
                            hostname = OriginNormalizer.extractDisplayHost(normalizedOrigin),
                            permissionTypes = listOf(WebsitePermissionType.LOCATION),
                            isIncognito = isIncognito,
                            requiresAndroidPermission = !osGranted
                        )
                        enqueueRequest(
                            ActiveRequest.Geolocation(
                                prompt = prompt,
                                rawOrigin = rawOrigin,
                                callback = callback
                            )
                        )
                    }
                }
            }
        }
    }

    /**
     * Handles WebChromeClient.onGeolocationPermissionsHidePrompt().
     */
    fun handleGeolocationHidePrompt(tabId: String) {
        if (currentActive is ActiveRequest.Geolocation && currentActive?.prompt?.tabId == tabId) {
            currentActive = null
            _activePrompt.value = null
            advanceQueue()
        }
        val iterator = pendingQueue.iterator()
        while (iterator.hasNext()) {
            val item = iterator.next()
            if (item is ActiveRequest.Geolocation && item.prompt.tabId == tabId) {
                iterator.remove()
            }
        }
    }

    /**
     * Handles browser-controlled website Notification.requestPermission() prompts.
     */
    fun handleWebsiteNotificationPermissionRequest(
        tabId: String,
        rawOrigin: String?,
        isIncognito: Boolean,
        globalNotificationsEnabled: Boolean,
        onResolved: (PermissionState) -> Unit
    ) {
        val normalizedOrigin = OriginNormalizer.normalizeOrigin(rawOrigin)
        if (!globalNotificationsEnabled || normalizedOrigin == null || !OriginNormalizer.isSecureOrigin(normalizedOrigin)) {
            onResolved(PermissionState.BLOCK)
            return
        }

        scope.launch {
            val siteState = repository.resolvePermissionState(
                normalizedOrigin,
                WebsitePermissionType.NOTIFICATIONS,
                tabId,
                isIncognito
            )
            val osStatus = androidChecker.checkStatus()

            withContext(Dispatchers.Main) {
                when {
                    siteState == PermissionState.BLOCK -> onResolved(PermissionState.BLOCK)
                    siteState == PermissionState.ALLOW && osStatus.notificationsGranted -> onResolved(PermissionState.ALLOW)
                    else -> {
                        val prompt = PendingPermissionPrompt(
                            tabId = tabId,
                            origin = normalizedOrigin,
                            hostname = OriginNormalizer.extractDisplayHost(normalizedOrigin),
                            permissionTypes = listOf(WebsitePermissionType.NOTIFICATIONS),
                            isIncognito = isIncognito,
                            requiresAndroidPermission = osStatus.notificationsRuntimeRequired && !osStatus.notificationsGranted
                        )
                        enqueueRequest(
                            ActiveRequest.NotificationPermission(
                                prompt = prompt,
                                onResolved = onResolved
                            )
                        )
                    }
                }
            }
        }
    }

    /**
     * Gates automatic downloads per origin when AUTO_DOWNLOADS is set to ASK or BLOCK.
     */
    fun handleAutoDownloadRequest(
        tabId: String,
        rawOrigin: String?,
        fileName: String,
        isIncognito: Boolean,
        onResolved: (Boolean) -> Unit
    ) {
        val normalizedOrigin = OriginNormalizer.normalizeOrigin(rawOrigin)
        if (normalizedOrigin == null) {
            onResolved(false)
            return
        }

        scope.launch {
            val state = repository.resolvePermissionState(
                normalizedOrigin,
                WebsitePermissionType.AUTO_DOWNLOADS,
                tabId,
                isIncognito
            )
            withContext(Dispatchers.Main) {
                when (state) {
                    PermissionState.ALLOW -> onResolved(true)
                    PermissionState.BLOCK -> {
                        onStatusFeedback("Blocked automatic download from ${OriginNormalizer.extractDisplayHost(normalizedOrigin)}")
                        onResolved(false)
                    }
                    PermissionState.ASK -> {
                        val prompt = PendingPermissionPrompt(
                            tabId = tabId,
                            origin = normalizedOrigin,
                            hostname = OriginNormalizer.extractDisplayHost(normalizedOrigin),
                            permissionTypes = listOf(WebsitePermissionType.AUTO_DOWNLOADS),
                            isIncognito = isIncognito,
                            requiresAndroidPermission = false,
                            customMessage = "Download \"$fileName\" from ${OriginNormalizer.extractDisplayHost(normalizedOrigin)}?"
                        )
                        enqueueRequest(
                            ActiveRequest.AutoDownload(
                                prompt = prompt,
                                onResolved = onResolved
                            )
                        )
                    }
                }
            }
        }
    }

    /**
     * Bridges GeckoView's [GeckoSession.PermissionDelegate.onAndroidPermissionsRequest] to
     * Android's Activity Result runtime permission launcher.
     */
    fun handleGeckoAndroidPermissionsRequest(
        permissions: Array<out String>,
        callback: GeckoSession.PermissionDelegate.Callback
    ) {
        val permList = permissions.toList()
        if (permList.isEmpty()) {
            callback.grant()
            return
        }
        onRequestAndroidPermissions(permList) { results ->
            refreshAndroidPermissionStatus()
            val allGranted = permList.all { perm ->
                results[perm] == true || androidChecker.isGranted(perm)
            }
            if (allGranted) {
                callback.grant()
            } else {
                callback.reject()
            }
        }
    }

    /**
     * Bridges GeckoView's [GeckoSession.PermissionDelegate.onContentPermissionRequest] (Geolocation,
     * Notifications, EME Protected Media, Storage Access, Autoplay) into Aura's Two-Level Permission flow.
     */
    fun handleGeckoContentPermissionRequest(
        tabId: String,
        perm: GeckoSession.PermissionDelegate.ContentPermission,
        isIncognito: Boolean,
        globalNotificationsEnabled: Boolean,
        autoplayAllowed: Boolean = true
    ): GeckoResult<Int> {
        val result = GeckoResult<Int>()
        val allowVal = GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW
        val denyVal = GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY

        // Non-sensitive browser capabilities needed for smooth web login & media playback
        when (perm.permission) {
            GeckoSession.PermissionDelegate.PERMISSION_STORAGE_ACCESS,
            GeckoSession.PermissionDelegate.PERMISSION_PERSISTENT_STORAGE -> {
                result.complete(allowVal)
                return result
            }
            GeckoSession.PermissionDelegate.PERMISSION_AUTOPLAY_INAUDIBLE,
            GeckoSession.PermissionDelegate.PERMISSION_AUTOPLAY_AUDIBLE -> {
                result.complete(if (autoplayAllowed) allowVal else denyVal)
                return result
            }
        }

        val mappedType = when (perm.permission) {
            GeckoSession.PermissionDelegate.PERMISSION_GEOLOCATION -> WebsitePermissionType.LOCATION
            GeckoSession.PermissionDelegate.PERMISSION_DESKTOP_NOTIFICATION -> WebsitePermissionType.NOTIFICATIONS
            GeckoSession.PermissionDelegate.PERMISSION_MEDIA_KEY_SYSTEM_ACCESS -> WebsitePermissionType.PROTECTED_MEDIA
            else -> {
                result.complete(denyVal)
                return result
            }
        }

        if (mappedType == WebsitePermissionType.NOTIFICATIONS && !globalNotificationsEnabled) {
            result.complete(denyVal)
            return result
        }

        val normalizedOrigin = OriginNormalizer.normalizeOrigin(perm.uri)
        if (normalizedOrigin == null || !OriginNormalizer.isSecureOrigin(normalizedOrigin)) {
            result.complete(denyVal)
            onStatusFeedback("Blocked ${mappedType.displayName} request from an insecure origin")
            return result
        }

        scope.launch {
            val siteState = repository.resolvePermissionState(normalizedOrigin, mappedType, tabId, isIncognito)
            val osSatisfied = androidChecker.checkStatus().isSatisfiedFor(mappedType)

            withContext(Dispatchers.Main) {
                when {
                    siteState == PermissionState.BLOCK -> result.complete(denyVal)
                    siteState == PermissionState.ALLOW && osSatisfied -> result.complete(allowVal)
                    else -> {
                        val prompt = PendingPermissionPrompt(
                            tabId = tabId,
                            origin = normalizedOrigin,
                            hostname = OriginNormalizer.extractDisplayHost(normalizedOrigin),
                            permissionTypes = listOf(mappedType),
                            isIncognito = isIncognito,
                            requiresAndroidPermission = !osSatisfied
                        )
                        enqueueRequest(
                            ActiveRequest.GeckoContent(
                                prompt = prompt,
                                permissionType = mappedType,
                                result = result
                            )
                        )
                    }
                }
            }
        }
        return result
    }

    /**
     * Bridges GeckoView's [GeckoSession.PermissionDelegate.onMediaPermissionRequest] (Camera / Microphone)
     * into Aura's Two-Level Permission flow.
     */
    fun handleGeckoMediaPermissionRequest(
        tabId: String,
        uri: String,
        video: Array<out GeckoSession.PermissionDelegate.MediaSource>?,
        audio: Array<out GeckoSession.PermissionDelegate.MediaSource>?,
        callback: GeckoSession.PermissionDelegate.MediaCallback,
        isIncognito: Boolean
    ) {
        val normalizedOrigin = OriginNormalizer.normalizeOrigin(uri)
        if (normalizedOrigin == null || !OriginNormalizer.isSecureOrigin(normalizedOrigin)) {
            callback.reject()
            onStatusFeedback("Blocked camera/microphone request from an insecure origin")
            return
        }

        val selectedVideo = video?.firstOrNull()
        val selectedAudio = audio?.firstOrNull()
        if (selectedVideo == null && selectedAudio == null) {
            callback.reject()
            return
        }

        scope.launch {
            val osStatus = androidChecker.checkStatus()
            val typesNeedingPrompt = mutableListOf<WebsitePermissionType>()
            var preApprovedVideo = false
            var preApprovedAudio = false

            if (selectedVideo != null) {
                when (repository.resolvePermissionState(normalizedOrigin, WebsitePermissionType.CAMERA, tabId, isIncognito)) {
                    PermissionState.BLOCK -> Unit
                    PermissionState.ALLOW -> {
                        if (osStatus.isSatisfiedFor(WebsitePermissionType.CAMERA)) {
                            preApprovedVideo = true
                        } else {
                            typesNeedingPrompt.add(WebsitePermissionType.CAMERA)
                        }
                    }
                    PermissionState.ASK -> typesNeedingPrompt.add(WebsitePermissionType.CAMERA)
                }
            }

            if (selectedAudio != null) {
                when (repository.resolvePermissionState(normalizedOrigin, WebsitePermissionType.MICROPHONE, tabId, isIncognito)) {
                    PermissionState.BLOCK -> Unit
                    PermissionState.ALLOW -> {
                        if (osStatus.isSatisfiedFor(WebsitePermissionType.MICROPHONE)) {
                            preApprovedAudio = true
                        } else {
                            typesNeedingPrompt.add(WebsitePermissionType.MICROPHONE)
                        }
                    }
                    PermissionState.ASK -> typesNeedingPrompt.add(WebsitePermissionType.MICROPHONE)
                }
            }

            withContext(Dispatchers.Main) {
                if (typesNeedingPrompt.isEmpty()) {
                    val v = if (preApprovedVideo) selectedVideo else null
                    val a = if (preApprovedAudio) selectedAudio else null
                    if (v != null || a != null) {
                        callback.grant(v, a)
                    } else {
                        callback.reject()
                    }
                    return@withContext
                }

                val missingOs = androidChecker.missingPermissionsFor(typesNeedingPrompt)
                val prompt = PendingPermissionPrompt(
                    tabId = tabId,
                    origin = normalizedOrigin,
                    hostname = OriginNormalizer.extractDisplayHost(normalizedOrigin),
                    permissionTypes = typesNeedingPrompt.distinct(),
                    isIncognito = isIncognito,
                    requiresAndroidPermission = missingOs.isNotEmpty()
                )
                enqueueRequest(
                    ActiveRequest.GeckoMedia(
                        prompt = prompt,
                        videoSource = selectedVideo,
                        audioSource = selectedAudio,
                        callback = callback,
                        pendingTypes = typesNeedingPrompt.distinct(),
                        preApprovedVideo = preApprovedVideo,
                        preApprovedAudio = preApprovedAudio
                    )
                )
            }
        }
    }

    /**
     * Processes the user's choice from the custom Aura Browser permission dialog.
     * If approved and Android runtime permissions are needed, launches the real Android system dialog.
     */
    fun onUserDecision(promptId: String, decision: PermissionDecision) {
        val active = currentActive ?: return
        if (active.prompt.id != promptId) return

        currentActive = null
        _activePrompt.value = null

        val prompt = active.prompt
        if (decision == PermissionDecision.BLOCK) {
            scope.launch {
                prompt.permissionTypes.forEach { type ->
                    repository.saveUserDecision(prompt.origin, type, PermissionDecision.BLOCK, prompt.tabId, prompt.isIncognito)
                }
                withContext(Dispatchers.Main) {
                    active.deny()
                    advanceQueue()
                }
            }
            return
        }

        val missingAndroidPermissions = androidChecker.missingPermissionsFor(prompt.permissionTypes)
        if (missingAndroidPermissions.isNotEmpty()) {
            // Two-level gate: request REAL Android runtime permissions after website approval
            onRequestAndroidPermissions(missingAndroidPermissions) { _ ->
                refreshAndroidPermissionStatus()
                finalizeApprovedRequest(active, decision)
            }
        } else {
            finalizeApprovedRequest(active, decision)
        }
    }

    private fun finalizeApprovedRequest(active: ActiveRequest, decision: PermissionDecision) {
        val prompt = active.prompt
        val currentOsStatus = androidChecker.checkStatus()

        scope.launch {
            when (active) {
                is ActiveRequest.WebResource -> {
                    val finalGrant = active.approvedResources.toMutableList()
                    var anyOsDenied = false
                    for (type in active.pendingTypes) {
                        if (currentOsStatus.isSatisfiedFor(type)) {
                            repository.saveUserDecision(prompt.origin, type, decision, prompt.tabId, prompt.isIncognito)
                            WebsitePermissionType.toWebViewResource(type)?.let { finalGrant.add(it) }
                        } else {
                            anyOsDenied = true
                        }
                    }
                    withContext(Dispatchers.Main) {
                        if (finalGrant.isNotEmpty()) {
                            safeGrant(active.request, finalGrant.distinct())
                        } else {
                            safeDeny(active.request)
                        }
                        if (anyOsDenied) {
                            onStatusFeedback("Android system permission denied — website access was not granted")
                        }
                        advanceQueue()
                    }
                }

                is ActiveRequest.Geolocation -> {
                    val granted = currentOsStatus.anyLocationGranted
                    if (granted) {
                        repository.saveUserDecision(
                            prompt.origin,
                            WebsitePermissionType.LOCATION,
                            decision,
                            prompt.tabId,
                            prompt.isIncognito
                        )
                    }
                    withContext(Dispatchers.Main) {
                        active.callback.invoke(active.rawOrigin, granted, false)
                        if (!granted) {
                            onStatusFeedback("Android location permission denied — website cannot access location")
                        }
                        advanceQueue()
                    }
                }

                is ActiveRequest.NotificationPermission -> {
                    val osGranted = currentOsStatus.notificationsGranted
                    if (osGranted) {
                        repository.saveUserDecision(
                            prompt.origin,
                            WebsitePermissionType.NOTIFICATIONS,
                            decision,
                            prompt.tabId,
                            prompt.isIncognito
                        )
                    }
                    withContext(Dispatchers.Main) {
                        active.onResolved(if (osGranted) PermissionState.ALLOW else PermissionState.BLOCK)
                        if (!osGranted) {
                            onStatusFeedback("Android notification permission denied — enable it in Settings to receive alerts")
                        }
                        advanceQueue()
                    }
                }

                is ActiveRequest.AutoDownload -> {
                    repository.saveUserDecision(
                        prompt.origin,
                        WebsitePermissionType.AUTO_DOWNLOADS,
                        decision,
                        prompt.tabId,
                        prompt.isIncognito
                    )
                    withContext(Dispatchers.Main) {
                        active.onResolved(true)
                        advanceQueue()
                    }
                }

                is ActiveRequest.GeckoContent -> {
                    val osGranted = currentOsStatus.isSatisfiedFor(active.permissionType)
                    if (osGranted) {
                        repository.saveUserDecision(
                            prompt.origin,
                            active.permissionType,
                            decision,
                            prompt.tabId,
                            prompt.isIncognito
                        )
                    }
                    withContext(Dispatchers.Main) {
                        val value = if (osGranted) {
                            GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW
                        } else {
                            GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY
                        }
                        active.completeOnce(value)
                        if (!osGranted) {
                            onStatusFeedback("Android ${active.permissionType.displayName} permission denied — website access was not granted")
                        }
                        advanceQueue()
                    }
                }

                is ActiveRequest.GeckoMedia -> {
                    var grantVideo = active.preApprovedVideo
                    var grantAudio = active.preApprovedAudio
                    var anyOsDenied = false
                    for (type in active.pendingTypes) {
                        if (currentOsStatus.isSatisfiedFor(type)) {
                            repository.saveUserDecision(prompt.origin, type, decision, prompt.tabId, prompt.isIncognito)
                            if (type == WebsitePermissionType.CAMERA) grantVideo = true
                            if (type == WebsitePermissionType.MICROPHONE) grantAudio = true
                        } else {
                            anyOsDenied = true
                        }
                    }
                    withContext(Dispatchers.Main) {
                        val v = if (grantVideo) active.videoSource else null
                        val a = if (grantAudio) active.audioSource else null
                        if (v != null || a != null) {
                            active.grantOnce(v, a)
                        } else {
                            active.deny()
                        }
                        if (anyOsDenied) {
                            onStatusFeedback("Android camera/microphone permission denied — website access was not granted")
                        }
                        advanceQueue()
                    }
                }
            }
        }
    }

    /**
     * Safely revokes pending requests when a tab navigates to a new origin, switches away, or closes.
     */
    fun onTabNavigated(tabId: String, oldOrigin: String?, newOrigin: String?) {
        val normalizedOld = OriginNormalizer.normalizeOrigin(oldOrigin)
        val normalizedNew = OriginNormalizer.normalizeOrigin(newOrigin)
        if (normalizedOld != null && normalizedOld != normalizedNew) {
            revokePendingForTab(tabId)
            scope.launch {
                repository.expireSessionForTab(tabId, normalizedOld)
            }
        }
    }

    fun onTabSwitched(previousTabId: String?) {
        if (previousTabId != null) {
            revokePendingForTab(previousTabId)
        }
    }

    fun onTabClosed(tabId: String) {
        revokePendingForTab(tabId)
        scope.launch {
            repository.expireSessionForTab(tabId, oldOrigin = null)
        }
    }

    fun revokePendingForTab(tabId: String) {
        val active = currentActive
        if (active != null && active.prompt.tabId == tabId) {
            active.deny()
            currentActive = null
            _activePrompt.value = null
            advanceQueue()
        }
        val iterator = pendingQueue.iterator()
        while (iterator.hasNext()) {
            val item = iterator.next()
            if (item.prompt.tabId == tabId) {
                item.deny()
                iterator.remove()
            }
        }
    }

    fun revokePendingForOrigin(rawOrigin: String?) {
        val normalized = OriginNormalizer.normalizeOrigin(rawOrigin) ?: return
        val active = currentActive
        if (active != null && active.prompt.origin == normalized) {
            active.deny()
            currentActive = null
            _activePrompt.value = null
            advanceQueue()
        }
        val iterator = pendingQueue.iterator()
        while (iterator.hasNext()) {
            val item = iterator.next()
            if (item.prompt.origin == normalized) {
                item.deny()
                iterator.remove()
            }
        }
    }

    fun revokePendingForOriginAndType(rawOrigin: String?, type: WebsitePermissionType) {
        val normalized = OriginNormalizer.normalizeOrigin(rawOrigin) ?: return
        val active = currentActive
        if (active != null && active.prompt.origin == normalized && type in active.prompt.permissionTypes) {
            active.deny()
            currentActive = null
            _activePrompt.value = null
            advanceQueue()
        }
        val iterator = pendingQueue.iterator()
        while (iterator.hasNext()) {
            val item = iterator.next()
            if (item.prompt.origin == normalized && type in item.prompt.permissionTypes) {
                item.deny()
                iterator.remove()
            }
        }
    }

    fun revokeAllPending() {
        currentActive?.deny()
        currentActive = null
        _activePrompt.value = null
        while (pendingQueue.isNotEmpty()) {
            pendingQueue.removeFirst().deny()
        }
    }

    private fun enqueueRequest(request: ActiveRequest) {
        if (currentActive == null) {
            currentActive = request
            _activePrompt.value = request.prompt
        } else {
            pendingQueue.addLast(request)
        }
    }

    private fun advanceQueue() {
        if (currentActive == null && pendingQueue.isNotEmpty()) {
            val next = pendingQueue.removeFirst()
            currentActive = next
            _activePrompt.value = next.prompt
        }
    }

    private fun safeGrant(request: PermissionRequest, resources: List<String>) {
        try {
            request.grant(resources.toTypedArray())
        } catch (_: Exception) {
        }
    }

    private fun safeDeny(request: PermissionRequest) {
        try {
            request.deny()
        } catch (_: Exception) {
        }
    }
}
