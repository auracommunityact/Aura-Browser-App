package com.example.ai.runtime

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.StatFs
import java.io.File

enum class CompatibilityLevel {
    SUPPORTED,
    CAUTION_MEMORY_TIGHT,
    INCOMPATIBLE_LOW_RAM,
    INCOMPATIBLE_ABI
}

data class MemorySnapshot(
    val physicalTotalBytes: Long,
    val availableBytes: Long,
    val lowMemoryFlag: Boolean,
    val sourceLabel: String
)

data class DeviceCapabilityReport(
    val supportedAbis: List<String>,
    val isArm64: Boolean,
    val physicalRamBytes: Long,
    val availableRamBytes: Long,
    val isLowMemorySystemState: Boolean,
    val ramSourceLabel: String,
    val freeAppStorageBytes: Long,
    val recommendedThreads: Int,
    val defaultContextTokens: Int,
    val level: CompatibilityLevel,
    val summaryMessage: String
) {
    val canAttemptLoad: Boolean
        get() = level == CompatibilityLevel.SUPPORTED || level == CompatibilityLevel.CAUTION_MEMORY_TIGHT
}

/**
 * Inspects real device ABI, physical RAM (excluding extended RAM/zRAM/swap), live available
 * memory, CPU core frequencies, and app-private storage before allowing native GGUF loading.
 */
object DeviceCapabilityChecker {

    // ~5.6 GiB physical RAM minimum threshold (typical 6 GB physical RAM device reports ~5.5-5.9 GiB in MemTotal)
    const val MIN_PHYSICAL_RAM_BYTES = 5_600L * 1024L * 1024L
    // 8 GB physical RAM devices (~7.4-8.0 GiB MemTotal) are tight when GeckoView + Android OS are active
    const val COMFORTABLE_PHYSICAL_RAM_BYTES = 8_500L * 1024L * 1024L
    // Live free/reclaimable memory required right before allocating KV cache + mmap working set
    const val MIN_AVAILABLE_RAM_BYTES = 1_800L * 1024L * 1024L
    const val RECOMMENDED_AVAILABLE_RAM_BYTES = 2_600L * 1024L * 1024L

    const val PHASE1_DEFAULT_CONTEXT_TOKENS = 2048
    const val PHASE1_DEFAULT_BATCH_SIZE = 256

    fun inspect(context: Context): DeviceCapabilityReport {
        val abis = Build.SUPPORTED_ABIS?.toList().orEmpty()
        val mem = readMemorySnapshot(context)
        val freeStorage = readFreeStorageBytes(context.filesDir)
        val threads = computeSafeThreadCount()
        return evaluate(
            supportedAbis = abis,
            memorySnapshot = mem,
            freeAppStorageBytes = freeStorage,
            recommendedThreads = threads
        )
    }

    internal fun evaluate(
        supportedAbis: List<String>,
        memorySnapshot: MemorySnapshot,
        freeAppStorageBytes: Long,
        recommendedThreads: Int
    ): DeviceCapabilityReport {
        val isArm64 = supportedAbis.any { it.equals("arm64-v8a", ignoreCase = true) }
        val totalRam = memorySnapshot.physicalTotalBytes
        val availRam = memorySnapshot.availableBytes

        val (level, summary) = when {
            !isArm64 -> {
                CompatibilityLevel.INCOMPATIBLE_ABI to
                    "Device ABIs (${supportedAbis.joinToString().ifBlank { "unknown" }}) do not support arm64-v8a native inference."
            }
            totalRam in 1 until MIN_PHYSICAL_RAM_BYTES -> {
                CompatibilityLevel.INCOMPATIBLE_LOW_RAM to
                    "Physical RAM (${formatGiB(totalRam)}) is below safe minimum (~5.6 GiB) for Gemma 4 E2B alongside GeckoView. Extended/virtual RAM is excluded."
            }
            memorySnapshot.lowMemoryFlag || (memorySnapshot.sourceLabel != "Unavailable" && availRam < MIN_AVAILABLE_RAM_BYTES) -> {
                CompatibilityLevel.INCOMPATIBLE_LOW_RAM to
                    "Available RAM (${formatGiB(availRam)}) is critically low right now. Close background tabs/apps before loading a GGUF model."
            }
            totalRam == 0L -> {
                CompatibilityLevel.CAUTION_MEMORY_TIGHT to
                    "Physical RAM could not be verified on this environment; loading may fail if physical RAM is insufficient."
            }
            totalRam < COMFORTABLE_PHYSICAL_RAM_BYTES || availRam < RECOMMENDED_AVAILABLE_RAM_BYTES -> {
                CompatibilityLevel.CAUTION_MEMORY_TIGHT to
                    "Physical RAM: ${formatGiB(totalRam)} (Available: ${formatGiB(availRam)}). 6–8 GB devices do not guarantee Gemma 4 E2B loading while GeckoView is active; using 2048-token context and mmap."
            }
            else -> {
                CompatibilityLevel.SUPPORTED to
                    "ARM64 device with ${formatGiB(totalRam)} physical RAM (${formatGiB(availRam)} available). Ready for 2048-token mmap diagnostic testing."
            }
        }

        return DeviceCapabilityReport(
            supportedAbis = supportedAbis,
            isArm64 = isArm64,
            physicalRamBytes = totalRam,
            availableRamBytes = availRam,
            isLowMemorySystemState = memorySnapshot.lowMemoryFlag,
            ramSourceLabel = memorySnapshot.sourceLabel,
            freeAppStorageBytes = freeAppStorageBytes,
            recommendedThreads = recommendedThreads.coerceIn(1, 4),
            defaultContextTokens = PHASE1_DEFAULT_CONTEXT_TOKENS,
            level = level,
            summaryMessage = summary
        )
    }

