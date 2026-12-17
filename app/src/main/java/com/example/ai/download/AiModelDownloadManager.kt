package com.example.ai.download

import android.content.Context
import com.example.ai.runtime.GemmaRuntimeManager
import com.example.downloads.AndroidNetworkPolicyChecker
import com.example.downloads.DownloadCancelledException
import com.example.downloads.DownloadEngine
import com.example.downloads.DownloadFormatter
import com.example.downloads.DownloadManagerRepository
import com.example.downloads.DownloadNotificationManager
import com.example.downloads.DownloadPausedException
import com.example.downloads.DownloadPolicyBlockedException
import com.example.downloads.DownloadServiceSummary
import com.example.downloads.DownloadStorageManager
import com.example.downloads.InsufficientStorageException
import com.example.downloads.VeyraDownloadService
import com.example.settings.BrowserPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max

/**
 * Coordinates one-click downloading, pausing, resuming, app-restart recovery,
 * SHA-256 verification, streaming split-GGUF reconstruction, and atomic installation
 * of Google Gemma 4 E2B inside VEYRA Browser.
 *
 * Reuses the existing [DownloadEngine], [OkHttpClient], [DownloadNotificationManager],
 * and [VeyraDownloadService] without duplicating HTTP/download stacks or eagerly loading
 * the 3.12 GiB model into RAM upon completion.
 */
