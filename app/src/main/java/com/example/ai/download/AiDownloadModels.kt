package com.example.ai.download

import com.example.ai.runtime.VeyraModelReleaseManifest

enum class AiInstallStatus(val label: String) {
    AI_NOT_INSTALLED("AI Not Installed"),
    CHECKING_RELEASE("Checking Release"),
    PREPARING_DOWNLOAD("Preparing Download"),
    DOWNLOADING("Downloading"),
    PAUSED("Paused"),
    VERIFYING_FILES("Verifying Files"),
    RECONSTRUCTING_MODEL("Reconstructing Model"),
    INSTALLING("Installing"),
    AI_READY("VEYRA AI READY"),
    DOWNLOAD_FAILED("Download Failed"),
    INSUFFICIENT_STORAGE("Insufficient Storage"),
    MODEL_CORRUPTED("Model Corrupted");

    val isBusy: Boolean
        get() = this == CHECKING_RELEASE ||
            this == PREPARING_DOWNLOAD ||
            this == DOWNLOADING ||
            this == VERIFYING_FILES ||
            this == RECONSTRUCTING_MODEL ||
            this == INSTALLING
}

enum class AiAssetId {
    PART_00,
    PART_01,
    MMPROJ
}

enum class AiAssetTransferStatus(val label: String) {
    PENDING("Pending"),
    DOWNLOADING("Downloading"),
    PAUSED("Paused"),
    VERIFYING("Verifying SHA-256"),
    VERIFIED("Verified"),
    FAILED("Failed"),
    CORRUPTED("Corrupted");
}

data class AiReleaseAssetSpec(
    val id: AiAssetId,
    val fileName: String,
    val roleLabel: String,
    val expectedSizeBytes: Long,
    val expectedSha256: String,
    val fallbackUrl: String,
    val isGgufBinary: Boolean = false
)

data class AiModelReleaseManifestSpec(
    val modelDisplayName: String,
    val quantizationLabel: String,
    val releaseTag: String,
    val releasePageUrl: String,
    val releaseApiUrl: String,
    val reconstructedModelFileName: String,
    val reconstructedModelSizeBytes: Long,
    val reconstructedModelSha256: String,
    val safetyHeadroomBytes: Long,
    val assets: List<AiReleaseAssetSpec>,
    val requireGgufMagic: Boolean = true,
    val allowLoopbackHttp: Boolean = false
) {
    val totalDownloadBytes: Long
        get() = assets.sumOf { it.expectedSizeBytes }

    fun assetFor(id: AiAssetId): AiReleaseAssetSpec =
        assets.first { it.id == id }
}

object VeyraAiReleaseCatalog {
    const val RELEASE_TAG = "veyra-ai-gemma4-e2b-v1"
    const val RELEASE_PAGE_URL =
        "https://github.com/AuraCommunityActOfficial/VEYRA-Browser-Android/releases/tag/$RELEASE_TAG"
    const val RELEASE_API_URL =
        "https://api.github.com/repos/AuraCommunityActOfficial/VEYRA-Browser-Android/releases/tags/$RELEASE_TAG"

    const val PART_00_URL =
        "https://github.com/AuraCommunityActOfficial/VEYRA-Browser-Android/releases/download/$RELEASE_TAG/${VeyraModelReleaseManifest.PART_00_FILENAME}"
    const val PART_01_URL =
        "https://github.com/AuraCommunityActOfficial/VEYRA-Browser-Android/releases/download/$RELEASE_TAG/${VeyraModelReleaseManifest.PART_01_FILENAME}"
    const val MMPROJ_URL =
        "https://github.com/AuraCommunityActOfficial/VEYRA-Browser-Android/releases/download/$RELEASE_TAG/${VeyraModelReleaseManifest.MMPROJ_FILENAME}"

