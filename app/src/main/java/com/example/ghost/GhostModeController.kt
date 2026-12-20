package com.example.ghost

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.example.adblock.BlockCategory
import com.example.adblock.VeyraPrivateDnsController
import com.example.browser.GeckoRuntimeProvider
import com.example.downloads.DownloadFormatter
import com.example.downloads.IncomingDownloadRequest
import com.example.permissions.OriginNormalizer
import com.example.privacy.PrivacyManager
import com.example.privatestorage.PrivateStorageFolder
import com.example.privatestorage.PrivateStorageRepository
import com.example.privatestorage.PrivateVaultNode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayInputStream
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Central coordinator for **VEYRA GHOST MODE** lifecycle, session isolation, Ghost Lock,
 * Ghost Shield real tracker telemetry, configurable self-destruct timer, temporary Ghost
 * Download Vault, and emergency Ghost Panic.
 *
 * CRITICAL SEPARATION INVARIANT:
 * - Temporary Ghost session data (cookies, contexts, downloads, ephemeral keys) is strictly
 *   isolated and destroyed automatically on expiration, last tab close, process death, or Ghost Panic.
 * - Permanent **VEYRA PRIVATE STORAGE** is NEVER deleted, overwritten, or modified by Ghost Panic
 *   or Ghost session expiration.
 */