class AiModelDownloadManager(
    context: Context,
    private val spec: AiModelReleaseManifestSpec = VeyraAiReleaseCatalog.PRODUCTION_RELEASE_SPEC,
    private val downloadEngine: DownloadEngine = DownloadManagerRepository.getInstance(context).engineForSubsystems(),
    private val storageAndVerifier: AiModelStorageAndVerifier = AiModelStorageAndVerifier(context.applicationContext, spec),
    private val releaseRepository: AiModelReleaseRepository = AiModelReleaseRepository(downloadEngine.client(), spec),
    private val notificationManager: DownloadNotificationManager = DownloadNotificationManager(context.applicationContext),
    private val gemmaRuntimeManager: GemmaRuntimeManager = GemmaRuntimeManager.getInstance(context.applicationContext),
    private val preferencesProvider: () -> BrowserPreferences = { DownloadManagerRepository.cachedPreferences() },
    private val enableForegroundService: Boolean = true,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + mainDispatcher)
    private val controlMutex = Mutex()

    private val pauseRequested = AtomicBoolean(false)
    private val cancelRequested = AtomicBoolean(false)
    private var activeInstallJob: Job? = null

    private val _uiState = MutableStateFlow(buildInitialUiState())
    val uiState: StateFlow<AiDownloadUiState> = _uiState.asStateFlow()

    private val _serviceSummary = MutableStateFlow(DownloadServiceSummary())
    val serviceSummary: StateFlow<DownloadServiceSummary> = _serviceSummary.asStateFlow()

    private var lastNotificationUpdateMs: Long = 0L

    init {
        reconcileOnStartup()
    }

    private fun buildInitialUiState(): AiDownloadUiState {
        val storage = storageAndVerifier.evaluateStorageBudget()
        return AiDownloadUiState(
            modelDisplayName = spec.modelDisplayName,
            quantizationLabel = spec.quantizationLabel,
            releaseTag = spec.releaseTag,
            totalDownloadBytes = spec.totalDownloadBytes,
            assets = spec.assets.map { asset ->
                AiAssetDownloadState(
                    id = asset.id,
                    fileName = asset.fileName,
                    roleLabel = asset.roleLabel,
                    downloadedBytes = 0L,
                    totalBytes = asset.expectedSizeBytes,
                    status = AiAssetTransferStatus.PENDING
                )
            },
            storageSummary = storage
        )
    }

    fun refreshStorageAndStatus() {
        if (activeInstallJob?.isActive == true) {
            _uiState.update { it.copy(storageSummary = storageAndVerifier.evaluateStorageBudget()) }
            return
        }
        reconcileOnStartup()
    }

    fun reconcileOnStartup() {
        if (activeInstallJob?.isActive == true) return
        storageAndVerifier.cleanupAssemblingTemp()

        val persisted = storageAndVerifier.loadPersistedState()
        val storage = storageAndVerifier.evaluateStorageBudget()

        if (storageAndVerifier.isInstalledReadyOnDisk(persisted)) {
            val modelFile = storageAndVerifier.installedModelFile()
            val mmprojFile = storageAndVerifier.installedMmprojFile()
            gemmaRuntimeManager.markInstalledModelAvailable(
                modelFile = modelFile,
                mmprojFile = mmprojFile,
                verifiedSha256 = persisted.installedModelSha256
            )
            _uiState.value = buildInitialUiState().copy(
                status = AiInstallStatus.AI_READY,
                totalDownloadedBytes = spec.totalDownloadBytes,
                stageDetailMessage = "VEYRA AI READY • Verified Gemma 4 E2B installed offline on device.",
                assets = spec.assets.map { asset ->
                    AiAssetDownloadState(
                        id = asset.id,
                        fileName = asset.fileName,
                        roleLabel = asset.roleLabel,
                        downloadedBytes = asset.expectedSizeBytes,
                        totalBytes = asset.expectedSizeBytes,
                        status = AiAssetTransferStatus.VERIFIED
                    )
                },
                storageSummary = storage,
                installedModelPath = modelFile.absolutePath,
                installedMmprojPath = mmprojFile.absolutePath,
                installedAtMillis = persisted.installedAtMillis
            )
            refreshServiceSummary()
            return
        }

        val assetStates = buildAssetStatesFromDisk(persisted)
        val totalOnDisk = assetStates.sumOf { it.downloadedBytes }

        val reconciledStatus = when {
            persisted.status == AiInstallStatus.MODEL_CORRUPTED -> AiInstallStatus.MODEL_CORRUPTED
            persisted.status == AiInstallStatus.DOWNLOAD_FAILED && totalOnDisk > 0L -> AiInstallStatus.DOWNLOAD_FAILED
            totalOnDisk > 0L -> AiInstallStatus.PAUSED
            persisted.status == AiInstallStatus.INSUFFICIENT_STORAGE && !storage.hasSufficientStorage ->
                AiInstallStatus.INSUFFICIENT_STORAGE
            else -> AiInstallStatus.AI_NOT_INSTALLED
        }

        val detail = when (reconciledStatus) {
            AiInstallStatus.PAUSED ->
                "Interrupted download ready to resume (${DownloadFormatter.formatBytes(totalOnDisk)} of ${DownloadFormatter.formatBytes(spec.totalDownloadBytes)} on disk)."
            AiInstallStatus.DOWNLOAD_FAILED ->
                persisted.errorMessage ?: "Previous download did not finish. Tap Retry to resume safely."
            AiInstallStatus.MODEL_CORRUPTED ->
                persisted.errorMessage ?: "A downloaded file failed SHA-256 verification. Tap Retry to re-download cleanly."
            AiInstallStatus.INSUFFICIENT_STORAGE ->
                buildInsufficientStorageMessage(storage)
            else ->
                "Download and install Google Gemma 4 E2B (${DownloadFormatter.formatBytes(spec.totalDownloadBytes)}) for 100% private offline AI."
        }

        _uiState.value = buildInitialUiState().copy(
            status = reconciledStatus,
            totalDownloadedBytes = totalOnDisk,
            stageDetailMessage = detail,
            errorMessage = if (reconciledStatus == AiInstallStatus.DOWNLOAD_FAILED ||
                reconciledStatus == AiInstallStatus.MODEL_CORRUPTED ||
                reconciledStatus == AiInstallStatus.INSUFFICIENT_STORAGE
            ) detail else null,
            assets = assetStates,
            storageSummary = storage
        )
        refreshServiceSummary()
    }

    fun startOrResumeInstall(): Boolean {
        if (activeInstallJob?.isActive == true || _uiState.value.status.isBusy) {
            return false
        }
        pauseRequested.set(false)
        cancelRequested.set(false)

        activeInstallJob = scope.launch {
            runInstallPipeline()
        }
        return true
    }

    fun pauseDownload() {
        pauseRequested.set(true)
        if (activeInstallJob?.isActive != true) {
            val current = _uiState.value
            if (current.status == AiInstallStatus.DOWNLOADING ||
                current.status == AiInstallStatus.CHECKING_RELEASE ||
                current.status == AiInstallStatus.PREPARING_DOWNLOAD
            ) {
                transitionToPaused()
            }
        }
    }

    fun resumeDownload() {
        startOrResumeInstall()
    }

    fun retryFailed() {
        startOrResumeInstall()
    }

    fun cancelDownload() {
        cancelRequested.set(true)
        pauseRequested.set(false)
        val running = activeInstallJob
        if (running?.isActive == true) {
            running.cancel()
        }
        scope.launch {
            controlMutex.withLock {
                withContext(ioDispatcher) {
                    storageAndVerifier.cleanupAssemblingTemp()
                    storageAndVerifier.deleteStagedTemporaryFiles()
                    val persisted = storageAndVerifier.loadPersistedState()
                    if (!storageAndVerifier.isInstalledReadyOnDisk(persisted)) {
                        storageAndVerifier.savePersistedState(
                            PersistedAiDownloadState(status = AiInstallStatus.AI_NOT_INSTALLED)
                        )
                    }
                }
                notificationManager.cancelAiDownloadNotification()
                reconcileOnStartup()
            }
        }
    }

    fun deleteDownloadedAiFiles() {
        cancelRequested.set(true)
        pauseRequested.set(false)
        activeInstallJob?.cancel()
        scope.launch {
            controlMutex.withLock {
                withContext(ioDispatcher) {
                    storageAndVerifier.deleteAllAiFiles()
                }
                gemmaRuntimeManager.clearInstalledDownloadCenterModel()
                notificationManager.cancelAiDownloadNotification()
                _uiState.value = buildInitialUiState().copy(
                    status = AiInstallStatus.AI_NOT_INSTALLED,
                    stageDetailMessage = "Downloaded VEYRA AI files deleted from device storage.",
                    storageSummary = storageAndVerifier.evaluateStorageBudget()
                )
                refreshServiceSummary()
            }
        }
    }

    private suspend fun runInstallPipeline() {
        controlMutex.withLock {
            try {
                if (_uiState.value.status == AiInstallStatus.AI_READY &&
                    storageAndVerifier.isInstalledReadyOnDisk(storageAndVerifier.loadPersistedState())
                ) {
                    return@withLock
                }

                // 1. Checking Release
                _uiState.update {
                    it.copy(
                        status = AiInstallStatus.CHECKING_RELEASE,
                        errorMessage = null,
                        speedBytesPerSec = 0L,
                        etaSeconds = -1L,
                        stageDetailMessage = "Checking VEYRA AI release manifest (${spec.releaseTag})…"
                    )
                }
                persistCurrentStatus(AiInstallStatus.CHECKING_RELEASE)
                refreshServiceSummary()

                val releaseResult = releaseRepository.resolveRelease()
                if (checkUserAbortDuringSetup()) return@withLock

                val release = releaseResult.getOrElse { err ->
                    val msg = err.message ?: "Could not verify VEYRA AI GitHub release metadata."
                    transitionToFailed(msg)
                    return@withLock
                }

                // 2. Preparing Download + Exact Peak Storage Verification
                _uiState.update {
                    it.copy(
                        status = AiInstallStatus.PREPARING_DOWNLOAD,
                        usedFallbackReleaseUrls = release.usedFallbackUrls,
                        stageDetailMessage = "Verifying available storage space…"
                    )
                }
                val storageSummary = withContext(ioDispatcher) {
                    sanitizeOversizedStagingFiles()
                    storageAndVerifier.evaluateStorageBudget()
                }
                if (checkUserAbortDuringSetup()) return@withLock

                if (!storageSummary.hasSufficientStorage) {
                    val msg = buildInsufficientStorageMessage(storageSummary)
                    persistCurrentStatus(AiInstallStatus.INSUFFICIENT_STORAGE, errorMessage = msg)
                    _uiState.update {
                        it.copy(
                            status = AiInstallStatus.INSUFFICIENT_STORAGE,
                            storageSummary = storageSummary,
                            errorMessage = msg,
                            stageDetailMessage = msg,
                            speedBytesPerSec = 0L,
                            etaSeconds = -1L
                        )
                    }
                    refreshServiceSummary()
                    return@withLock
                }

                if (enableForegroundService) {
                    VeyraDownloadService.ensureRunning(appContext)
                }

                // 3. Download all 3 required assets sequentially with real byte progress & Range resume
                var persisted = withContext(ioDispatcher) { storageAndVerifier.loadPersistedState() }
                val eTags = persisted.etags.toMutableMap()
                val lastModifieds = persisted.lastModifieds.toMutableMap()

                _uiState.update {
                    it.copy(
                        status = AiInstallStatus.DOWNLOADING,
                        storageSummary = storageSummary,
                        stageDetailMessage = "Downloading VEYRA AI assets…"
                    )
                }
                persistCurrentStatus(AiInstallStatus.DOWNLOADING)
                refreshServiceSummary()

                for (assetSpec in spec.assets) {
                    if (checkUserAbortDuringSetup()) return@withLock

                    val resolvedAsset = release.assetsById[assetSpec.id]
                        ?: error("Resolved release missing ${assetSpec.fileName}")
                    val stagedFile = storageAndVerifier.stagedAssetFile(assetSpec.id)
                    val existingLength = withContext(ioDispatcher) {
                        if (stagedFile.exists() && stagedFile.isFile) stagedFile.length() else 0L
                    }

                    if (existingLength == assetSpec.expectedSizeBytes) {
                        val isVerifiedAlready = assetSpec.id in persisted.verifiedAssets
                        updateAssetRow(assetSpec.id) { row ->
                            row.copy(
                                downloadedBytes = existingLength,
                                status = if (isVerifiedAlready) AiAssetTransferStatus.VERIFIED else AiAssetTransferStatus.VERIFYING,
                                speedBytesPerSec = 0L,
                                errorMessage = null
                            )
                        }
                        continue
                    }

                    updateAssetRow(assetSpec.id) { row ->
                        row.copy(
                            downloadedBytes = existingLength,
                            status = AiAssetTransferStatus.DOWNLOADING,
                            errorMessage = null
                        )
                    }

                    val transferResult = downloadEngine.executeTransfer(
                        downloadId = DownloadNotificationManager.AI_DOWNLOAD_TARGET_ID - assetSpec.id.ordinal,
                        url = resolvedAsset.downloadUrl,
                        currentFileName = assetSpec.fileName,
                        currentMimeType = "application/octet-stream",
                        existingTempPath = stagedFile.absolutePath,
                        existingETag = eTags[assetSpec.id].orEmpty(),
                        existingLastModified = lastModifieds[assetSpec.id].orEmpty(),
                        transientHeaders = null,
                        preferencesProvider = preferencesProvider,
                        isPauseRequested = { pauseRequested.get() },
                        isCancelRequested = { cancelRequested.get() },
                        onProgress = { progress ->
                            if (!progress.eTag.isNullOrBlank()) {
                                eTags[assetSpec.id] = progress.eTag
                            }
                            if (!progress.lastModified.isNullOrBlank()) {
                                lastModifieds[assetSpec.id] = progress.lastModified
                            }

                            val clampedBytes = progress.downloadedBytes.coerceIn(0L, assetSpec.expectedSizeBytes)
                            updateAssetRow(assetSpec.id) { row ->
                                row.copy(
                                    downloadedBytes = clampedBytes,
                                    status = AiAssetTransferStatus.DOWNLOADING,
                                    speedBytesPerSec = progress.speedBytesPerSec,
                                    errorMessage = null
                                )
                            }

                            val totalDownloaded = _uiState.value.assets.sumOf { it.downloadedBytes }
                            val remainingAll = (spec.totalDownloadBytes - totalDownloaded).coerceAtLeast(0L)
                            val overallEta = if (progress.speedBytesPerSec > 0L) {
                                remainingAll / progress.speedBytesPerSec
                            } else {
                                -1L
                            }

                            _uiState.update {
                                it.copy(
                                    status = AiInstallStatus.DOWNLOADING,
                                    totalDownloadedBytes = totalDownloaded,
                                    speedBytesPerSec = progress.speedBytesPerSec,
                                    etaSeconds = overallEta,
                                    stageDetailMessage = "Downloading ${assetSpec.fileName}…"
                                )
                            }
                            maybePostActiveProgressNotification(force = clampedBytes == assetSpec.expectedSizeBytes)
                            refreshServiceSummary()
                        },
                        overrideTempFile = stagedFile,
                        allowSegmented = false,
                        enforceStorageCheck = false
                    )

                    eTags[assetSpec.id] = transferResult.eTag
                    lastModifieds[assetSpec.id] = transferResult.lastModified
                    storageAndVerifier.savePersistedState(
                        persisted.copy(
                            status = AiInstallStatus.DOWNLOADING,
                            etags = eTags,
                            lastModifieds = lastModifieds
                        )
                    )
                    persisted = storageAndVerifier.loadPersistedState()

                    updateAssetRow(assetSpec.id) { row ->
                        row.copy(
                            downloadedBytes = assetSpec.expectedSizeBytes,
                            status = AiAssetTransferStatus.PENDING,
                            speedBytesPerSec = 0L,
                            errorMessage = null
                        )
                    }
                }

                // 4. Streaming SHA-256 verification for all 3 files
                _uiState.update {
                    it.copy(
                        status = AiInstallStatus.VERIFYING_FILES,
                        totalDownloadedBytes = spec.totalDownloadBytes,
                        speedBytesPerSec = 0L,
                        etaSeconds = -1L,
                        verificationPercent = 0,
                        stageDetailMessage = "Verifying SHA-256 checksums for all downloaded assets…"
                    )
                }
                persistCurrentStatus(AiInstallStatus.VERIFYING_FILES)
                maybePostActiveProgressNotification(force = true)
                refreshServiceSummary()

                val totalVerifyBytes = spec.totalDownloadBytes.coerceAtLeast(1L)
                var verifiedAccumulator = 0L
                val verifiedSet = mutableSetOf<AiAssetId>()

                for (assetSpec in spec.assets) {
                    if (checkUserAbortDuringSetup()) return@withLock
                    updateAssetRow(assetSpec.id) {
                        it.copy(status = AiAssetTransferStatus.VERIFYING, errorMessage = null)
                    }
                    _uiState.update {
                        it.copy(stageDetailMessage = "Verifying SHA-256 of ${assetSpec.fileName}…")
                    }

                    val file = storageAndVerifier.stagedAssetFile(assetSpec.id)
                    val verifyResult = withContext(ioDispatcher) {
                        storageAndVerifier.verifyFileSha256Streaming(
                            file = file,
                            expectedSizeBytes = assetSpec.expectedSizeBytes,
                            expectedSha256 = assetSpec.expectedSha256,
                            requireGgufMagic = spec.requireGgufMagic && assetSpec.isGgufBinary,
                            assetId = assetSpec.id
                        ) { processed, _ ->
                            val pct = (((verifiedAccumulator + processed) * 100L) / totalVerifyBytes).toInt().coerceIn(0, 100)
                            _uiState.update { state -> state.copy(verificationPercent = pct) }
                        }
                    }

                    when (verifyResult) {
                        is StorageOrVerifyResult.Success -> {
                            verifiedAccumulator += assetSpec.expectedSizeBytes
                            verifiedSet.add(assetSpec.id)
                            updateAssetRow(assetSpec.id) {
                                it.copy(status = AiAssetTransferStatus.VERIFIED, errorMessage = null)
                            }
                        }
                        is StorageOrVerifyResult.Corrupted -> {
                            withContext(ioDispatcher) { runCatching { file.delete() } }
                            updateAssetRow(assetSpec.id) {
                                it.copy(
                                    downloadedBytes = 0L,
                                    status = AiAssetTransferStatus.CORRUPTED,
                                    errorMessage = verifyResult.message
                                )
                            }
                            transitionToCorrupted(verifyResult.message, verifiedSet)
                            return@withLock
                        }
                        is StorageOrVerifyResult.Failed -> {
                            updateAssetRow(assetSpec.id) {
                                it.copy(status = AiAssetTransferStatus.FAILED, errorMessage = verifyResult.message)
                            }
                            transitionToFailed(verifyResult.message)
                            return@withLock
                        }
                    }
                }

                // 5. Reconstruct Model (streaming part-00 + part-01 -> .gguf + full SHA-256)
                val availableBeforeAssembly = storageAndVerifier.availableDeviceStorageBytes()
                val neededForAssembly = spec.reconstructedModelSizeBytes
                if (availableBeforeAssembly < neededForAssembly) {
                    val storageNow = storageAndVerifier.evaluateStorageBudget()
                    val msg = buildInsufficientStorageMessage(storageNow)
                    persistCurrentStatus(AiInstallStatus.INSUFFICIENT_STORAGE, errorMessage = msg)
                    _uiState.update {
                        it.copy(
                            status = AiInstallStatus.INSUFFICIENT_STORAGE,
                            storageSummary = storageNow,
                            errorMessage = msg,
                            stageDetailMessage = msg
                        )
                    }
                    refreshServiceSummary()
                    return@withLock
                }

                _uiState.update {
                    it.copy(
                        status = AiInstallStatus.RECONSTRUCTING_MODEL,
                        verificationPercent = 100,
                        reconstructionPercent = 0,
                        stageDetailMessage = "Reconstructing ${spec.reconstructedModelFileName} from verified parts…"
                    )
                }
                persistCurrentStatus(AiInstallStatus.RECONSTRUCTING_MODEL)
                maybePostActiveProgressNotification(force = true)
                refreshServiceSummary()

                val reconstructResult = withContext(ioDispatcher) {
                    storageAndVerifier.reconstructSplitModelStreaming { pct, _, _ ->
                        _uiState.update { state ->
                            state.copy(
                                reconstructionPercent = pct,
                                stageDetailMessage = "Reconstructing & verifying ${spec.reconstructedModelFileName} ($pct%)…"
                            )
                        }
                        maybePostActiveProgressNotification(force = false)
                    }
                }

                val assemblingFile = when (reconstructResult) {
                    is StorageOrVerifyResult.Success -> reconstructResult.value
                    is StorageOrVerifyResult.Corrupted -> {
                        transitionToCorrupted(reconstructResult.message, verifiedSet)
                        return@withLock
                    }
                    is StorageOrVerifyResult.Failed -> {
                        transitionToFailed(reconstructResult.message)
                        return@withLock
                    }
                }

                // 6. Installing (atomic promote + cleanup of split parts + update GemmaRuntimeManager WITHOUT RAM load)
                _uiState.update {
                    it.copy(
                        status = AiInstallStatus.INSTALLING,
                        reconstructionPercent = 100,
                        stageDetailMessage = "Installing VEYRA AI into private storage & cleaning temporary parts…"
                    )
                }
                persistCurrentStatus(AiInstallStatus.INSTALLING)
                maybePostActiveProgressNotification(force = true)
                refreshServiceSummary()

                val installResult = withContext(ioDispatcher) {
                    storageAndVerifier.installVerifiedFilesAtomically(assemblingFile)
                }

                val (installedModel, installedMmproj) = when (installResult) {
                    is StorageOrVerifyResult.Success -> installResult.value
                    is StorageOrVerifyResult.Corrupted -> {
                        transitionToCorrupted(installResult.message, verifiedSet)
                        return@withLock
                    }
                    is StorageOrVerifyResult.Failed -> {
                        transitionToFailed(installResult.message)
                        return@withLock
                    }
                }

                val installedAt = System.currentTimeMillis()
                withContext(ioDispatcher) {
                    storageAndVerifier.savePersistedState(
                        PersistedAiDownloadState(
                            status = AiInstallStatus.AI_READY,
                            verifiedAssets = AiAssetId.entries.toSet(),
                            installedModelSha256 = spec.reconstructedModelSha256,
                            installedMmprojSha256 = spec.assetFor(AiAssetId.MMPROJ).expectedSha256,
                            installedAtMillis = installedAt,
                            etags = eTags,
                            lastModifieds = lastModifieds
                        )
                    )
                }

                // Requirement 5.8: register availability cleanly WITHOUT loading multi-GB model into RAM
                gemmaRuntimeManager.markInstalledModelAvailable(
                    modelFile = installedModel,
                    mmprojFile = installedMmproj,
                    verifiedSha256 = spec.reconstructedModelSha256
                )

                val postStorage = storageAndVerifier.evaluateStorageBudget()
                _uiState.update {
                    it.copy(
                        status = AiInstallStatus.AI_READY,
                        totalDownloadedBytes = spec.totalDownloadBytes,
                        speedBytesPerSec = 0L,
                        etaSeconds = 0L,
                        errorMessage = null,
                        stageDetailMessage = "VEYRA AI READY • Google Gemma 4 E2B verified & ready for offline use.",
                        storageSummary = postStorage,
                        installedModelPath = installedModel.absolutePath,
                        installedMmprojPath = installedMmproj.absolutePath,
                        installedAtMillis = installedAt
                    )
                }

                val prefs = preferencesProvider()
                notificationManager.showAiDownloadCompleted(
                    completionEnabledOrDefault(prefs)
                )
            } catch (_: DownloadPausedException) {
                transitionToPaused()
            } catch (_: DownloadCancelledException) {
                handleCancellationCleanup()
            } catch (_: CancellationException) {
                when {
                    cancelRequested.get() -> handleCancellationCleanup()
                    pauseRequested.get() -> transitionToPaused()
                    else -> transitionToPaused()
                }
            } catch (e: InsufficientStorageException) {
                val storageNow = storageAndVerifier.evaluateStorageBudget()
                val msg = buildInsufficientStorageMessage(storageNow)
                persistCurrentStatus(AiInstallStatus.INSUFFICIENT_STORAGE, errorMessage = msg)
                _uiState.update {
                    it.copy(
                        status = AiInstallStatus.INSUFFICIENT_STORAGE,
                        storageSummary = storageNow,
                        errorMessage = msg,
                        stageDetailMessage = msg,
                        speedBytesPerSec = 0L,
                        etaSeconds = -1L
                    )
                }
            } catch (e: DownloadPolicyBlockedException) {
                val msg = e.message.orEmpty().ifBlank { "Paused due to network or battery saver policy." }
                transitionToFailed(msg)
            } catch (e: Throwable) {
                val msg = e.message?.take(220).orEmpty().ifBlank { "Download interrupted unexpectedly." }
                transitionToFailed(msg)
            } finally {
                refreshServiceSummary()
            }
        }
    }

    private fun completionEnabledOrDefault(prefs: BrowserPreferences): Boolean =
        prefs.downloadCompletionNotificationsEnabled

    private fun sanitizeOversizedStagingFiles() {
        for (asset in spec.assets) {
            val file = storageAndVerifier.stagedAssetFile(asset.id)
            if (file.exists() && file.length() > asset.expectedSizeBytes) {
                runCatching { file.delete() }
            }
        }
    }

    private fun checkUserAbortDuringSetup(): Boolean {
        if (cancelRequested.get()) {
            handleCancellationCleanup()
            return true
        }
        if (pauseRequested.get()) {
            transitionToPaused()
            return true
        }
        return false
    }

    private fun transitionToPaused() {
        val persisted = storageAndVerifier.loadPersistedState()
        val syncedAssets = buildAssetStatesFromDisk(persisted).map { row ->
            val targetStatus = if (row.downloadedBytes >= row.totalBytes && row.totalBytes > 0L) {
                if (row.id in persisted.verifiedAssets) AiAssetTransferStatus.VERIFIED else AiAssetTransferStatus.PENDING
            } else if (row.downloadedBytes > 0L) {
                AiAssetTransferStatus.PAUSED
            } else {
                AiAssetTransferStatus.PENDING
            }
            row.copy(status = targetStatus, speedBytesPerSec = 0L)
        }
        val totalOnDisk = syncedAssets.sumOf { it.downloadedBytes }
        val storageNow = storageAndVerifier.evaluateStorageBudget()

        storageAndVerifier.savePersistedState(
            persisted.copy(status = AiInstallStatus.PAUSED, errorMessage = null)
        )
        _uiState.update {
            it.copy(
                status = AiInstallStatus.PAUSED,
                totalDownloadedBytes = totalOnDisk,
                speedBytesPerSec = 0L,
                etaSeconds = -1L,
                errorMessage = null,
                stageDetailMessage = "Paused • ${DownloadFormatter.formatBytes(totalOnDisk)} of ${DownloadFormatter.formatBytes(spec.totalDownloadBytes)} saved on device.",
                assets = syncedAssets,
                storageSummary = storageNow
            )
        }

        val pct = _uiState.value.overallProgressPercent
        notificationManager.showAiDownloadProgress(
            title = "VEYRA AI Download Paused",
            detailLine = "Paused • ${DownloadFormatter.formatBytes(totalOnDisk)} / ${DownloadFormatter.formatBytes(spec.totalDownloadBytes)}",
            progressPercent = pct,
            isPaused = true,
            isIndeterminate = false,
            notificationsEnabled = preferencesProvider().downloadNotificationsEnabled
        )
    }

    private fun transitionToFailed(reason: String) {
        val persisted = storageAndVerifier.loadPersistedState()
        val syncedAssets = buildAssetStatesFromDisk(persisted).map { row ->
            if (row.downloadedBytes < row.totalBytes && row.status == AiAssetTransferStatus.DOWNLOADING) {
                row.copy(status = AiAssetTransferStatus.FAILED, speedBytesPerSec = 0L, errorMessage = reason)
            } else {
                row.copy(speedBytesPerSec = 0L)
            }
        }
        val totalOnDisk = syncedAssets.sumOf { it.downloadedBytes }
        val storageNow = storageAndVerifier.evaluateStorageBudget()

        storageAndVerifier.savePersistedState(
            persisted.copy(status = AiInstallStatus.DOWNLOAD_FAILED, errorMessage = reason)
        )
        _uiState.update {
            it.copy(
                status = AiInstallStatus.DOWNLOAD_FAILED,
                totalDownloadedBytes = totalOnDisk,
                speedBytesPerSec = 0L,
                etaSeconds = -1L,
                errorMessage = reason,
                stageDetailMessage = reason,
                assets = syncedAssets,
                storageSummary = storageNow
            )
        }

        notificationManager.showAiDownloadFailed(
            reason = reason,
            notificationsEnabled = preferencesProvider().downloadCompletionNotificationsEnabled
        )
    }

    private fun transitionToCorrupted(reason: String, verifiedAssets: Set<AiAssetId>) {
        val persisted = storageAndVerifier.loadPersistedState()
        val syncedAssets = buildAssetStatesFromDisk(persisted).map { row ->
            when {
                row.id in verifiedAssets -> row.copy(status = AiAssetTransferStatus.VERIFIED, speedBytesPerSec = 0L)
                row.status == AiAssetTransferStatus.CORRUPTED -> row.copy(speedBytesPerSec = 0L)
                else -> row.copy(speedBytesPerSec = 0L)
            }
        }
        val totalOnDisk = syncedAssets.sumOf { it.downloadedBytes }
        storageAndVerifier.savePersistedState(
            persisted.copy(
                status = AiInstallStatus.MODEL_CORRUPTED,
                verifiedAssets = verifiedAssets,
                errorMessage = reason
            )
        )
        _uiState.update {
            it.copy(
                status = AiInstallStatus.MODEL_CORRUPTED,
                totalDownloadedBytes = totalOnDisk,
                speedBytesPerSec = 0L,
                etaSeconds = -1L,
                errorMessage = reason,
                stageDetailMessage = reason,
                assets = syncedAssets,
                storageSummary = storageAndVerifier.evaluateStorageBudget()
            )
        }
        notificationManager.showAiDownloadFailed(
            reason = reason,
            notificationsEnabled = preferencesProvider().downloadCompletionNotificationsEnabled
        )
    }

    private fun handleCancellationCleanup() {
        storageAndVerifier.cleanupAssemblingTemp()
        storageAndVerifier.deleteStagedTemporaryFiles()
        storageAndVerifier.savePersistedState(PersistedAiDownloadState(status = AiInstallStatus.AI_NOT_INSTALLED))
        notificationManager.cancelAiDownloadNotification()
        _uiState.value = buildInitialUiState().copy(
            status = AiInstallStatus.AI_NOT_INSTALLED,
            stageDetailMessage = "Download cancelled and temporary files removed.",
            storageSummary = storageAndVerifier.evaluateStorageBudget()
        )
    }

    private fun persistCurrentStatus(status: AiInstallStatus, errorMessage: String? = null) {
        val current = storageAndVerifier.loadPersistedState()
        storageAndVerifier.savePersistedState(current.copy(status = status, errorMessage = errorMessage))
    }

    private fun buildAssetStatesFromDisk(persisted: PersistedAiDownloadState): List<AiAssetDownloadState> {
        val installedComplete = storageAndVerifier.isInstalledReadyOnDisk(persisted)
        return spec.assets.map { asset ->
            val file = storageAndVerifier.stagedAssetFile(asset.id)
            val bytes = when {
                installedComplete -> asset.expectedSizeBytes
                file.exists() && file.isFile -> file.length().coerceIn(0L, asset.expectedSizeBytes)
                else -> 0L
            }
            val assetStatus = when {
                installedComplete || asset.id in persisted.verifiedAssets && bytes == asset.expectedSizeBytes ->
                    AiAssetTransferStatus.VERIFIED
                bytes >= asset.expectedSizeBytes -> AiAssetTransferStatus.PENDING
                bytes > 0L && persisted.status == AiInstallStatus.DOWNLOAD_FAILED -> AiAssetTransferStatus.FAILED
                bytes > 0L -> AiAssetTransferStatus.PAUSED
                else -> AiAssetTransferStatus.PENDING
            }
            AiAssetDownloadState(
                id = asset.id,
                fileName = asset.fileName,
                roleLabel = asset.roleLabel,
                downloadedBytes = bytes,
                totalBytes = asset.expectedSizeBytes,
                status = assetStatus
            )
        }
    }

    private fun updateAssetRow(
        id: AiAssetId,
        transform: (AiAssetDownloadState) -> AiAssetDownloadState
    ) {
        _uiState.update { state ->
            state.copy(
                assets = state.assets.map { row -> if (row.id == id) transform(row) else row }
            )
        }
    }

    private fun maybePostActiveProgressNotification(force: Boolean) {
        val now = System.currentTimeMillis()
        if (!force && now - lastNotificationUpdateMs < 500L) return
        lastNotificationUpdateMs = now

        val s = _uiState.value
        val notificationsEnabled = preferencesProvider().downloadNotificationsEnabled
        when (s.status) {
            AiInstallStatus.DOWNLOADING -> {
                val pct = s.overallProgressPercent
                val speed = DownloadFormatter.formatSpeed(s.speedBytesPerSec)
                val eta = DownloadFormatter.formatEta(s.etaSeconds)
                val detail = listOfNotNull(
                    "$pct%",
                    "${DownloadFormatter.formatBytes(s.totalDownloadedBytes)} / ${DownloadFormatter.formatBytes(s.totalDownloadBytes)}",
                    speed.ifBlank { null },
                    eta.ifBlank { null }
                ).joinToString(" • ")
                notificationManager.showAiDownloadProgress(
                    title = "Downloading VEYRA AI",
                    detailLine = detail,
                    progressPercent = pct,
                    isPaused = false,
                    isIndeterminate = false,
                    notificationsEnabled = notificationsEnabled
                )
            }
            AiInstallStatus.VERIFYING_FILES -> {
                notificationManager.showAiDownloadProgress(
                    title = "Verifying VEYRA AI",
                    detailLine = "SHA-256 verification • ${s.verificationPercent}%",
                    progressPercent = s.verificationPercent,
                    isPaused = false,
                    isIndeterminate = false,
                    notificationsEnabled = notificationsEnabled
                )
            }
            AiInstallStatus.RECONSTRUCTING_MODEL -> {
                notificationManager.showAiDownloadProgress(
                    title = "Installing VEYRA AI",
                    detailLine = "Reconstructing GGUF model • ${s.reconstructionPercent}%",
                    progressPercent = s.reconstructionPercent,
                    isPaused = false,
                    isIndeterminate = false,
                    notificationsEnabled = notificationsEnabled
                )
            }
            AiInstallStatus.INSTALLING -> {
                notificationManager.showAiDownloadProgress(
                    title = "Installing VEYRA AI",
                    detailLine = "Finalizing verified model files…",
                    progressPercent = 100,
                    isPaused = false,
                    isIndeterminate = true,
                    notificationsEnabled = notificationsEnabled
                )
            }
            else -> Unit
        }
    }

    private fun refreshServiceSummary() {
        val s = _uiState.value
        if (s.status.isBusy) {
            _serviceSummary.value = DownloadServiceSummary(
                activeCount = 1,
                queuedCount = 0,
                primaryFileName = when (s.status) {
                    AiInstallStatus.VERIFYING_FILES -> "Verifying VEYRA AI"
                    AiInstallStatus.RECONSTRUCTING_MODEL -> "Reconstructing VEYRA AI"
                    AiInstallStatus.INSTALLING -> "Installing VEYRA AI"
                    else -> "VEYRA AI (Gemma 4 E2B)"
                },
                primaryPercent = max(0, s.overallProgressPercent)
            )
        } else {
            _serviceSummary.value = DownloadServiceSummary()
        }
    }

    private fun buildInsufficientStorageMessage(storage: AiStorageSummary): String {
        return "Insufficient storage for VEYRA AI. Need ${DownloadFormatter.formatBytes(storage.peakRequiredFreeBytes)} free " +
            "(including temporary GGUF reconstruction), available ${DownloadFormatter.formatBytes(storage.availableDeviceBytes)}, " +
            "short by ${DownloadFormatter.formatBytes(storage.missingBytes)}."
    }

    companion object {
        @Volatile
        private var instance: AiModelDownloadManager? = null

        fun getInstance(context: Context): AiModelDownloadManager {
            return instance ?: synchronized(this) {
                instance ?: run {
                    val appContext = context.applicationContext
                    val downloadRepo = runCatching { DownloadManagerRepository.getInstance(appContext) }.getOrNull()
                    val engine = downloadRepo?.engineForSubsystems() ?: DownloadEngine(
                        storageManager = DownloadStorageManager(appContext),
                        networkChecker = AndroidNetworkPolicyChecker(appContext)
                    )
                    AiModelDownloadManager(
                        context = appContext,
                        downloadEngine = engine
                    ).also { instance = it }
                }
            }
        }
    }
}