    val PRODUCTION_RELEASE_SPEC = AiModelReleaseManifestSpec(
        modelDisplayName = "Google Gemma 4 E2B Instruct",
        quantizationLabel = "QAT Q4_0 GGUF + Vision Projector",
        releaseTag = RELEASE_TAG,
        releasePageUrl = RELEASE_PAGE_URL,
        releaseApiUrl = RELEASE_API_URL,
        reconstructedModelFileName = VeyraModelReleaseManifest.BASE_MODEL_FILENAME,
        reconstructedModelSizeBytes = VeyraModelReleaseManifest.BASE_MODEL_SIZE_BYTES,
        reconstructedModelSha256 = VeyraModelReleaseManifest.BASE_MODEL_SHA256,
        safetyHeadroomBytes = 512L * 1024L * 1024L,
        assets = listOf(
            AiReleaseAssetSpec(
                id = AiAssetId.PART_00,
                fileName = VeyraModelReleaseManifest.PART_00_FILENAME,
                roleLabel = "Base Model Split Part 1 of 2",
                expectedSizeBytes = VeyraModelReleaseManifest.PART_00_SIZE_BYTES,
                expectedSha256 = VeyraModelReleaseManifest.PART_00_SHA256,
                fallbackUrl = PART_00_URL,
                isGgufBinary = false
            ),
            AiReleaseAssetSpec(
                id = AiAssetId.PART_01,
                fileName = VeyraModelReleaseManifest.PART_01_FILENAME,
                roleLabel = "Base Model Split Part 2 of 2",
                expectedSizeBytes = VeyraModelReleaseManifest.PART_01_SIZE_BYTES,
                expectedSha256 = VeyraModelReleaseManifest.PART_01_SHA256,
                fallbackUrl = PART_01_URL,
                isGgufBinary = false
            ),
            AiReleaseAssetSpec(
                id = AiAssetId.MMPROJ,
                fileName = VeyraModelReleaseManifest.MMPROJ_FILENAME,
                roleLabel = "Multimodal Vision Projector (Stage Ready)",
                expectedSizeBytes = VeyraModelReleaseManifest.MMPROJ_SIZE_BYTES,
                expectedSha256 = VeyraModelReleaseManifest.MMPROJ_SHA256,
                fallbackUrl = MMPROJ_URL,
                isGgufBinary = true
            )
        ),
        requireGgufMagic = true,
        allowLoopbackHttp = false
    )
}

data class AiAssetDownloadState(
    val id: AiAssetId,
    val fileName: String,
    val roleLabel: String,
    val downloadedBytes: Long,
    val totalBytes: Long,
    val status: AiAssetTransferStatus,
    val speedBytesPerSec: Long = 0L,
    val errorMessage: String? = null
) {
    val progressFraction: Float
        get() = if (totalBytes <= 0L) 0f else (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)

    val progressPercent: Int
        get() = (progressFraction * 100f).toInt().coerceIn(0, 100)
}

data class AiStorageSummary(
    val totalDownloadBytes: Long,
    val alreadyOnDiskBytes: Long,
    val remainingDownloadBytes: Long,
    val reconstructionWorkspaceBytes: Long,
    val safetyHeadroomBytes: Long,
    val peakRequiredFreeBytes: Long,
    val availableDeviceBytes: Long,
    val hasSufficientStorage: Boolean
) {
    val missingBytes: Long
        get() = (peakRequiredFreeBytes - availableDeviceBytes).coerceAtLeast(0L)
}

