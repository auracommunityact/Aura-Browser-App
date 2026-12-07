package com.example.adblock

/**
 * Operating modes for VEYRA Private DNS & Built-in Ad Blocker.
 * Mirrors Android's Private DNS model while staying strictly scoped to VEYRA Browser.
 */
enum class PrivateDnsMode(val displayName: String, val subtitle: String) {
    OFF(
        displayName = "Off",
        subtitle = "Disable built-in DNS and request ad blocking"
    ),
    AUTOMATIC(
        displayName = "Automatic",
        subtitle = "Use recommended encrypted AdGuard DoH with real-time blocking"
    ),
    CUSTOM(
        displayName = "Custom DNS Provider",
        subtitle = "Configure a trusted DoH preset or your own DNS hostname"
    )
}

/**
 * Curated HTTPS DNS-over-HTTPS (DoH) providers with built-in filtering or threat protection.
 */
enum class DnsProviderPreset(
    val displayName: String,
    val hostname: String,
    val dohUrl: String,
    val description: String,
    val blocksAdsAtDns: Boolean
) {
    ADGUARD_DEFAULT(
        displayName = "AdGuard DNS",
        hostname = "dns.adguard-dns.com",
        dohUrl = "https://dns.adguard-dns.com/dns-query",
        description = "Recommended • Blocks ads, trackers, and phishing domains over DoH",
        blocksAdsAtDns = true
    ),
    MULLVAD_ADBLOCK(
        displayName = "Mullvad Adblock",
        hostname = "adblock.dns.mullvad.net",
        dohUrl = "https://adblock.dns.mullvad.net/dns-query",
        description = "Privacy-focused no-logs DoH blocking ads and trackers",
        blocksAdsAtDns = true
    ),
    CONTROLD_ADS(
        displayName = "Control D",
        hostname = "freedns.controld.com",
        dohUrl = "https://freedns.controld.com/p2",
        description = "Blocks malware, ads, and tracking domains over HTTPS",
        blocksAdsAtDns = true
    ),
    QUAD9_SECURITY(
        displayName = "Quad9 Security",
        hostname = "dns.quad9.net",
        dohUrl = "https://dns.quad9.net/dns-query",
        description = "Threat-intelligence DNS blocking malicious and phishing domains",
        blocksAdsAtDns = false
    ),
    CLOUDFLARE_SECURITY(
        displayName = "Cloudflare Security",
        hostname = "security.cloudflare-dns.com",
        dohUrl = "https://security.cloudflare-dns.com/dns-query",
        description = "Fast low-latency DoH with malware domain protection",
        blocksAdsAtDns = false
    )
}

enum class BlockCategory(val label: String) {
    ADS("Advertising"),
    TRACKERS("Trackers"),
    ANALYTICS("Analytics"),
    MALICIOUS("Malicious"),
    PHISHING("Phishing")
}

enum class DnsConnectionStatus(val label: String) {
    DISABLED("Disabled"),
    CHECKING("Verifying DNS…"),
    CONNECTED("Connected (DoH)"),
    DEGRADED("Fallback Active"),
    OFFLINE("Offline"),
    ERROR("Connection Error")
}

