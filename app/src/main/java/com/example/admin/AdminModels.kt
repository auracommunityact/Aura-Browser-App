package com.example.admin

/**
 * Backend configuration for the standalone VEYRA Super Admin Cloudflare Worker.
 */
object AdminConfig {
    const val BASE_URL = "https://veyra-admin-api.auralearning.workers.dev"
    const val ROLE_SUPER_ADMIN = "SUPER_ADMIN"
    const val DEFAULT_ORGANIZATION = "AURA COMMUNITY ACT"

    const val ENDPOINT_HEALTH = "/health"
    const val ENDPOINT_AUTH_GOOGLE = "/v1/auth/google"
    const val ENDPOINT_ADMIN_ME = "/v1/admin/me"
    const val ENDPOINT_DASHBOARD = "/v1/admin/dashboard"
    const val ENDPOINT_WEBMASTER_SITES = "/v1/admin/webmaster/sites"
    const val ENDPOINT_WEBMASTER_INDEX = "/v1/admin/webmaster/index"
    const val ENDPOINT_UPDATES = "/v1/admin/updates"
    const val ENDPOINT_NOTIFICATIONS = "/v1/admin/notifications"
    const val ENDPOINT_USERS = "/v1/admin/users"
    const val ENDPOINT_LOGS = "/v1/admin/logs"
    const val ENDPOINT_INVOICES = "/v1/admin/invoices"
}

enum class AdminSection {
    DASHBOARD,
    WEBMASTER,
    UPDATES,
    NOTIFICATIONS,
    INVOICES,
    USERS,
    LOGS
}

enum class AdminNotificationCategory(val apiValue: String, val label: String) {
    ANNOUNCEMENT("ANNOUNCEMENT", "Announcement"),
    UPDATE("UPDATE", "App Update"),
    SECURITY("SECURITY", "Security"),
    SUBSCRIPTION("SUBSCRIPTION", "Subscription"),
    FEATURE("FEATURE", "New Feature"),
    MAINTENANCE("MAINTENANCE", "Maintenance");

    companion object {
        fun fromApi(raw: String): AdminNotificationCategory =
            entries.firstOrNull { it.apiValue.equals(raw, ignoreCase = true) } ?: ANNOUNCEMENT
    }
}

enum class AdminNotificationAudience(val apiValue: String, val label: String) {
    ALL("ALL", "All Users"),
    PREMIUM("PREMIUM", "Premium"),
    FREE("FREE", "Free Users"),
    ADMINS("ADMINS", "Admins");

    companion object {
        fun fromApi(raw: String): AdminNotificationAudience =
            entries.firstOrNull { it.apiValue.equals(raw, ignoreCase = true) } ?: ALL
    }
}

sealed interface AdminApiResult<out T> {
    data class Success<T>(val data: T) : AdminApiResult<T>
    data class Unauthorized(val code: String, val message: String) : AdminApiResult<Nothing>
    data class Forbidden(val code: String, val message: String) : AdminApiResult<Nothing>
    data class NetworkError(val message: String) : AdminApiResult<Nothing>
    data class ServerError(val httpCode: Int, val code: String, val message: String) : AdminApiResult<Nothing>
}

data class AdminIdentity(
    val email: String,
    val role: String,
    val organization: String,
    val uid: String? = null,
    val authProvider: String? = null,
    val sessionId: String? = null,
    val expiresAtIso: String? = null
) {
    val isSuperAdmin: Boolean
        get() = role.equals(AdminConfig.ROLE_SUPER_ADMIN, ignoreCase = true)
}

data class AdminAuthSession(
    val sessionToken: String,
    val expiresAtIso: String,
    val expiresInSeconds: Long,
    val identity: AdminIdentity
)

data class AdminServiceStatus(
    val service: String,
    val baseUrl: String?,
    val status: String,
    val httpStatus: Int?,
    val detail: String?
)

