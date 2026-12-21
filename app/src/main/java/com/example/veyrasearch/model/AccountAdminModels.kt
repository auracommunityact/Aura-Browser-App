package com.example.veyrasearch.model

import androidx.compose.runtime.Immutable

enum class VeyraUserRole(val displayLabel: String) {
    NORMAL_USER("Personal Account"),
    DEVELOPER("Developer Account"),
    MODERATOR("Moderator"),
    ADMIN("Administrator"),
    SUPER_ADMIN("Super Admin");

    companion object {
        fun fromRaw(raw: String?): VeyraUserRole {
            return entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: NORMAL_USER
        }
    }
}

@Immutable
data class VeyraAccountInfo(
    val uid: String,
    val email: String,
    val displayName: String,
    val emailVerified: Boolean,
    val role: VeyraUserRole,
    val permissions: Set<String>,
    val status: String,
    val createdAt: String? = null,
    val lastSeenAt: String? = null
) {
    val canAccessAdmin: Boolean
        get() = permissions.contains("admin.dashboard.view") &&
            (role == VeyraUserRole.MODERATOR || role == VeyraUserRole.ADMIN || role == VeyraUserRole.SUPER_ADMIN)

    val canManageUsers: Boolean get() = permissions.contains("users.manage_status")
    val canManageDevelopers: Boolean get() = permissions.contains("developers.manage")
    val canViewApiKeys: Boolean get() = permissions.contains("api_keys.view")
    val canRevokeApiKeys: Boolean get() = permissions.contains("api_keys.revoke")
    val canViewAuditLogs: Boolean get() = permissions.contains("audit_logs.view")
}

@Immutable
data class DeveloperAccountProfile(
    val developerId: String,
    val ownerUid: String,
    val developerName: String,
    val developerEmail: String,
    val verificationStatus: String,
    val status: String,
    val registeredAppsCount: Int = 0,
    val activeApiKeysCount: Int = 0,
    val createdAt: String? = null,
    val updatedAt: String? = null
)

@Immutable
data class DeveloperServiceEntry(
    val serviceId: String,
    val name: String,
    val description: String,
    val status: String,
    val category: String,
    val available: Boolean,
    val launchTarget: String? = null
)

@Immutable
data class AdminDashboardMetrics(
    val totalUsers: Int = 0,
    val activeUsers: Int = 0,
    val suspendedAccounts: Int = 0,
    val registeredDevelopers: Int = 0,
    val activeDevelopers: Int = 0,
    val registeredApplications: Int = 0,
    val activeApiKeys: Int = 0,
    val systemStatus: String = "operational"
)

@Immutable
data class AdminUserRecord(
    val uid: String,
    val email: String,
    val displayName: String,
    val role: VeyraUserRole,
    val status: String,
    val emailVerified: Boolean,
    val createdAt: String? = null,
    val lastSeenAt: String? = null
)

@Immutable
data class AdminDeveloperRecord(
    val developerId: String,
    val ownerUid: String,
    val developerName: String,
    val developerEmail: String,
    val verificationStatus: String,
    val status: String,
    val registeredAppsCount: Int,
    val activeApiKeysCount: Int,
    val createdAt: String? = null
)

@Immutable
data class AdminApiKeyMetadata(
    val keyId: String,
    val ownerUid: String,
    val label: String,
    val keyPrefix: String,
    val status: String,
    val rateLimitPerMinute: Int = 60,
    val quotaPerDay: Int = 1000,
    val createdAt: String? = null,
    val lastUsedAt: String? = null,
    val revokedAt: String? = null
)

@Immutable
data class AdminAuditLogEntry(
    val logId: String,
    val actorUid: String,
    val actorRole: String,
    val action: String,
    val targetAccount: String,
    val timestamp: String,
    val result: String,
    val detail: String
)

@Immutable
data class AccountAdminUiState(
    val isLoading: Boolean = false,
    val isMutating: Boolean = false,
    val accountInfo: VeyraAccountInfo? = null,
    val developerAccount: DeveloperAccountProfile? = null,
    val services: List<DeveloperServiceEntry> = defaultRegisteredServices(),
    val adminMetrics: AdminDashboardMetrics? = null,
    val adminUsers: List<AdminUserRecord> = emptyList(),
    val adminDevelopers: List<AdminDeveloperRecord> = emptyList(),
    val adminApiKeys: List<AdminApiKeyMetadata> = emptyList(),
    val adminAuditLogs: List<AdminAuditLogEntry> = emptyList(),
    val notice: String? = null,
    val errorMessage: String? = null,
    val hasLoadedAccount: Boolean = false
) {
    companion object {
        fun defaultRegisteredServices(): List<DeveloperServiceEntry> = listOf(
            DeveloperServiceEntry(
                serviceId = "veyra-webmaster",
                name = "VEYRA Webmaster",
                description = "Manage website properties, indexing, sitemaps and domain verification.",
                status = "ACTIVE",
                category = "WEBMASTER",
                available = true,
                launchTarget = "WEBMASTER"
            ),
            DeveloperServiceEntry(
                serviceId = "veyra-search-api",
                name = "VEYRA Search API",
                description = "Build applications using VEYRA Search API and manage server-hashed keys.",
                status = "ACTIVE",
                category = "API",
                available = true,
                launchTarget = "SEARCH_API"
            )
        )
    }
}