class GhostModeController(
    context: Context,
    private val scope: CoroutineScope,
    val authManager: VeyraSecurityAuthManager,
    val downloadVault: GhostDownloadVault,
    private val privateStorageRepo: PrivateStorageRepository,
    private val privateDnsController: VeyraPrivateDnsController,
    private val onCloseAllGhostTabs: () -> Unit,
    private val onClearIncognitoPermissions: () -> Unit,
    private val onNavigateToNormalHome: () -> Unit,
    private val onStatusFeedback: (String) -> Unit
) {
    private val appContext = context.applicationContext

    private val _session = MutableStateFlow(GhostSessionSnapshot())
    val session: StateFlow<GhostSessionSnapshot> = _session.asStateFlow()

    private val _shield = MutableStateFlow(
        GhostShieldState(
            enabled = authManager.config.value.ghostShieldEnabled,
            filterListRuleCount = privateDnsController.blocklistEngine.getMetadata().totalRules,
            filterListSourceLabel = privateDnsController.blocklistEngine.getMetadata().sourceLabel,
            filterListUpdatedAt = privateDnsController.blocklistEngine.getMetadata().lastUpdatedAt
        )
    )
    val shield: StateFlow<GhostShieldState> = _shield.asStateFlow()

    private val perSitePausedHosts = HashSet<String>()
    private var countdownJob: Job? = null
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    init {
        // Observe Ghost Download Vault entries into live session snapshot
        scope.launch {
            downloadVault.entries.collect { entries ->
                _session.update { it.copy(tempDownloads = entries) }
            }
        }
        // Keep Ghost Shield filter list metadata synced with real DomainBlocklistEngine
        scope.launch {
            privateDnsController.uiState.collect { adState ->
                _shield.update { current ->
                    current.copy(
                        filterListRuleCount = adState.blocklist.totalRules,
                        filterListSourceLabel = adState.blocklist.sourceLabel,
                        filterListUpdatedAt = adState.blocklist.lastUpdatedAt,
                        isUpdatingLists = adState.blocklist.isUpdating
                    )
                }
            }
        }
        sweepOrphanedTempDataOnStartup()
    }

    /**
     * Sweeps any leftover temporary Ghost session files or ephemeral Keystore keys left behind
     * after an unexpected process death or OS kill. NEVER touches VEYRA PRIVATE STORAGE.
     */
    fun sweepOrphanedTempDataOnStartup() {
        val persisted = GhostSessionStateStore.readActiveDeadline(appContext)
        if (persisted != null) {
            GhostSessionCleanupWorker.performBackgroundGhostCleanup(
                context = appContext,
                contextIds = persisted.contextIds
            )
            GhostSessionCleanupWorker.cancelScheduledCleanup(appContext)
        } else {
            // Still sweep any orphan temp files in ghost temp dir without touching permanent storage
            val ghostDir = downloadVault.getGhostRootDir()
            if (ghostDir.exists() && !_session.value.isActive) {
                downloadVault.wipeAllTemporaryGhostData()
            }
        }
    }

    /**
     * Starts a Ghost Mode session if none is active, returning the active [GhostIdentityProfile].
     */
    fun ensureGhostSessionStarted(): GhostIdentityProfile {
        val current = _session.value
        if (current.isActive && current.sessionId != null && current.identities.isNotEmpty()) {
            return current.identities.firstOrNull { it.id == current.activeIdentityId }
                ?: current.identities.first()
        }
        val now = System.currentTimeMillis()
        val sessionId = UUID.randomUUID().toString()
        val defaultIdentity = GhostIdentityProfile(
            displayName = "Ghost Identity 1",
            createdAt = now
        )
        val duration = authManager.config.value.selfDestructDuration
        val expiresAt = if (duration == GhostSelfDestructDuration.MANUAL) 0L else now + duration.durationMillis
        val remainingSec = if (expiresAt > 0L) ((expiresAt - now) / 1000L).coerceAtLeast(0L) else 0L

        _session.value = GhostSessionSnapshot(
            isActive = true,
            sessionId = sessionId,
            startedAt = now,
            expiresAt = expiresAt,
            remainingSeconds = remainingSec,
            isLocked = false,
            lockReason = null,
            activeIdentityId = defaultIdentity.id,
            identities = listOf(defaultIdentity),
            tempDownloads = emptyList(),
            isDestroying = false
        )
        _shield.update {
            it.copy(
                enabled = authManager.config.value.ghostShieldEnabled,
                sessionTrackersBlocked = 0,
                lastBlockedTrackerDomain = null
            )
        }
        persistAndScheduleSelfDestruct(sessionId, expiresAt, listOf(defaultIdentity.contextId))
        startCountdownTicker()
        return defaultIdentity
    }

    /**
     * Creates a brand-new isolated Ghost Identity with a unique GeckoView `contextId` so the user
     * can sign into multiple independent accounts on the same website simultaneously.
     */
    fun createIsolatedGhostIdentity(customName: String? = null): GhostIdentityProfile {
        ensureGhostSessionStarted()
        val current = _session.value
        val nextNum = current.identities.size + 1
        val identity = GhostIdentityProfile(
            displayName = customName?.trim()?.takeIf { it.isNotBlank() } ?: "Ghost Identity $nextNum"
        )
        val updatedIdentities = current.identities + identity
        _session.update {
            it.copy(
                activeIdentityId = identity.id,
                identities = updatedIdentities
            )
        }
        current.sessionId?.let { sid ->
            persistAndScheduleSelfDestruct(
                sessionId = sid,
                expiresAt = current.expiresAt,
                contextIds = updatedIdentities.map { it.contextId }
            )
        }
        onStatusFeedback("Created isolated ${identity.displayName}")
        return identity
    }

    fun selectGhostIdentity(identityId: String): GhostIdentityProfile? {
        val identity = _session.value.identities.firstOrNull { it.id == identityId } ?: return null
        _session.update { it.copy(activeIdentityId = identity.id) }
        return identity
    }

    fun getActiveGhostIdentity(): GhostIdentityProfile {
        return ensureGhostSessionStarted()
    }

    fun setSelfDestructDuration(duration: GhostSelfDestructDuration) {
        authManager.updateConfig { it.copy(selfDestructDuration = duration) }
        val current = _session.value
        if (current.isActive && current.sessionId != null) {
            val now = System.currentTimeMillis()
            val newExpiresAt = if (duration == GhostSelfDestructDuration.MANUAL) 0L else now + duration.durationMillis
            val remaining = if (newExpiresAt > 0L) ((newExpiresAt - now) / 1000L).coerceAtLeast(0L) else 0L
            _session.update {
                it.copy(expiresAt = newExpiresAt, remainingSeconds = remaining)
            }
            persistAndScheduleSelfDestruct(
                sessionId = current.sessionId,
                expiresAt = newExpiresAt,
                contextIds = current.identities.map { it.contextId }
            )
            startCountdownTicker()
        }
        onStatusFeedback("Self-destruct timer: ${duration.label}")
    }

    fun setBiometricLockEnabled(enabled: Boolean) {
        authManager.updateConfig { it.copy(biometricLockEnabled = enabled) }
    }

    fun setAutoLockOnBackground(enabled: Boolean) {
        authManager.updateConfig { it.copy(autoLockOnBackground = enabled) }
    }

    fun setFlagSecureEnabled(enabled: Boolean) {
        authManager.updateConfig { it.copy(flagSecureEnabled = enabled) }
    }

    fun setHideFromRecentsEnabled(enabled: Boolean) {
        authManager.updateConfig { it.copy(hideFromRecents = enabled) }
    }

    fun setGhostShieldEnabled(enabled: Boolean) {
        authManager.updateConfig { it.copy(ghostShieldEnabled = enabled) }
        _shield.update { it.copy(enabled = enabled) }
    }

    fun updateActiveSiteHost(rawUrl: String) {
        val host = OriginNormalizer.extractDisplayHost(rawUrl)
        val paused = host.isNotBlank() && host.lowercase() in perSitePausedHosts
        _shield.update { it.copy(activeSiteHost = host, isSiteShieldPaused = paused) }
    }

    fun toggleGhostShieldForActiveSite() {
        val host = _shield.value.activeSiteHost.lowercase()
        if (host.isBlank()) return
        if (host in perSitePausedHosts) {
            perSitePausedHosts.remove(host)
            privateDnsController.removeWhitelistDomain(host)
            _shield.update { it.copy(isSiteShieldPaused = false) }
            onStatusFeedback("Ghost Shield restored for $host")
        } else {
            perSitePausedHosts.add(host)
            privateDnsController.addWhitelistDomain(host)
            _shield.update { it.copy(isSiteShieldPaused = true) }
            onStatusFeedback("Ghost Shield paused for $host")
        }
    }

    fun isGhostShieldActiveForSite(pageUrl: String?): Boolean {
        if (!_shield.value.enabled) return false
        val host = OriginNormalizer.extractDisplayHost(pageUrl.orEmpty()).lowercase()
        return host.isBlank() || host !in perSitePausedHosts
    }

    fun recordRealGhostBlockedRequest(domain: String, category: BlockCategory) {
        val currentShield = _shield.value
        if (!_session.value.isActive || !currentShield.enabled || currentShield.isSiteShieldPaused) return
        if (category == BlockCategory.TRACKERS ||
            category == BlockCategory.ANALYTICS ||
            category == BlockCategory.ADS ||
            category == BlockCategory.MALICIOUS ||
            category == BlockCategory.PHISHING
        ) {
            _shield.update { current ->
                current.copy(
                    sessionTrackersBlocked = current.sessionTrackersBlocked + 1,
                    lastBlockedTrackerDomain = domain
                )
            }
        }
    }

    fun refreshGhostShieldFilterLists() {
        privateDnsController.refreshBlocklists()
    }

    /**
     * Called when the Activity enters background (`ON_STOP`).
     * Locks Ghost Mode and Private Storage without unloading active webpages so authenticated
     * restoration resumes right where the user left off.
     */
    fun onAppEnteredBackground(hasOpenGhostTabs: Boolean) {
        if (authManager.isBiometricPromptActive()) return
        val cfg = authManager.config.value
        if (cfg.autoLockOnBackground && authManager.hasAnyAuthenticationMethod()) {
            if (hasOpenGhostTabs && _session.value.isActive) {
                _session.update {
                    it.copy(
                        isLocked = true,
                        lockReason = GhostLockReason.BACKGROUND_AUTO_LOCK
                    )
                }
            }
            authManager.lockPrivateStorage()
        }
        if (cfg.autoLockOnBackground && authManager.isSavedPasswordsLockRequired()) {
            authManager.lockSavedPasswords()
        }
    }

    fun lockGhostSessionManually() {
        if (!_session.value.isActive) return
        _session.update {
            it.copy(
                isLocked = true,
                lockReason = GhostLockReason.MANUAL_LOCK
            )
        }
    }

    fun markGhostSessionUnlocked() {
        _session.update { it.copy(isLocked = false, lockReason = null) }
    }

    /**
     * Captures a Ghost Mode download directly into the encrypted temporary [GhostDownloadVault]
     * (NEVER into normal Room downloads or Android public Downloads).
     */
    fun enqueueGhostDownload(request: IncomingDownloadRequest) {
        val activeSession = ensureGhostSessionStarted()
        val sessionId = _session.value.sessionId ?: activeSession.id
        val fileName = DownloadFormatter.resolveSafeFileName(
            url = request.url,
            contentDisposition = request.contentDisposition,
            mimeType = request.mimeType,
            suggestedFileName = request.suggestedFileName
        )
        val mimeType = DownloadFormatter.resolveMimeType(fileName, request.mimeType)
        val sourceHost = DownloadFormatter.extractHost(request.url)

        onStatusFeedback("Encrypting Ghost download: $fileName")
        scope.launch(Dispatchers.IO) {
            val result = runCatching {
                val stream = request.geckoBodyStream ?: fetchUrlStream(request)
                downloadVault.storeEncryptedDownload(
                    sessionId = sessionId,
                    fileName = fileName,
                    mimeType = mimeType,
                    sourceHost = sourceHost,
                    inputStream = stream
                ).getOrThrow()
            }
            withContext(Dispatchers.Main) {
                result.onSuccess { entry ->
                    onStatusFeedback("Saved to Ghost Download Vault: ${entry.fileName}")
                }.onFailure { err ->
                    onStatusFeedback("Ghost download failed: ${err.message ?: "Network error"}")
                }
            }
        }
    }

    /**
     * Promotes a temporary Ghost Download into permanent **VEYRA PRIVATE STORAGE**.
     * Verifies AES-256-GCM encryption + SHA-256 integrity inside permanent storage BEFORE deleting
     * the temporary Ghost copy.
     */
    suspend fun promoteGhostDownloadToPrivateStorage(
        entry: GhostDownloadEntry,
        targetFolderId: String = PrivateStorageFolder.suggestForMimeType(entry.mimeType).folderId
    ): Result<PrivateVaultNode> {
        val result = privateStorageRepo.promoteGhostDownloadToPermanent(
            ghostVault = downloadVault,
            entry = entry,
            targetFolderId = targetFolderId,
            deleteTemporaryAfterVerifiedSave = true
        )
        result.onSuccess { saved ->
            onStatusFeedback("Saved permanently to VEYRA Private Storage: ${saved.displayName}")
        }.onFailure { err ->
            onStatusFeedback("Could not save to Private Storage: ${err.message ?: "Encryption error"}")
        }
        return result
    }

    /**
     * Creates a controlled ephemeral share/open Intent for an authenticated Ghost download.
     * Ephemeral preview file lives in `cacheDir/veyra_private_share_tmp` and is wiped on Ghost exit.
     */
    suspend fun prepareAuthenticatedGhostDownloadOpenIntent(entry: GhostDownloadEntry): Result<Intent> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(!_session.value.isLocked) {
                    "Unlock VEYRA Ghost Mode before opening encrypted temporary downloads."
                }
                val decrypted = downloadVault.decryptBytes(entry).getOrThrow()
                val tmpDir = File(appContext.cacheDir, "veyra_private_share_tmp").apply { mkdirs() }
                val tmpFile = File(tmpDir, "${entry.id.take(8)}_${entry.fileName}")
                try {
                    tmpFile.writeBytes(decrypted)
                } finally {
                    decrypted.fill(0)
                }
                val uri = FileProvider.getUriForFile(
                    appContext,
                    "${appContext.packageName}.fileprovider",
                    tmpFile
                )
                Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, entry.mimeType)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
        }

    /**
     * Exports a decrypted copy of an authenticated temporary Ghost download to a user-selected
     * SAF [destinationUri] without leaving any plaintext files in app cache.
     */
    suspend fun exportGhostDownloadToUri(entry: GhostDownloadEntry, destinationUri: android.net.Uri): Result<Long> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(!_session.value.isLocked) {
                    "Unlock VEYRA Ghost Mode before exporting temporary downloads."
                }
                val out = appContext.contentResolver.openOutputStream(destinationUri)
                    ?: error("Cannot open selected export destination.")
                out.use { stream ->
                    downloadVault.decryptToStream(entry, stream).getOrThrow()
                }
            }
        }

    suspend fun deleteGhostDownload(entryId: String) {
        downloadVault.deleteEntry(entryId)
    }

    /**
     * Called when the final Ghost tab is closed naturally by the user.
     */
    fun onAllGhostTabsClosed() {
        destroyGhostSessionInternal(
            reasonMessage = "Ghost session destroyed • Private Storage untouched",
            closeTabsCallback = false,
            navigateHome = false
        )
    }

    /**
     * Emergency **GHOST PANIC** exit:
     * Immediately destroys all Ghost tabs, Gecko contexts, temporary cookies, storage, temporary
     * downloads, ephemeral encryption keys, and returns to Normal VEYRA Home.
     *
     * GUARANTEED NEVER TO TOUCH VEYRA PRIVATE STORAGE!
     */
    fun executeGhostPanic() {
        destroyGhostSessionInternal(
            reasonMessage = "Ghost Panic executed • Temporary session wiped (Private Storage safe)",
            closeTabsCallback = true,
            navigateHome = true
        )
    }

    /**
     * Manual or timer-triggered Ghost session destruction.
     */
    fun destroyActiveGhostSession(expiredByTimer: Boolean = false) {
        val msg = if (expiredByTimer) {
            "Ghost session self-destructed • Temporary data wiped"
        } else {
            "Ghost session destroyed • Temporary data wiped"
        }
        destroyGhostSessionInternal(
            reasonMessage = msg,
            closeTabsCallback = true,
            navigateHome = true
        )
    }

    private fun destroyGhostSessionInternal(
        reasonMessage: String,
        closeTabsCallback: Boolean,
        navigateHome: Boolean
    ) {
        countdownJob?.cancel()
        countdownJob = null

        val snapshot = _session.value
        val contextIds = snapshot.identities.map { it.contextId }
        val sessionId = snapshot.sessionId

        _session.update { it.copy(isDestroying = true) }

        if (closeTabsCallback) {
            onCloseAllGhostTabs()
        }

        // 1. Destroy temporary downloads & ephemeral Keystore keys (NEVER touches VeyraPrivateStorage)
        if (sessionId != null) {
            downloadVault.destroySessionVault(sessionId)
        }
        downloadVault.wipeAllTemporaryGhostData()

        // 2. Clear GeckoView isolated session contexts & ephemeral auth sessions
        GeckoRuntimeProvider.clearGhostSessionContexts(contextIds)

        // 3. Clear incognito site permissions & WebView session state
        onClearIncognitoPermissions()
        runCatching { PrivacyManager.endIncognitoSession(appContext) }

        // 4. Clear non-sensitive self-destruct deadline & cancel WorkManager task
        GhostSessionStateStore.clearDeadline(appContext)
        GhostSessionCleanupWorker.cancelScheduledCleanup(appContext)

        // 5. Reset runtime state
        perSitePausedHosts.clear()
        _session.value = GhostSessionSnapshot()
        _shield.update {
            it.copy(
                sessionTrackersBlocked = 0,
                lastBlockedTrackerDomain = null,
                isSiteShieldPaused = false
            )
        }

        if (navigateHome) {
            onNavigateToNormalHome()
        }
        onStatusFeedback(reasonMessage)
    }

    private fun persistAndScheduleSelfDestruct(
        sessionId: String,
        expiresAt: Long,
        contextIds: List<String>
    ) {
        GhostSessionStateStore.saveActiveDeadline(
            context = appContext,
            sessionId = sessionId,
            expiresAtEpochMs = expiresAt,
            contextIds = contextIds
        )
        if (expiresAt > 0L) {
            val delayMs = (expiresAt - System.currentTimeMillis()).coerceAtLeast(5_000L)
            GhostSessionCleanupWorker.scheduleExpirationCleanup(appContext, delayMs)
        } else {
            GhostSessionCleanupWorker.cancelScheduledCleanup(appContext)
        }
    }

    private fun startCountdownTicker() {
        countdownJob?.cancel()
        val expiresAt = _session.value.expiresAt
        if (expiresAt <= 0L) return

        countdownJob = scope.launch {
            while (isActive) {
                val now = System.currentTimeMillis()
                val snapshot = _session.value
                if (!snapshot.isActive || snapshot.expiresAt <= 0L) break
                val remaining = ((snapshot.expiresAt - now) / 1000L).coerceAtLeast(0L)
                _session.update { it.copy(remainingSeconds = remaining) }
                if (now >= snapshot.expiresAt) {
                    destroyActiveGhostSession(expiredByTimer = true)
                    break
                }
                delay(1_000L)
            }
        }
    }

    private fun fetchUrlStream(request: IncomingDownloadRequest): ByteArrayInputStream {
        val httpReq = Request.Builder()
            .url(request.url)
            .header("User-Agent", request.userAgent)
            .apply {
                if (request.referer.isNotBlank()) header("Referer", request.referer)
            }
            .get()
            .build()
        httpClient.newCall(httpReq).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("HTTP ${response.code}")
            }
            val body = response.body ?: throw IllegalStateException("Empty download response")
            val bytes = GhostDownloadVault.readStreamBytesCapped(body.byteStream())
            return ByteArrayInputStream(bytes)
        }
    }

    fun cleanup() {
        countdownJob?.cancel()
    }
}
