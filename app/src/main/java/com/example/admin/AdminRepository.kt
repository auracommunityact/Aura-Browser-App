package com.example.admin

/**
 * Coordinates Super Admin authentication and API access.
 *
 * Security invariant:
 * - Short-lived Admin session tokens are held strictly in memory (never written to
 *   SharedPreferences, DataStore, or SQLite).
 * - Cleared immediately on sign-out, account switch, or any HTTP 401/403 response.
 */
class AdminRepository(
    private val apiService: AdminApiService = AdminApiService()
) {
    @Volatile
    private var activeSessionToken: String? = null

    @Volatile
    private var activeUid: String? = null

    @Volatile
    private var verifiedIdentity: AdminIdentity? = null

    fun currentIdentity(): AdminIdentity? = verifiedIdentity

    fun hasActiveSession(): Boolean = !activeSessionToken.isNullOrBlank() && verifiedIdentity?.isSuperAdmin == true

    fun clearSession() {
        activeSessionToken = null
        activeUid = null
        verifiedIdentity = null
    }

    suspend fun verifySuperAdmin(uid: String, idToken: String): AdminApiResult<AdminIdentity> {
        if (activeUid != null && activeUid != uid) {
            clearSession()
        }
        return when (val result = apiService.authenticateWithIdToken(idToken)) {
            is AdminApiResult.Success -> {
                val session = result.data
                if (!session.identity.isSuperAdmin) {
                    clearSession()
                    AdminApiResult.Forbidden("forbidden", "Account is not authorized as Super Admin.")
                } else {
                    activeUid = uid
                    activeSessionToken = session.sessionToken
                    verifiedIdentity = session.identity
                    AdminApiResult.Success(session.identity)
                }
            }
            is AdminApiResult.Unauthorized -> {
                clearSession()
                result
            }
            is AdminApiResult.Forbidden -> {
                clearSession()
                result
            }
            is AdminApiResult.NetworkError -> result
            is AdminApiResult.ServerError -> result
        }
    }

    suspend fun loadDashboard(): AdminApiResult<AdminDashboardData> =
        withToken { apiService.fetchDashboard(it) }

    suspend fun loadWebmasterSites(): AdminApiResult<AdminWebmasterSitesResponse> =
        withToken { apiService.fetchWebmasterSites(it) }

    suspend fun submitWebmasterAction(
        action: String,
        domain: String? = null,
        urlValue: String? = null,
        bulkUrls: List<String>? = null
    ): AdminApiResult<AdminWebmasterActionResponse> =
        withToken { apiService.runWebmasterAction(it, action, domain, urlValue, bulkUrls) }

    suspend fun loadUpdates(): AdminApiResult<AdminUpdatesListResponse> =
        withToken { apiService.fetchUpdates(it) }

    suspend fun saveUpdateDraft(input: AdminUpdateDraftInput): AdminApiResult<AdminAppUpdateRecord> =
        withToken { apiService.saveUpdateDraft(it, input) }

    suspend fun publishUpdate(updateId: String): AdminApiResult<AdminAppUpdateRecord> =
        withToken { apiService.publishUpdate(it, updateId) }

    suspend fun unpublishUpdate(updateId: String): AdminApiResult<AdminAppUpdateRecord> =
        withToken { apiService.unpublishUpdate(it, updateId) }

    suspend fun loadNotifications(): AdminApiResult<AdminNotificationsListResponse> =
        withToken { apiService.fetchNotifications(it) }

    suspend fun saveNotificationDraft(
        input: AdminNotificationDraftInput
    ): AdminApiResult<AdminNotificationRecord> =
        withToken { apiService.saveNotificationDraft(it, input) }

    suspend fun publishNotification(notificationId: String): AdminApiResult<AdminNotificationRecord> =
        withToken { apiService.publishNotification(it, notificationId) }

    suspend fun loadUsers(query: String = ""): AdminApiResult<AdminUsersListResponse> =
        withToken { apiService.fetchUsers(it, query) }

    suspend fun loadAuditLogs(): AdminApiResult<AdminAuditLogsResponse> =
        withToken { apiService.fetchAuditLogs(it) }

    suspend fun loadInvoices(
        query: String = "",
        statusFilter: String = "ALL"
    ): AdminApiResult<AdminInvoicesListResponse> =
        withToken { apiService.fetchInvoices(it, query, statusFilter) }

    suspend fun loadInvoiceDetail(invoiceId: String): AdminApiResult<AdminInvoiceDetail> =
        withToken { apiService.fetchInvoiceDetail(it, invoiceId) }

    suspend fun downloadInvoicePdf(invoiceId: String): AdminApiResult<ByteArray> =
        withToken { apiService.downloadInvoicePdf(it, invoiceId) }

    suspend fun downloadRefundPdf(invoiceId: String, refundId: String): AdminApiResult<ByteArray> =
        withToken { apiService.downloadRefundPdf(it, invoiceId, refundId) }

    suspend fun resendInvoiceEmail(invoiceId: String): AdminApiResult<AdminInvoiceResendResult> =
        withToken { apiService.resendInvoiceEmail(it, invoiceId) }

    private suspend fun <T> withToken(
        block: suspend (String) -> AdminApiResult<T>
    ): AdminApiResult<T> {
        val token = activeSessionToken
            ?: return AdminApiResult.Unauthorized("missing_session", "Please verify Super Admin session.")
        val result = block(token)
        if (result is AdminApiResult.Unauthorized || result is AdminApiResult.Forbidden) {
            clearSession()
        }
        return result
    }
}