data class AdminDashboardMetrics(
    val totalUsers: Int?,
    val premiumSubscribers: Int?,
    val usersSourceNote: String?,
    val indexedPages: Int,
    val pendingSubmissions: Int,
    val failedSubmissions: Int,
    val totalSubmissions: Int,
    val publishedUpdates: Int,
    val draftUpdates: Int,
    val publishedNotifications: Int,
    val draftNotifications: Int
)

data class AdminIntegrationsStatus(
    val webmasterOverrideConfigured: Boolean,
    val fcmConfigured: Boolean,
    val usersDirectorySyncConfigured: Boolean,
    val invoicingAdminConfigured: Boolean = false
)

data class AdminAppVersionInfo(
    val currentVersionName: String,
    val currentVersionCode: Int,
    val latestPublishedVersionName: String?,
    val latestPublishedVersionCode: Int?
)

data class AdminDashboardData(
    val generatedAtIso: String,
    val identity: AdminIdentity,
    val appInfo: AdminAppVersionInfo,
    val metrics: AdminDashboardMetrics,
    val services: List<AdminServiceStatus>,
    val integrations: AdminIntegrationsStatus,
    val recentNotifications: List<AdminNotificationRecord>,
    val recentActivity: List<AdminAuditLogEntry>
)

data class AdminWebmasterSite(
    val id: String,
    val targetType: String,
    val targetValue: String,
    val normalizedDomain: String,
    val status: String,
    val upstreamStatusCode: Int?,
    val upstreamMessage: String?,
    val lastAction: String,
    val requestedBy: String,
    val createdAtIso: String?,
    val updatedAtIso: String?
)

data class AdminWebmasterHistoryItem(
    val id: String,
    val submissionId: String?,
    val targetValue: String,
    val action: String,
    val resultStatus: String,
    val upstreamStatusCode: Int?,
    val detail: String?,
    val actorEmail: String,
    val createdAtIso: String?
)

data class AdminWebmasterSitesResponse(
    val webmasterOverrideConfigured: Boolean,
    val sites: List<AdminWebmasterSite>,
    val history: List<AdminWebmasterHistoryItem>,
    val note: String?
)

data class AdminWebmasterActionItemResult(
    val id: String,
    val targetType: String,
    val targetValue: String,
    val status: String,
    val upstreamStatusCode: Int?,
    val message: String,
    val confirmedIndexed: Boolean
)

data class AdminWebmasterActionResponse(
    val action: String,
    val processed: Int,
    val results: List<AdminWebmasterActionItemResult>,
    val message: String?
)

data class AdminAppUpdateRecord(
    val id: String,
    val versionName: String,
    val versionCode: Int,
    val releaseNotes: String,
    val apkDownloadUrl: String,
    val sha256Checksum: String?,
    val forceUpdate: Boolean,
    val minSupportedVersionCode: Int?,
    val status: String,
    val createdBy: String,
    val publishedBy: String?,
    val createdAtIso: String?,
    val updatedAtIso: String?,
    val publishedAtIso: String?
)

data class AdminUpdatesListResponse(
    val currentAppVersionName: String,
    val currentAppVersionCode: Int,
    val updates: List<AdminAppUpdateRecord>
)

data class AdminNotificationRecord(
    val id: String,
    val title: String,
    val message: String,
    val category: AdminNotificationCategory,
    val audience: AdminNotificationAudience,
    val actionUrl: String?,
    val status: String,
    val deliveryStatus: String,
    val deliveryDetail: String?,
    val createdBy: String?,
    val publishedBy: String?,
    val createdAtIso: String?,
    val updatedAtIso: String?,
    val publishedAtIso: String?
)

data class AdminNotificationDeliveryLog(
    val id: String,
    val notificationId: String,
    val channel: String,
    val audience: String,
    val status: String,
    val providerMessageId: String?,
    val errorMessage: String?,
    val attemptedAtIso: String?
)

data class AdminNotificationsListResponse(
    val fcmConfigured: Boolean,
    val notifications: List<AdminNotificationRecord>,
    val deliveries: List<AdminNotificationDeliveryLog>
)

