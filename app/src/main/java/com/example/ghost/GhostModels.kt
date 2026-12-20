package com.example.ghost

import java.util.UUID

/**
 * Configurable automatic self-destruct timer for VEYRA GHOST MODE sessions.
 */
enum class GhostSelfDestructDuration(val minutes: Int, val label: String) {
    FIVE_MIN(5, "5 min"),
    FIFTEEN_MIN(15, "15 min"),
    THIRTY_MIN(30, "30 min"),
    SIXTY_MIN(60, "60 min"),
    MANUAL(0, "Manual");

    val durationMillis: Long
        get() = minutes * 60_000L

    companion object {
        fun fromMinutes(minutes: Int): GhostSelfDestructDuration {
            return entries.firstOrNull { it.minutes == minutes } ?: FIFTEEN_MIN
        }
    }
}

/**
 * Persistent configuration for VEYRA GHOST MODE security and display protection.
 * Contains ONLY settings (never browsing URLs, history, cookies, or session contents).
 */
data class GhostSecurityConfig(
    val biometricLockEnabled: Boolean = true,
    val pinConfigured: Boolean = false,
    val autoLockOnBackground: Boolean = true,
    val flagSecureEnabled: Boolean = true,
    val hideFromRecents: Boolean = true,
    val selfDestructDuration: GhostSelfDestructDuration = GhostSelfDestructDuration.FIFTEEN_MIN,
    val ghostShieldEnabled: Boolean = true,
    val savedPasswordsLockEnabled: Boolean = true
) {
    val hasAnyLockConfigured: Boolean
        get() = biometricLockEnabled || pinConfigured
}

/**
 * Isolated Ghost Identity backed by a distinct GeckoView session `contextId` (`userContextId`),
 * allowing multiple independent accounts on the same website inside Ghost Mode without sharing
 * cookies or DOM storage with each other or with Normal VEYRA browsing.
 */
data class GhostIdentityProfile(
    val id: String = UUID.randomUUID().toString(),
    val contextId: String = "veyra-ghost-${UUID.randomUUID().toString().take(12)}",
    val displayName: String = "Ghost Identity 1",
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * Real-time tracker blocking telemetry for GHOST SHIELD.
 * Counters increment strictly on genuinely blocked tracker/ad requests.
 */
data class GhostShieldState(
    val enabled: Boolean = true,
    val sessionTrackersBlocked: Int = 0,
    val activeSiteHost: String = "",
    val isSiteShieldPaused: Boolean = false,
    val lastBlockedTrackerDomain: String? = null,
    val filterListRuleCount: Int = 0,
    val filterListSourceLabel: String = "Built-in VEYRA Blocklists",
    val filterListUpdatedAt: Long = 0L,
    val isUpdatingLists: Boolean = false,
    val honestCoverageNote: String = "Blocks known third-party trackers from maintained lists. First-party or newly registered trackers may still load."
)

/**
 * Metadata for an encrypted temporary download stored strictly in GHOST DOWNLOAD VAULT.
 * Never written to Room's normal downloads table and automatically destroyed when the Ghost
 * session expires, closes, or executes Ghost Panic.
 */
data class GhostDownloadEntry(
    val id: String = UUID.randomUUID().toString(),
    val sessionId: String,
    val fileName: String,
    val mimeType: String,
    val plaintextSizeBytes: Long,
    val encryptedFilePath: String,
    val sourceHost: String,
    val createdAt: Long = System.currentTimeMillis()
)

enum class GhostLockReason(val label: String) {
    BACKGROUND_AUTO_LOCK("Locked when VEYRA moved to background"),
    MANUAL_LOCK("Locked manually"),
    SESSION_RESTORE("Authentication required to resume Ghost session"),
    DOWNLOAD_VAULT_ACCESS("Authenticate to access Ghost Download Vault"),
    PRIVATE_STORAGE_ACCESS("Authenticate to unlock VEYRA Private Storage"),
    SAVED_PASSWORDS_ACCESS("Authenticate to unlock saved passwords")
}

/**
 * Live runtime state of the active VEYRA GHOST MODE session.
 */
data class GhostSessionSnapshot(
    val isActive: Boolean = false,
    val sessionId: String? = null,
    val startedAt: Long = 0L,
    val expiresAt: Long = 0L,
    val remainingSeconds: Long = 0L,
    val isLocked: Boolean = false,
    val lockReason: GhostLockReason? = null,
    val activeIdentityId: String = "",
    val identities: List<GhostIdentityProfile> = emptyList(),
    val tempDownloads: List<GhostDownloadEntry> = emptyList(),
    val isDestroying: Boolean = false
)