data class AiDownloadUiState(
    val status: AiInstallStatus = AiInstallStatus.AI_NOT_INSTALLED,
    val modelDisplayName: String = VeyraAiReleaseCatalog.PRODUCTION_RELEASE_SPEC.modelDisplayName,
    val quantizationLabel: String = VeyraAiReleaseCatalog.PRODUCTION_RELEASE_SPEC.quantizationLabel,
    val releaseTag: String = VeyraAiReleaseCatalog.RELEASE_TAG,
    val totalDownloadBytes: Long = VeyraAiReleaseCatalog.PRODUCTION_RELEASE_SPEC.totalDownloadBytes,
    val totalDownloadedBytes: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val etaSeconds: Long = -1L,
    val stageDetailMessage: String = "Download and install Google Gemma 4 E2B for 100% private offline AI inside VEYRA.",
    val errorMessage: String? = null,
    val verificationPercent: Int = 0,
    val reconstructionPercent: Int = 0,
    val assets: List<AiAssetDownloadState> = VeyraAiReleaseCatalog.PRODUCTION_RELEASE_SPEC.assets.map { spec ->
        AiAssetDownloadState(
            id = spec.id,
            fileName = spec.fileName,
            roleLabel = spec.roleLabel,
            downloadedBytes = 0L,
            totalBytes = spec.expectedSizeBytes,
            status = AiAssetTransferStatus.PENDING
        )
    },
    val storageSummary: AiStorageSummary = AiStorageSummary(
        totalDownloadBytes = VeyraAiReleaseCatalog.PRODUCTION_RELEASE_SPEC.totalDownloadBytes,
        alreadyOnDiskBytes = 0L,
        remainingDownloadBytes = VeyraAiReleaseCatalog.PRODUCTION_RELEASE_SPEC.totalDownloadBytes,
        reconstructionWorkspaceBytes = VeyraAiReleaseCatalog.PRODUCTION_RELEASE_SPEC.reconstructedModelSizeBytes,
        safetyHeadroomBytes = VeyraAiReleaseCatalog.PRODUCTION_RELEASE_SPEC.safetyHeadroomBytes,
        peakRequiredFreeBytes = VeyraAiReleaseCatalog.PRODUCTION_RELEASE_SPEC.totalDownloadBytes +
            VeyraAiReleaseCatalog.PRODUCTION_RELEASE_SPEC.reconstructedModelSizeBytes +
            VeyraAiReleaseCatalog.PRODUCTION_RELEASE_SPEC.safetyHeadroomBytes,
        availableDeviceBytes = 0L,
        hasSufficientStorage = true
    ),
    val installedModelPath: String? = null,
    val installedMmprojPath: String? = null,
    val installedAtMillis: Long = 0L,
    val usedFallbackReleaseUrls: Boolean = false
) {
    val overallProgressFraction: Float
        get() = when (status) {
            AiInstallStatus.AI_READY -> 1f
            AiInstallStatus.AI_NOT_INSTALLED -> 0f
            AiInstallStatus.RECONSTRUCTING_MODEL -> (reconstructionPercent / 100f).coerceIn(0f, 1f)
            AiInstallStatus.VERIFYING_FILES -> (verificationPercent / 100f).coerceIn(0f, 1f)
            else -> if (totalDownloadBytes <= 0L) 0f else (totalDownloadedBytes.toFloat() / totalDownloadBytes.toFloat()).coerceIn(0f, 1f)
        }

    val overallProgressPercent: Int
        get() = (overallProgressFraction * 100f).toInt().coerceIn(0, 100)

    val canDownloadOrInstall: Boolean
        get() = status == AiInstallStatus.AI_NOT_INSTALLED

    val canPause: Boolean
        get() = status == AiInstallStatus.DOWNLOADING ||
            status == AiInstallStatus.CHECKING_RELEASE ||
            status == AiInstallStatus.PREPARING_DOWNLOAD

    val canResume: Boolean
        get() = status == AiInstallStatus.PAUSED

    val canRetry: Boolean
        get() = status == AiInstallStatus.DOWNLOAD_FAILED ||
            status == AiInstallStatus.MODEL_CORRUPTED ||
            status == AiInstallStatus.INSUFFICIENT_STORAGE

    val canCancel: Boolean
        get() = status == AiInstallStatus.CHECKING_RELEASE ||
            status == AiInstallStatus.PREPARING_DOWNLOAD ||
            status == AiInstallStatus.DOWNLOADING ||
            status == AiInstallStatus.PAUSED ||
            status == AiInstallStatus.VERIFYING_FILES ||
            status == AiInstallStatus.RECONSTRUCTING_MODEL

    val hasDeletableFiles: Boolean
        get() = status == AiInstallStatus.AI_READY ||
            status == AiInstallStatus.PAUSED ||
            status == AiInstallStatus.DOWNLOAD_FAILED ||
            status == AiInstallStatus.MODEL_CORRUPTED ||
            totalDownloadedBytes > 0L ||
            installedModelPath != null
}