data class AdminUserRecord(
    val userId: String,
    val email: String,
    val displayName: String?,
    val accountStatus: String,
    val isPremium: Boolean,
    val subscriptionPlan: String?,
    val subscriptionStatus: String?,
    val registeredAtIso: String?,
    val lastSeenAtIso: String?
)

data class AdminUsersListResponse(
    val query: String?,
    val count: Int,
    val readOnly: Boolean,
    val source: String,
    val note: String?,
    val users: List<AdminUserRecord>
)

data class AdminAuditLogEntry(
    val id: String,
    val actorEmail: String,
    val actorRole: String,
    val action: String,
    val targetType: String?,
    val targetId: String?,
    val outcome: String,
    val summary: String,
    val createdAtIso: String?
)

data class AdminAuditLogsResponse(
    val immutable: Boolean,
    val count: Int,
    val logs: List<AdminAuditLogEntry>
)

data class AdminUpdateDraftInput(
    val id: String? = null,
    val versionName: String,
    val versionCode: Int,
    val releaseNotes: String,
    val apkDownloadUrl: String,
    val sha256Checksum: String? = null,
    val forceUpdate: Boolean = false,
    val minSupportedVersionCode: Int? = null
)

data class AdminNotificationDraftInput(
    val title: String,
    val message: String,
    val category: AdminNotificationCategory,
    val audience: AdminNotificationAudience,
    val actionUrl: String? = null,
    val idempotencyKey: String? = null
)

data class AdminInvoiceRefundItem(
    val refundId: String,
    val refundNumber: String,
    val amountSubunits: Long,
    val currency: String,
    val status: String,
    val refundedTo: String?,
    val createdAtEpochMs: Long?
)

data class AdminInvoiceSummary(
    val invoiceId: String,
    val invoiceNumber: String,
    val orderNumber: String,
    val uid: String?,
    val customerEmail: String?,
    val customerName: String?,
    val productName: String,
    val durationLabel: String?,
    val amountSubunits: Long,
    val finalCostSubunits: Long,
    val totalRefundSubunits: Long,
    val currency: String,
    val status: String,
    val razorpayPaymentId: String?,
    val razorpayOrderId: String?,
    val razorpaySubscriptionId: String?,
    val paymentSource: String,
    val orderDateEpochMs: Long?,
    val emailDeliveryStatus: String,
    val refundCount: Int
)

data class AdminInvoiceDetail(
    val summary: AdminInvoiceSummary,
    val billingAddress: String?,
    val paymentLinkId: String?,
    val transactionReference: String?,
    val approvalStatus: String?,
    val taxLabel: String?,
    val taxAmountSubunits: Long,
    val refunds: List<AdminInvoiceRefundItem>
)

data class AdminInvoicesListResponse(
    val count: Int,
    val query: String?,
    val statusFilter: String?,
    val invoices: List<AdminInvoiceSummary>
)

data class AdminInvoiceResendResult(
    val ok: Boolean,
    val emailDeliveryStatus: String,
    val detail: String?
)

/**
 * UI state for the Super Admin Control Center and its management screens.
 */
data class AdminUiState(
    val isCheckingRole: Boolean = false,
    val isSuperAdmin: Boolean = false,
    val verifiedIdentity: AdminIdentity? = null,
    val roleCheckError: String? = null,
    val currentSection: AdminSection = AdminSection.DASHBOARD,
    val isLoading: Boolean = false,
    val isSubmitting: Boolean = false,
    val errorMessage: String? = null,
    val statusBannerMessage: String? = null,
    val dashboard: AdminDashboardData? = null,
    val webmasterData: AdminWebmasterSitesResponse? = null,
    val updatesData: AdminUpdatesListResponse? = null,
    val notificationsData: AdminNotificationsListResponse? = null,
    val usersData: AdminUsersListResponse? = null,
    val userSearchQuery: String = "",
    val logsData: AdminAuditLogsResponse? = null,
    val invoicesData: AdminInvoicesListResponse? = null,
    val invoiceSearchQuery: String = "",
    val invoiceStatusFilter: String = "ALL",
    val selectedInvoiceDetail: AdminInvoiceDetail? = null,
    val busyInvoiceId: String? = null
)