    internal fun parseProcMemInfo(procMemInfoText: String): Pair<Long, Long>? {
        var memTotalKb: Long? = null
        var memAvailableKb: Long? = null
        procMemInfoText.lineSequence().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.startsWith("MemTotal:")) {
                memTotalKb = extractKbValue(trimmed)
            } else if (trimmed.startsWith("MemAvailable:")) {
                memAvailableKb = extractKbValue(trimmed)
            }
        }
        val total = memTotalKb ?: return null
        val avail = memAvailableKb ?: (total / 3L)
        return (total * 1024L) to (avail * 1024L)
    }

    private fun extractKbValue(line: String): Long? {
        val numberToken = line.substringAfter(':').trim().split(Regex("\\s+")).firstOrNull() ?: return null
        return numberToken.toLongOrNull()
    }

    private fun readMemorySnapshot(context: Context): MemorySnapshot {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val amInfo = ActivityManager.MemoryInfo()
        val hasAm = runCatching {
            am?.getMemoryInfo(amInfo)
            am != null
        }.getOrDefault(false)

        val procFile = File("/proc/meminfo")
        if (procFile.canRead()) {
            val parsed = runCatching { parseProcMemInfo(procFile.readText()) }.getOrNull()
            if (parsed != null && parsed.first > 0L) {
                return MemorySnapshot(
                    physicalTotalBytes = parsed.first,
                    availableBytes = if (hasAm && amInfo.availMem > 0L) {
                        minOf(parsed.second, amInfo.availMem)
                    } else {
                        parsed.second
                    },
                    lowMemoryFlag = hasAm && amInfo.lowMemory,
                    sourceLabel = "/proc/meminfo (physical RAM, swap/zRAM excluded)"
                )
            }
        }

        return if (hasAm) {
            MemorySnapshot(
                physicalTotalBytes = amInfo.totalMem,
                availableBytes = amInfo.availMem,
                lowMemoryFlag = amInfo.lowMemory,
                sourceLabel = "ActivityManager.MemoryInfo"
            )
        } else {
            MemorySnapshot(
                physicalTotalBytes = 0L,
                availableBytes = 0L,
                lowMemoryFlag = false,
                sourceLabel = "Unavailable"
            )
        }
    }

    private fun readFreeStorageBytes(dir: File): Long {
        return runCatching {
            val stat = StatFs(dir.absolutePath)
            stat.availableBytes
        }.getOrDefault(0L)
    }

    private fun computeSafeThreadCount(): Int {
        val perfCores = runCatching {
            val cpuDir = File("/sys/devices/system/cpu")
            val freqs = cpuDir.listFiles { file ->
                file.isDirectory && Regex("^cpu\\d+$").matches(file.name)
            }.orEmpty().mapNotNull { coreDir ->
                val maxFreqFile = File(coreDir, "cpufreq/cpuinfo_max_freq")
                if (maxFreqFile.canRead()) maxFreqFile.readText().trim().toLongOrNull() else null
            }
            if (freqs.isEmpty()) {
                0
            } else {
                val maxFreq = freqs.maxOrNull() ?: 0L
                val threshold = (maxFreq * 75L) / 100L
                freqs.count { it >= threshold }
            }
        }.getOrDefault(0)

        val fallback = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 4)
        return if (perfCores > 0) perfCores.coerceIn(1, 4) else fallback
    }

    fun formatGiB(bytes: Long): String {
        if (bytes <= 0L) return "0.00 GB"
        val gib = bytes.toDouble() / (1024.0 * 1024.0 * 1024.0)
        return String.format(java.util.Locale.US, "%.2f GiB", gib)
    }
}
