package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.ai.download.AiAssetDownloadState
import com.example.ai.download.AiAssetId
import com.example.ai.download.AiAssetTransferStatus
import com.example.ai.download.AiDownloadUiState
import com.example.ai.download.AiInstallStatus
import com.example.ai.download.AiModelDownloadManager
import com.example.ai.download.AiModelReleaseManifestSpec
import com.example.ai.download.AiModelReleaseRepository
import com.example.ai.download.AiModelStorageAndVerifier
import com.example.ai.download.AiReleaseAssetSpec
import com.example.ai.download.AiStorageSummary
import com.example.ai.download.VeyraAiReleaseCatalog
import com.example.ai.nativebridge.LlamaNativeBridge
import com.example.ai.nativebridge.TokenStreamCallback
import com.example.ai.runtime.CompatibilityLevel
import com.example.ai.runtime.DeviceCapabilityReport
import com.example.ai.runtime.GemmaRuntimeManager
import com.example.ai.runtime.GenerationState
import com.example.ai.runtime.ModelLoadState
import com.example.ai.runtime.VeyraModelReleaseManifest
import com.example.ai.ui.AiDownloadCenterScreen
import com.example.downloads.DownloadEngine
import com.example.downloads.DownloadNotificationManager
import com.example.downloads.DownloadStorageManager
import com.example.downloads.NetworkPolicyChecker
import com.example.settings.BrowserPreferences
import com.example.ui.theme.VeyraBrowserTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-port")
class VeyraAiDownloadCenterTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var testServer: LocalRangeHttpServer
    private lateinit var runtimeManager: GemmaRuntimeManager
    private lateinit var fakeBridge: TrackingFakeLlamaBridge

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        context = ApplicationProvider.getApplicationContext()
        File(context.filesDir, AiModelStorageAndVerifier.ROOT_DIR_NAME).deleteRecursively()
        File(context.filesDir, "veyra_ai_diag").deleteRecursively()
        context.getSharedPreferences("veyra_local_ai_prefs", Context.MODE_PRIVATE).edit().clear().commit()

        fakeBridge = TrackingFakeLlamaBridge()
        runtimeManager = GemmaRuntimeManager(
            context = context,
            bridge = fakeBridge,
            capabilityProvider = { highRamReport() },
            inferenceDispatcher = Dispatchers.IO,
            ioDispatcher = Dispatchers.IO,
            mainDispatcher = Dispatchers.Main.immediate
        )
        testServer = LocalRangeHttpServer()
        testServer.start()
    }

    @After
    fun tearDown() {
        testServer.stop()
        runtimeManager.release()
        File(context.filesDir, AiModelStorageAndVerifier.ROOT_DIR_NAME).deleteRecursively()
        Dispatchers.resetMain()
    }

    private fun highRamReport() = DeviceCapabilityReport(
        supportedAbis = listOf("arm64-v8a"),
        isArm64 = true,
        physicalRamBytes = 12L * 1024 * 1024 * 1024,
        availableRamBytes = 6L * 1024 * 1024 * 1024,
        isLowMemorySystemState = false,
        ramSourceLabel = "test",
        freeAppStorageBytes = 32L * 1024 * 1024 * 1024,
        recommendedThreads = 4,
        defaultContextTokens = 2048,
        level = CompatibilityLevel.SUPPORTED,
        summaryMessage = "Supported test device"
    )

    private val alwaysConnectedWifi = object : NetworkPolicyChecker {
        override fun isConnected(): Boolean = true
        override fun isUnmeteredWifi(): Boolean = true
        override fun isPowerSaveMode(): Boolean = false
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }

    private fun buildTestPayloads(): Triple<ByteArray, ByteArray, ByteArray> {
        val part00 = ByteArray(16 * 1024) { idx -> ((idx * 7 + 3) and 0xFF).toByte() }.apply {
            this[0] = 'G'.code.toByte()
            this[1] = 'G'.code.toByte()
            this[2] = 'U'.code.toByte()
            this[3] = 'F'.code.toByte()
            this[4] = 3
            this[5] = 0
            this[6] = 0
            this[7] = 0
        }
        val part01 = ByteArray(12 * 1024) { idx -> ((idx * 13 + 11) and 0xFF).toByte() }
        val mmproj = ByteArray(10 * 1024) { idx -> ((idx * 5 + 9) and 0xFF).toByte() }.apply {
            this[0] = 'G'.code.toByte()
            this[1] = 'G'.code.toByte()
            this[2] = 'U'.code.toByte()
            this[3] = 'F'.code.toByte()
            this[4] = 3
            this[5] = 0
            this[6] = 0
            this[7] = 0
        }
        return Triple(part00, part01, mmproj)
    }

    private fun buildLoopbackSpec(
        part00: ByteArray,
        part01: ByteArray,
        mmproj: ByteArray,
        corruptPart01Sha: Boolean = false
    ): AiModelReleaseManifestSpec {
        val fullModel = part00 + part01
        val baseUrl = testServer.baseUrl()
        return AiModelReleaseManifestSpec(
            modelDisplayName = "Google Gemma 4 E2B Instruct",
            quantizationLabel = "QAT Q4_0 GGUF + Vision Projector",
            releaseTag = VeyraAiReleaseCatalog.RELEASE_TAG,
            releasePageUrl = VeyraAiReleaseCatalog.RELEASE_PAGE_URL,
            releaseApiUrl = "$baseUrl/api/release",
            reconstructedModelFileName = "test-${VeyraModelReleaseManifest.BASE_MODEL_FILENAME}",
            reconstructedModelSizeBytes = fullModel.size.toLong(),
            reconstructedModelSha256 = sha256Hex(fullModel),
            safetyHeadroomBytes = 1024L,
            assets = listOf(
                AiReleaseAssetSpec(
                    id = AiAssetId.PART_00,
                    fileName = VeyraModelReleaseManifest.PART_00_FILENAME,
                    roleLabel = "Base Model Split Part 1 of 2",
                    expectedSizeBytes = part00.size.toLong(),
                    expectedSha256 = sha256Hex(part00),
                    fallbackUrl = "$baseUrl/assets/${VeyraModelReleaseManifest.PART_00_FILENAME}",
                    isGgufBinary = false
                ),
                AiReleaseAssetSpec(
                    id = AiAssetId.PART_01,
                    fileName = VeyraModelReleaseManifest.PART_01_FILENAME,
                    roleLabel = "Base Model Split Part 2 of 2",
                    expectedSizeBytes = part01.size.toLong(),
                    expectedSha256 = if (corruptPart01Sha) "0".repeat(64) else sha256Hex(part01),
                    fallbackUrl = "$baseUrl/assets/${VeyraModelReleaseManifest.PART_01_FILENAME}",
                    isGgufBinary = false
                ),
                AiReleaseAssetSpec(
                    id = AiAssetId.MMPROJ,
                    fileName = VeyraModelReleaseManifest.MMPROJ_FILENAME,
                    roleLabel = "Multimodal Vision Projector (Stage Ready)",
                    expectedSizeBytes = mmproj.size.toLong(),
                    expectedSha256 = sha256Hex(mmproj),
                    fallbackUrl = "$baseUrl/assets/${VeyraModelReleaseManifest.MMPROJ_FILENAME}",
                    isGgufBinary = true
                )
            ),
            requireGgufMagic = true,
            allowLoopbackHttp = true
        )
    }

    private fun createManager(
        spec: AiModelReleaseManifestSpec,
        availableBytes: Long = 10L * 1024 * 1024 * 1024
    ): AiModelDownloadManager {
        val okHttp = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .build()
        val downloadEngine = DownloadEngine(
            storageManager = DownloadStorageManager(context),
            networkChecker = alwaysConnectedWifi,
            okHttpClient = okHttp,
            ioDispatcher = Dispatchers.IO,
            minBytesForSegmented = Long.MAX_VALUE
        )
        val storageAndVerifier = AiModelStorageAndVerifier(
            context = context,
            spec = spec,
            availableBytesProvider = { availableBytes }
        )
        val releaseRepo = AiModelReleaseRepository(
            okHttpClient = okHttp,
            spec = spec,
            ioDispatcher = Dispatchers.IO
        )
        return AiModelDownloadManager(
            context = context,
            spec = spec,
            downloadEngine = downloadEngine,
            storageAndVerifier = storageAndVerifier,
            releaseRepository = releaseRepo,
            notificationManager = DownloadNotificationManager(context),
            gemmaRuntimeManager = runtimeManager,
            preferencesProvider = { BrowserPreferences(autoRetryDownloads = false, downloadNotificationsEnabled = false, downloadCompletionNotificationsEnabled = false) },
            enableForegroundService = false,
            ioDispatcher = Dispatchers.IO,
            mainDispatcher = Dispatchers.Main.immediate
        )
    }

    private suspend fun waitUntil(timeoutMs: Long = 8_000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (predicate()) return
            kotlinx.coroutines.delay(25)
        }
        throw AssertionError("Timed out after ${timeoutMs}ms waiting for condition")
    }

    @Test
    fun productionCatalog_matchesExactPublishedReleaseSizesAndSha256() {
        val spec = VeyraAiReleaseCatalog.PRODUCTION_RELEASE_SPEC
        assertEquals("veyra-ai-gemma4-e2b-v1", spec.releaseTag)
        assertEquals(3, spec.assets.size)
        assertEquals(
            1_887_436_800L + 1_462_079_456L + 986_833_664L,
            spec.totalDownloadBytes
        )
        assertEquals(
            "fa401b55b07ee70a54c6dae3903c783a6e65064312529ea57175cb5f8dec6634",
            spec.reconstructedModelSha256
        )
        assertEquals(
            "https://github.com/AuraCommunityActOfficial/VEYRA-Browser-Android/releases/download/veyra-ai-gemma4-e2b-v1/gemma-4-E2B_q4_0-it.part-00",
            spec.assetFor(AiAssetId.PART_00).fallbackUrl
        )
        assertEquals(
            "https://github.com/AuraCommunityActOfficial/VEYRA-Browser-Android/releases/download/veyra-ai-gemma4-e2b-v1/gemma-4-E2B_q4_0-it.part-01",
            spec.assetFor(AiAssetId.PART_01).fallbackUrl
        )
        assertEquals(
            "https://github.com/AuraCommunityActOfficial/VEYRA-Browser-Android/releases/download/veyra-ai-gemma4-e2b-v1/gemma-4-E2B-it-mmproj.gguf",
            spec.assetFor(AiAssetId.MMPROJ).fallbackUrl
        )
    }

    @Test
    fun releaseRepository_validatesTagSizesUrlsAndFallsBackOnApiFailure() = runBlocking {
        val prodRepo = AiModelReleaseRepository(OkHttpClient(), VeyraAiReleaseCatalog.PRODUCTION_RELEASE_SPEC)

        val validJson = """
            {
              "tag_name": "veyra-ai-gemma4-e2b-v1",
              "assets": [
                {"name": "source.zip", "size": 123, "browser_download_url": "https://github.com/source.zip"},
                {"name": "gemma-4-E2B_q4_0-it.part-00", "size": 1887436800, "browser_download_url": "https://github.com/AuraCommunityActOfficial/VEYRA-Browser-Android/releases/download/veyra-ai-gemma4-e2b-v1/gemma-4-E2B_q4_0-it.part-00"},
                {"name": "gemma-4-E2B_q4_0-it.part-01", "size": 1462079456, "browser_download_url": "https://github.com/AuraCommunityActOfficial/VEYRA-Browser-Android/releases/download/veyra-ai-gemma4-e2b-v1/gemma-4-E2B_q4_0-it.part-01"},
                {"name": "gemma-4-E2B-it-mmproj.gguf", "size": 986833664, "browser_download_url": "https://github.com/AuraCommunityActOfficial/VEYRA-Browser-Android/releases/download/veyra-ai-gemma4-e2b-v1/gemma-4-E2B-it-mmproj.gguf"}
              ]
            }
        """.trimIndent()
        val parsed = prodRepo.validateMetadataJson(validJson)
        assertTrue(parsed.isSuccess)
        assertFalse(parsed.getOrThrow().usedFallbackUrls)

        // Reject wrong tag
        assertTrue(prodRepo.validateMetadataJson(validJson.replace("veyra-ai-gemma4-e2b-v1", "wrong-tag")).isFailure)
        // Reject tampered asset size
        assertTrue(prodRepo.validateMetadataJson(validJson.replace("1887436800", "999")).isFailure)
        // Reject untrusted non-GitHub URL
        assertTrue(prodRepo.validateMetadataJson(validJson.replace("https://github.com", "https://evil.example.com")).isFailure)

        // API HTTP 503 -> clean fallback to explicit verified asset URLs
        testServer.apiStatusCode = 503
        val (p0, p1, mm) = buildTestPayloads()
        val fallbackRepo = AiModelReleaseRepository(OkHttpClient(), buildLoopbackSpec(p0, p1, mm))
        val fallbackResult = fallbackRepo.resolveRelease()
        assertTrue(fallbackResult.isSuccess)
        assertTrue(fallbackResult.getOrThrow().usedFallbackUrls)
    }

    @Test
    fun oneClickInstall_downloadsVerifiesReconstructsCleansStagingAndRegistersWithoutLoadingRam() = runBlocking {
        val (part00, part01, mmproj) = buildTestPayloads()
        testServer.registerRelease(part00, part01, mmproj)
        val spec = buildLoopbackSpec(part00, part01, mmproj)
        val manager = createManager(spec)

        assertTrue(manager.startOrResumeInstall())
        waitUntil { manager.uiState.value.status == AiInstallStatus.AI_READY }

        val state = manager.uiState.value
        assertEquals("VEYRA AI READY", state.status.label)
        assertEquals(spec.totalDownloadBytes, state.totalDownloadedBytes)
        assertTrue(state.assets.all { it.status == AiAssetTransferStatus.VERIFIED })

        val storage = AiModelStorageAndVerifier(context, spec)
        val installedModel = storage.installedModelFile()
        val installedMmproj = storage.installedMmprojFile()
        assertTrue(installedModel.exists())
        assertTrue(installedMmproj.exists())
        assertTrue(installedModel.readBytes().contentEquals(part00 + part01))
        assertTrue(installedMmproj.readBytes().contentEquals(mmproj))

        // Split parts must be removed after verified atomic install
        assertFalse(storage.stagedAssetFile(AiAssetId.PART_00).exists())
        assertFalse(storage.stagedAssetFile(AiAssetId.PART_01).exists())
        assertFalse(storage.stagedAssetFile(AiAssetId.MMPROJ).exists())

        // CRITICAL: Model is registered as available WITHOUT auto-loading weights into RAM
        assertEquals(0, fakeBridge.loadModelCallCount.get())
        val runtimeState = runtimeManager.uiState.value
        assertEquals(installedModel.absolutePath, runtimeState.selectedModelPath)
        assertEquals(installedMmproj.absolutePath, runtimeState.visionProjectorPath)
        assertTrue(runtimeState.isInstalledFromDownloadCenter)
        assertTrue(runtimeState.modelState is ModelLoadState.Unloaded)

        // Now Phase 1/2 user action loads and runs inference on the newly installed GGUF seamlessly
        assertTrue(runtimeManager.loadSavedModelIfPresent())
        waitUntil { runtimeManager.uiState.value.modelState is ModelLoadState.Ready }
        assertEquals(1, fakeBridge.loadModelCallCount.get())

        runtimeManager.generateText("Explain VEYRA")
        waitUntil { runtimeManager.uiState.value.generationState is GenerationState.Completed }
        val gen = runtimeManager.uiState.value.generationState as GenerationState.Completed
        assertEquals("Hello from Gemma 4!", gen.outputText)
    }

    @Test
    fun pauseResumeAndRestartRecovery_preservesPartialBytesAndResumesViaHttpRange() = runBlocking {
        val (part00, part01, mmproj) = buildTestPayloads()
        testServer.registerRelease(part00, part01, mmproj)
        testServer.throttlePerChunkMs = 30L
        testServer.chunkBytes = 1024

        val spec = buildLoopbackSpec(part00, part01, mmproj)
        val manager1 = createManager(spec)

        manager1.startOrResumeInstall()
        waitUntil {
            manager1.uiState.value.status == AiInstallStatus.DOWNLOADING &&
                manager1.uiState.value.totalDownloadedBytes >= 2048L
        }

        manager1.pauseDownload()
        waitUntil { manager1.uiState.value.status == AiInstallStatus.PAUSED }

        val pausedBytes = manager1.uiState.value.totalDownloadedBytes
        assertTrue("Expected partial bytes saved on disk", pausedBytes in 1024L until spec.totalDownloadBytes)

        // Simulate full app restart by instantiating a brand-new AiModelDownloadManager
        testServer.throttlePerChunkMs = 0L
        val manager2 = createManager(spec)
        assertEquals(AiInstallStatus.PAUSED, manager2.uiState.value.status)
        assertEquals(pausedBytes, manager2.uiState.value.totalDownloadedBytes)

        // Resume using real HTTP 206 Range request
        manager2.resumeDownload()
        waitUntil { manager2.uiState.value.status == AiInstallStatus.AI_READY }

        assertTrue(testServer.observedRangeHeaders.any { it.startsWith("bytes=") })
        val installedModel = AiModelStorageAndVerifier(context, spec).installedModelFile()
        assertTrue(installedModel.readBytes().contentEquals(part00 + part01))
    }

    @Test
    fun networkDropAndRetry_recoversAndCompletesFromPartialFiles() = runBlocking {
        val (part00, part01, mmproj) = buildTestPayloads()
        testServer.registerRelease(part00, part01, mmproj)
        // Truncate first request after 4 KB to simulate network interruption
        testServer.dropAfterBytesOnce.set(4096)

        val spec = buildLoopbackSpec(part00, part01, mmproj)
        val manager = createManager(spec)

        manager.startOrResumeInstall()
        waitUntil { manager.uiState.value.status == AiInstallStatus.DOWNLOAD_FAILED }

        val savedOnDisk = manager.uiState.value.totalDownloadedBytes
        assertTrue(savedOnDisk > 0L)

        manager.retryFailed()
        waitUntil { manager.uiState.value.status == AiInstallStatus.AI_READY }
        assertEquals(spec.totalDownloadBytes, manager.uiState.value.totalDownloadedBytes)
    }

    @Test
    fun corruptedChecksum_rejectsInstallationAndMarksModelCorrupted() = runBlocking {
        val (part00, part01, mmproj) = buildTestPayloads()
        testServer.registerRelease(part00, part01, mmproj)
        val badSpec = buildLoopbackSpec(part00, part01, mmproj, corruptPart01Sha = true)
        val manager = createManager(badSpec)

        manager.startOrResumeInstall()
        waitUntil { manager.uiState.value.status == AiInstallStatus.MODEL_CORRUPTED }

        val storage = AiModelStorageAndVerifier(context, badSpec)
        assertFalse(storage.installedModelFile().exists())
        assertFalse(storage.stagedAssetFile(AiAssetId.PART_01).exists())
        assertNull(runtimeManager.uiState.value.selectedModelPath)
    }

    @Test
    fun insufficientStorage_blocksDownloadBeforeNetworkRequestsAndReportsExactDeficit() = runBlocking {
        val (part00, part01, mmproj) = buildTestPayloads()
        testServer.registerRelease(part00, part01, mmproj)
        val spec = buildLoopbackSpec(part00, part01, mmproj)
        // Available is smaller than (download + reconstruction + headroom)
        val lowFreeBytes = 20_000L
        val manager = createManager(spec, availableBytes = lowFreeBytes)

        manager.startOrResumeInstall()
        waitUntil { manager.uiState.value.status == AiInstallStatus.INSUFFICIENT_STORAGE }

        assertEquals(0, testServer.assetRequestCount.get())
        val summary = manager.uiState.value.storageSummary
        assertFalse(summary.hasSufficientStorage)
        assertTrue(summary.missingBytes > 0L)
        assertEquals(lowFreeBytes, summary.availableDeviceBytes)
    }

    @Test
    fun deleteDownloadedAiFiles_removesModelUpdatesRuntimeAndResetsStatus() = runBlocking {
        val (part00, part01, mmproj) = buildTestPayloads()
        testServer.registerRelease(part00, part01, mmproj)
        val spec = buildLoopbackSpec(part00, part01, mmproj)
        val manager = createManager(spec)

        manager.startOrResumeInstall()
        waitUntil { manager.uiState.value.status == AiInstallStatus.AI_READY }
        assertNotNull(runtimeManager.uiState.value.selectedModelPath)

        manager.deleteDownloadedAiFiles()
        waitUntil { manager.uiState.value.status == AiInstallStatus.AI_NOT_INSTALLED }

        val storage = AiModelStorageAndVerifier(context, spec)
        assertFalse(storage.rootDir().exists() && storage.installedModelFile().exists())
        assertNull(runtimeManager.uiState.value.selectedModelPath)
        assertFalse(runtimeManager.uiState.value.isInstalledFromDownloadCenter)
    }

    @Test
    fun uiScreen_notInstalled_showsOnlyDownloadAndStorageAndPrimaryCta() {
        var clickedInstall = false
        composeRule.setContent {
            VeyraBrowserTheme {
                AiDownloadCenterScreen(
                    uiState = AiDownloadUiState(),
                    onRefreshStatus = {},
                    onDownloadAndInstall = { clickedInstall = true },
                    onPause = {},
                    onResume = {},
                    onCancel = {},
                    onRetryFailed = {},
                    onDeleteFiles = {},
                    onOpenAiAssistant = {},
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Download & Storage").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_dc_bytes_summary").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_dc_overall_percent").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_dc_overall_progress").assertIsDisplayed()
        composeRule.onNodeWithText("Total Download Size").assertIsDisplayed()
        composeRule.onNodeWithText("Available Device Storage").assertIsDisplayed()
        composeRule.onNodeWithText("Required Free Space (incl. GGUF assembly)").assertIsDisplayed()
        composeRule.onNodeWithText("DOWNLOAD & INSTALL").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_dc_primary_download_button").assertIsDisplayed().performClick()
        assertTrue(clickedInstall)

        // Ensure removed branding, asset cards, and technical explanations do not appear
        composeRule.onNodeWithText("AI Not Installed").assertDoesNotExist()
        composeRule.onNodeWithText("Google Gemma 4 E2B Instruct").assertDoesNotExist()
        composeRule.onNodeWithText("MODEL PACKAGE ASSETS (3)").assertDoesNotExist()
        composeRule.onNodeWithTag("ai_dc_asset_part_00").assertDoesNotExist()
        composeRule.onNodeWithTag("ai_dc_asset_part_01").assertDoesNotExist()
        composeRule.onNodeWithTag("ai_dc_asset_mmproj").assertDoesNotExist()
    }

    @Test
    fun uiScreen_aiReady_showsCompletionAndOpenAssistantCta() {
        var openedAssistant = false
        val readyState = AiDownloadUiState(
            status = AiInstallStatus.AI_READY,
            totalDownloadBytes = VeyraAiReleaseCatalog.PRODUCTION_RELEASE_SPEC.totalDownloadBytes,
            totalDownloadedBytes = VeyraAiReleaseCatalog.PRODUCTION_RELEASE_SPEC.totalDownloadBytes,
            installedModelPath = "/data/user/0/com.veyra.aurastudio/files/veyra_ai/gemma-4-E2B_q4_0-it.gguf",
            assets = VeyraAiReleaseCatalog.PRODUCTION_RELEASE_SPEC.assets.map { spec ->
                AiAssetDownloadState(
                    id = spec.id,
                    fileName = spec.fileName,
                    roleLabel = spec.roleLabel,
                    downloadedBytes = spec.expectedSizeBytes,
                    totalBytes = spec.expectedSizeBytes,
                    status = AiAssetTransferStatus.VERIFIED
                )
            },
            storageSummary = AiStorageSummary(
                totalDownloadBytes = VeyraAiReleaseCatalog.PRODUCTION_RELEASE_SPEC.totalDownloadBytes,
                alreadyOnDiskBytes = VeyraAiReleaseCatalog.PRODUCTION_RELEASE_SPEC.totalDownloadBytes,
                remainingDownloadBytes = 0L,
                reconstructionWorkspaceBytes = 0L,
                safetyHeadroomBytes = 0L,
                peakRequiredFreeBytes = 0L,
                availableDeviceBytes = 20L * 1024 * 1024 * 1024,
                hasSufficientStorage = true
            )
        )

        composeRule.setContent {
            VeyraBrowserTheme {
                AiDownloadCenterScreen(
                    uiState = readyState,
                    onRefreshStatus = {},
                    onDownloadAndInstall = {},
                    onPause = {},
                    onResume = {},
                    onCancel = {},
                    onRetryFailed = {},
                    onDeleteFiles = {},
                    onOpenAiAssistant = { openedAssistant = true },
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Download & Storage").assertIsDisplayed()
        composeRule.onNodeWithText("Installation complete").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_dc_open_assistant_button").assertIsDisplayed().performClick()
        assertTrue(openedAssistant)
    }

    @Test
    fun uiScreen_insufficientStorage_showsErrorAndCheckStorageRetryCta() {
        var retried = false
        val lowStorageState = AiDownloadUiState(
            status = AiInstallStatus.INSUFFICIENT_STORAGE,
            stageDetailMessage = "Insufficient storage for VEYRA AI.",
            errorMessage = "Insufficient storage for VEYRA AI.",
            storageSummary = AiStorageSummary(
                totalDownloadBytes = VeyraAiReleaseCatalog.PRODUCTION_RELEASE_SPEC.totalDownloadBytes,
                alreadyOnDiskBytes = 0L,
                remainingDownloadBytes = VeyraAiReleaseCatalog.PRODUCTION_RELEASE_SPEC.totalDownloadBytes,
                reconstructionWorkspaceBytes = 3_349_516_256L,
                safetyHeadroomBytes = 536_870_912L,
                peakRequiredFreeBytes = 8_222_737_088L,
                availableDeviceBytes = 1_500_000_000L,
                hasSufficientStorage = false
            )
        )
        composeRule.setContent {
            VeyraBrowserTheme {
                AiDownloadCenterScreen(
                    uiState = lowStorageState,
                    onRefreshStatus = {},
                    onDownloadAndInstall = {},
                    onPause = {},
                    onResume = {},
                    onCancel = {},
                    onRetryFailed = { retried = true },
                    onDeleteFiles = {},
                    onOpenAiAssistant = {},
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Not enough free storage available.").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_dc_retry_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Check Storage & Retry").assertIsDisplayed()
        assertTrue(retried)
    }

    @Test
    fun cancelDownload_deletesPartialFilesAndResetsToNotInstalled() = runBlocking {
        val (part00, part01, mmproj) = buildTestPayloads()
        testServer.registerRelease(part00, part01, mmproj)
        testServer.throttlePerChunkMs = 30L
        testServer.chunkBytes = 1024

        val spec = buildLoopbackSpec(part00, part01, mmproj)
        val manager = createManager(spec)

        manager.startOrResumeInstall()
        waitUntil {
            manager.uiState.value.status == AiInstallStatus.DOWNLOADING &&
                manager.uiState.value.totalDownloadedBytes >= 2048L
        }

        manager.cancelDownload()
        waitUntil { manager.uiState.value.status == AiInstallStatus.AI_NOT_INSTALLED }

        val storage = AiModelStorageAndVerifier(context, spec)
        assertFalse(storage.stagedAssetFile(AiAssetId.PART_00).exists())
        assertFalse(storage.stagedAssetFile(AiAssetId.PART_01).exists())
        assertFalse(storage.stagedAssetFile(AiAssetId.MMPROJ).exists())
        assertEquals(0L, manager.uiState.value.totalDownloadedBytes)
    }

    /**
     * Minimal HTTP/1.1 Range-capable server backed by ServerSocket for deterministic JVM tests
     * with the real OkHttpClient + DownloadEngine.
     */
    private class LocalRangeHttpServer {
        private var serverSocket: ServerSocket? = null
        private val running = AtomicBoolean(false)
        private val routes = mutableMapOf<String, ByteArray>()
        private var apiJson: String = "{}"

        @Volatile
        var apiStatusCode: Int = 200

        @Volatile
        var throttlePerChunkMs: Long = 0L

        @Volatile
        var chunkBytes: Int = 8192

        val dropAfterBytesOnce = AtomicInteger(-1)
        val assetRequestCount = AtomicInteger(0)
        val observedRangeHeaders = CopyOnWriteArrayList<String>()

        fun baseUrl(): String = "http://127.0.0.1:${serverSocket?.localPort}"

        fun registerRelease(part00: ByteArray, part01: ByteArray, mmproj: ByteArray) {
            routes["/assets/${VeyraModelReleaseManifest.PART_00_FILENAME}"] = part00
            routes["/assets/${VeyraModelReleaseManifest.PART_01_FILENAME}"] = part01
            routes["/assets/${VeyraModelReleaseManifest.MMPROJ_FILENAME}"] = mmproj

            val base = baseUrl()
            apiJson = """
                {
                  "tag_name": "${VeyraAiReleaseCatalog.RELEASE_TAG}",
                  "assets": [
                    {"name": "${VeyraModelReleaseManifest.PART_00_FILENAME}", "size": ${part00.size}, "browser_download_url": "$base/assets/${VeyraModelReleaseManifest.PART_00_FILENAME}"},
                    {"name": "${VeyraModelReleaseManifest.PART_01_FILENAME}", "size": ${part01.size}, "browser_download_url": "$base/assets/${VeyraModelReleaseManifest.PART_01_FILENAME}"},
                    {"name": "${VeyraModelReleaseManifest.MMPROJ_FILENAME}", "size": ${mmproj.size}, "browser_download_url": "$base/assets/${VeyraModelReleaseManifest.MMPROJ_FILENAME}"}
                  ]
                }
            """.trimIndent()
        }

        fun start() {
            val ss = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
            serverSocket = ss
            running.set(true)
            Thread({
                while (running.get()) {
                    val client = runCatching { ss.accept() }.getOrNull() ?: break
                    Thread { handleClient(client) }.apply { isDaemon = true }.start()
                }
            }, "VeyraTestHttpServer").apply { isDaemon = true }.start()
        }

        fun stop() {
            running.set(false)
            runCatching { serverSocket?.close() }
        }

        private fun handleClient(socket: Socket) {
            socket.use { sock ->
                val input = BufferedInputStream(sock.getInputStream())
                val output = BufferedOutputStream(sock.getOutputStream())
                val requestLine = readLine(input) ?: return
                val parts = requestLine.split(" ")
                if (parts.size < 2) return
                val method = parts[0].uppercase()
                val path = parts[1]

                val headers = mutableMapOf<String, String>()
                while (true) {
                    val line = readLine(input) ?: break
                    if (line.isEmpty()) break
                    val idx = line.indexOf(':')
                    if (idx > 0) {
                        headers[line.substring(0, idx).trim().lowercase()] =
                            line.substring(idx + 1).trim()
                    }
                }

                if (path == "/api/release") {
                    val body = if (apiStatusCode == 200) apiJson.toByteArray() else "Error".toByteArray()
                    val header = buildString {
                        append("HTTP/1.1 $apiStatusCode OK\r\n")
                        append("Content-Type: application/json\r\n")
                        append("Content-Length: ${body.size}\r\n")
                        append("Connection: close\r\n\r\n")
                    }.toByteArray()
                    output.write(header)
                    if (method != "HEAD") output.write(body)
                    output.flush()
                    return
                }

                val payload = routes[path]
                if (payload == null) {
                    output.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                    output.flush()
                    return
                }

                assetRequestCount.incrementAndGet()
                val rangeHeader = headers["range"]
                var start = 0
                var is206 = false
                if (!rangeHeader.isNullOrBlank() && rangeHeader.startsWith("bytes=")) {
                    observedRangeHeaders.add(rangeHeader)
                    val offset = rangeHeader.removePrefix("bytes=").substringBefore('-').toIntOrNull()
                    if (offset != null && offset in 0 until payload.size) {
                        start = offset
                        is206 = true
                    } else if (offset != null && offset >= payload.size) {
                        output.write("HTTP/1.1 416 Range Not Satisfiable\r\nContent-Range: bytes */${payload.size}\r\nConnection: close\r\n\r\n".toByteArray())
                        output.flush()
                        return
                    }
                }

                val length = payload.size - start
                val respHeader = buildString {
                    if (is206) {
                        append("HTTP/1.1 206 Partial Content\r\n")
                        append("Content-Range: bytes $start-${payload.size - 1}/${payload.size}\r\n")
                    } else {
                        append("HTTP/1.1 200 OK\r\n")
                    }
                    append("Accept-Ranges: bytes\r\n")
                    append("ETag: \"v1-${payload.size}\"\r\n")
                    append("Content-Type: application/octet-stream\r\n")
                    append("Content-Length: $length\r\n")
                    append("Connection: close\r\n\r\n")
                }.toByteArray()

                output.write(respHeader)
                output.flush()

                if (method == "HEAD") return

                val dropLimit = dropAfterBytesOnce.getAndSet(-1)
                var pos = start
                var sent = 0
                while (pos < payload.size) {
                    val step = minOf(chunkBytes, payload.size - pos)
                    if (dropLimit in 0 until sent + step) {
                        val partial = (dropLimit - sent).coerceAtLeast(0)
                        if (partial > 0) output.write(payload, pos, partial)
                        output.flush()
                        return
                    }
                    output.write(payload, pos, step)
                    output.flush()
                    pos += step
                    sent += step
                    val sleepMs = throttlePerChunkMs
                    if (sleepMs > 0) Thread.sleep(sleepMs)
                }
            }
        }

        private fun readLine(input: BufferedInputStream): String? {
            val sb = StringBuilder()
            while (true) {
                val b = input.read()
                if (b == -1) return if (sb.isEmpty()) null else sb.toString()
                if (b == '\n'.code) {
                    if (sb.isNotEmpty() && sb.last() == '\r') sb.deleteCharAt(sb.length - 1)
                    return sb.toString()
                }
                sb.append(b.toChar())
            }
        }
    }

    private class TrackingFakeLlamaBridge : LlamaNativeBridge {
        override val isLibraryLoaded: Boolean = true
        override val loadFailureReason: String? = null
        val loadModelCallCount = AtomicInteger(0)

        override fun initBackend(): Boolean = true
        override fun getRuntimeInfo(): String = "commit=04eb4c446d22b63449d5dc41c038987d4d8cc3a6 | arch=arm64-v8a"
        override fun getLastError(): String = ""
        override fun cancelGeneration() = Unit

        override fun loadModel(
            modelPath: String,
            nCtx: Int,
            nBatch: Int,
            nThreads: Int,
            useMmap: Boolean
        ): Long {
            loadModelCallCount.incrementAndGet()
            return 1001L
        }

        override fun getLoadedModelInfo(handle: Long): String =
            "architecture=gemma4\ndescription=Gemma 4 E2B\nparams=2300000000\nsize_bytes=3349516256\nn_ctx=2048\nn_threads=4"

        override fun generateText(
            handle: Long,
            systemPrompt: String,
            userPrompt: String,
            maxTokens: Int,
            temperature: Float,
            callback: TokenStreamCallback
        ): Int {
            callback.onTokenBytes("Hello from Gemma 4!".toByteArray(Charsets.UTF_8))
            callback.onGenerationStats(8, 5, 25L, 120L)
            return 0
        }

        override fun unloadModel(handle: Long) = Unit
    }
}