data class PrivateDnsConfig(
    val mode: PrivateDnsMode = PrivateDnsMode.AUTOMATIC,
    val selectedPreset: DnsProviderPreset = DnsProviderPreset.ADGUARD_DEFAULT,
    val customProviderInput: String = "",
    val strictDohOnly: Boolean = false,
    val blockAds: Boolean = true,
    val blockTrackers: Boolean = true,
    val blockAnalytics: Boolean = true,
    val blockMalicious: Boolean = true,
    val blockPhishing: Boolean = true
) {
    val isProtectionActive: Boolean
        get() = mode != PrivateDnsMode.OFF

    fun isCategoryEnabled(category: BlockCategory): Boolean {
        if (!isProtectionActive) return false
        return when (category) {
            BlockCategory.ADS -> blockAds
            BlockCategory.TRACKERS -> blockTrackers
            BlockCategory.ANALYTICS -> blockAnalytics
            BlockCategory.MALICIOUS -> blockMalicious
            BlockCategory.PHISHING -> blockPhishing
        }
    }

    /**
     * Resolves the effective HTTPS DoH endpoint URI for the active mode, or null when [PrivateDnsMode.OFF].
     */
    fun resolveActiveDohUrl(): String? {
        return when (mode) {
            PrivateDnsMode.OFF -> null
            PrivateDnsMode.AUTOMATIC -> DnsProviderPreset.ADGUARD_DEFAULT.dohUrl
            PrivateDnsMode.CUSTOM -> {
                val validated = PrivateDnsValidator.validateProviderInput(customProviderInput)
                if (validated is DnsValidationResult.Valid) {
                    validated.dohUrl
                } else {
                    selectedPreset.dohUrl
                }
            }
        }
    }

    fun resolveActiveProviderLabel(): String {
        return when (mode) {
            PrivateDnsMode.OFF -> "System Default (Unfiltered)"
            PrivateDnsMode.AUTOMATIC -> "${DnsProviderPreset.ADGUARD_DEFAULT.displayName} (Automatic)"
            PrivateDnsMode.CUSTOM -> {
                val validated = PrivateDnsValidator.validateProviderInput(customProviderInput)
                if (validated is DnsValidationResult.Valid) {
                    val matchedPreset = DnsProviderPreset.entries.firstOrNull {
                        it.dohUrl.equals(validated.dohUrl, ignoreCase = true) ||
                            it.hostname.equals(validated.hostname, ignoreCase = true)
                    }
                    matchedPreset?.displayName ?: validated.hostname
                } else {
                    selectedPreset.displayName
                }
            }
        }
    }

    fun resolveActiveProviderHost(): String {
        return when (mode) {
            PrivateDnsMode.OFF -> ""
            PrivateDnsMode.AUTOMATIC -> DnsProviderPreset.ADGUARD_DEFAULT.hostname
            PrivateDnsMode.CUSTOM -> {
                val validated = PrivateDnsValidator.validateProviderInput(customProviderInput)
                if (validated is DnsValidationResult.Valid) {
                    validated.hostname
                } else {
                    selectedPreset.hostname
                }
            }
        }
    }
}

data class WhitelistEntry(
    val domain: String,
    val addedAt: Long = System.currentTimeMillis(),
    val expiresAt: Long? = null
) {
    val isTemporary: Boolean
        get() = expiresAt != null

    fun isExpired(nowMs: Long = System.currentTimeMillis()): Boolean {
        val exp = expiresAt ?: return false
        return nowMs >= exp
    }

    fun remainingMinutes(nowMs: Long = System.currentTimeMillis()): Int {
        val exp = expiresAt ?: return 0
        val diff = exp - nowMs
        if (diff <= 0L) return 0
        return ((diff + 59_999L) / 60_000L).toInt().coerceAtLeast(1)
    }
}

/**
 * Strictly real blocking statistics. Every counter starts at zero and increments
 * exclusively when a genuine request is blocked by VEYRA's filtering layers.
 */
data class ProtectionStats(
    val adsBlocked: Long = 0L,
    val trackersBlocked: Long = 0L,
    val maliciousBlocked: Long = 0L,
    val totalBlocked: Long = 0L,
    val sessionBlocked: Long = 0L,
    val lastBlockedDomain: String = "",
    val lastBlockedCategory: BlockCategory? = null
)

data class DnsHealthState(
    val status: DnsConnectionStatus = DnsConnectionStatus.CHECKING,
    val activeProviderName: String = DnsProviderPreset.ADGUARD_DEFAULT.displayName,
    val activeProviderHost: String = DnsProviderPreset.ADGUARD_DEFAULT.hostname,
    val isDohEncrypted: Boolean = true,
    val latencyMs: Long? = null,
    val message: String = "Ready to verify encrypted DNS",
    val checkedAt: Long = 0L,
    val networkTypeLabel: String = "Active Network",
    val isTesting: Boolean = false
)

data class BlocklistMetadata(
    val totalRules: Int = 0,
    val adsCount: Int = 0,
    val trackersCount: Int = 0,
    val analyticsCount: Int = 0,
    val maliciousCount: Int = 0,
    val phishingCount: Int = 0,
    val lastUpdatedAt: Long = 0L,
    val sourceLabel: String = "Built-in VEYRA Blocklists",
    val isUpdating: Boolean = false
)

sealed interface DnsValidationResult {
    data class Valid(
        val hostname: String,
        val dohUrl: String
    ) : DnsValidationResult

    data class Invalid(val reason: String) : DnsValidationResult
}

sealed interface BlockDecision {
    data object Allow : BlockDecision
    data class Block(
        val category: BlockCategory,
        val matchedDomain: String,
        val requestHost: String
    ) : BlockDecision
}

data class AdBlockerUiState(
    val config: PrivateDnsConfig = PrivateDnsConfig(),
    val stats: ProtectionStats = ProtectionStats(),
    val health: DnsHealthState = DnsHealthState(),
    val whitelist: List<WhitelistEntry> = emptyList(),
    val blocklist: BlocklistMetadata = BlocklistMetadata()
)
