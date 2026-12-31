package com.example.admin

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Provides a fresh server-verifiable Firebase/Google ID token without coupling
 * AdminViewModel to concrete auth UI flows.
 */
fun interface AdminIdTokenProvider {
    suspend fun fetchFreshIdToken(): String?
}

class FirebaseAdminIdTokenProvider : AdminIdTokenProvider {
    override suspend fun fetchFreshIdToken(): String? =
        suspendCancellableCoroutine { cont ->
            val user = try {
                FirebaseAuth.getInstance().currentUser
            } catch (e: Exception) {
                Log.w(TAG, "FirebaseAuth unavailable: ${e.javaClass.simpleName}")
                null
            }
            if (user == null) {
                Log.w(TAG, "Cannot fetch Admin ID token: Firebase currentUser is null")
                cont.resume(null)
                return@suspendCancellableCoroutine
            }
            user.getIdToken(true)
                .addOnSuccessListener { result ->
                    if (cont.isActive) cont.resume(result?.token)
                }
                .addOnFailureListener { err ->
                    Log.w(TAG, "Firebase getIdToken(true) failed: ${err.javaClass.simpleName}")
                    if (cont.isActive) cont.resume(null)
                }
        }

    companion object {
        private const val TAG = "VeyraAdmin"
    }
}

class AdminViewModel(
    private val repository: AdminRepository = AdminRepository(),
    private val idTokenProvider: AdminIdTokenProvider = FirebaseAdminIdTokenProvider()
) : ViewModel() {

    private val _uiState = MutableStateFlow(AdminUiState())
    val uiState: StateFlow<AdminUiState> = _uiState.asStateFlow()

    private var lastVerifiedUid: String? = null
    private var lastDeniedUid: String? = null
    private var inFlightUid: String? = null

    /**
     * Triggered when the signed-in user changes.
     * Grants Super Admin visibility strictly after backend role verification succeeds.
     */
    fun syncSignedInUser(uid: String?) {
        if (uid.isNullOrBlank()) {
            clearSession()
            return
        }
        if (uid == lastVerifiedUid && _uiState.value.isSuperAdmin && repository.hasActiveSession()) {
            return
        }
        if (uid == lastDeniedUid) {
            return
        }
        if (uid == inFlightUid) {
            return
        }
        if (uid != lastVerifiedUid) {
            repository.clearSession()
            lastVerifiedUid = null
            lastDeniedUid = null
            _uiState.value = AdminUiState(isCheckingRole = true)
        }
        verifyAccess(uid)
    }

    /**
     * Retries Super Admin verification when entering Profile screens only if the previous
     * attempt failed due to a transient issue (offline, null token, 5xx, 401). Never retries
     * for users already confirmed as non-admin (HTTP 403) or already verified.
     */
    fun retryIfUnverified(uid: String?) {
        if (uid.isNullOrBlank()) return
        if (uid == lastVerifiedUid && _uiState.value.isSuperAdmin && repository.hasActiveSession()) return
        if (uid == lastDeniedUid) return
        if (uid == inFlightUid) return
        verifyAccess(uid)
    }

    fun verifyAccess(uid: String) {
        if (uid == inFlightUid) return
        inFlightUid = uid
        viewModelScope.launch {
            try {
                _uiState.update { it.copy(isCheckingRole = true, roleCheckError = null) }
                var token = idTokenProvider.fetchFreshIdToken()
                if (token.isNullOrBlank()) {
                    // Right after Google Sign-In, FirebaseAuth state may emit slightly before
                    // token refresh succeeds; retry once after a brief delay.
                    delay(600L)
                    token = idTokenProvider.fetchFreshIdToken()
                }
                if (token.isNullOrBlank()) {
                    repository.clearSession()
                    lastVerifiedUid = null
                    Log.w(TAG, "Role check aborted: unable to obtain Firebase ID token")
                    _uiState.value = AdminUiState(
                        isCheckingRole = false,
                        isSuperAdmin = false,
                        roleCheckError = "Unable to obtain authentication token."
                    )
                    return@launch
                }
                when (val result = repository.verifySuperAdmin(uid, token)) {
                    is AdminApiResult.Success -> {
                        lastVerifiedUid = uid
                        lastDeniedUid = null
                        Log.i(TAG, "Super Admin role verified by backend")
                        _uiState.update {
                            it.copy(
                                isCheckingRole = false,
                                isSuperAdmin = result.data.isSuperAdmin,
                                verifiedIdentity = result.data,
                                roleCheckError = null,
                                errorMessage = null
                            )
                        }
                    }
                    is AdminApiResult.Forbidden -> {
                        lastVerifiedUid = null
                        lastDeniedUid = uid
                        Log.i(TAG, "Admin access denied by backend: code=${result.code}")
                        _uiState.value = AdminUiState(
                            isCheckingRole = false,
                            isSuperAdmin = false
                        )
                    }
                    is AdminApiResult.Unauthorized -> {
                        lastVerifiedUid = null
                        Log.w(TAG, "Admin auth rejected (401): code=${result.code}")
                        _uiState.value = AdminUiState(
                            isCheckingRole = false,
                            isSuperAdmin = false,
                            roleCheckError = result.message
                        )
                    }
                    is AdminApiResult.NetworkError -> {
                        Log.w(TAG, "Admin role check network error")
                        _uiState.update {
                            it.copy(
                                isCheckingRole = false,
                                isSuperAdmin = false,
                                roleCheckError = result.message
                            )
                        }
                    }
                    is AdminApiResult.ServerError -> {
                        Log.w(TAG, "Admin role check server error: http=${result.httpCode} code=${result.code}")
                        _uiState.update {
                            it.copy(
                                isCheckingRole = false,
                                isSuperAdmin = false,
                                roleCheckError = result.message
                            )
                        }
                    }
                }
            } finally {
                if (inFlightUid == uid) {
                    inFlightUid = null
                }
            }
        }
    }

    fun clearSession() {
        repository.clearSession()
        lastVerifiedUid = null
        lastDeniedUid = null
        inFlightUid = null
        _uiState.value = AdminUiState()
    }

    fun selectSection(section: AdminSection) {
        _uiState.update {
            it.copy(currentSection = section, errorMessage = null, statusBannerMessage = null)
        }
        when (section) {
            AdminSection.DASHBOARD -> loadDashboard()
            AdminSection.WEBMASTER -> loadWebmasterSites()
            AdminSection.UPDATES -> loadUpdates()
            AdminSection.NOTIFICATIONS -> loadNotifications()
            AdminSection.INVOICES -> loadInvoices(_uiState.value.invoiceSearchQuery, _uiState.value.invoiceStatusFilter)
            AdminSection.USERS -> loadUsers(_uiState.value.userSearchQuery)
            AdminSection.LOGS -> loadAuditLogs()
        }
    }

    fun clearMessages() {
        _uiState.update { it.copy(errorMessage = null, statusBannerMessage = null) }
    }

    fun loadDashboard() {
        runProtectedLoad {
            repository.loadDashboard().also { res ->
                if (res is AdminApiResult.Success) {
                    _uiState.update { it.copy(dashboard = res.data) }
                }
            }
        }
    }

    fun loadWebmasterSites() {
        runProtectedLoad {
            repository.loadWebmasterSites().also { res ->
                if (res is AdminApiResult.Success) {
                    _uiState.update { it.copy(webmasterData = res.data) }
                }
            }
        }
    }

    fun submitDomain(domain: String) {
        runWebmasterMutation(
            action = "submit_domain",
            domain = domain,
            successSummary = { res ->
                val item = res.results.firstOrNull()
                if (item?.confirmedIndexed == true) {
                    "Domain confirmed indexed by Webmaster."
                } else {
                    "Domain saved with status: ${item?.status ?: "SUBMITTED"}."
                }
            }
        )
    }

    fun submitUrl(url: String) {
        runWebmasterMutation(
            action = "submit_url",
            urlValue = url,
            successSummary = { res ->
                val item = res.results.firstOrNull()
                "URL status: ${item?.status ?: "SUBMITTED"}."
            }
        )
    }

    fun submitBulkUrls(rawMultilineUrls: String) {
        val urls = rawMultilineUrls
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .toList()
        if (urls.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Enter at least one public URL (one per line).") }
            return
        }
        runWebmasterMutation(
            action = "bulk_submit",
            bulkUrls = urls,
            successSummary = { res -> "Processed ${res.processed} URL(s)." }
        )
    }

    fun retryFailedSubmissions(target: String? = null) {
        runWebmasterMutation(
            action = "retry_failed",
            urlValue = target,
            successSummary = { res -> res.message ?: "Retried ${res.processed} submission(s)." }
        )
    }

    fun reindexTarget(target: String) {
        runWebmasterMutation(
            action = "reindex",
            urlValue = target,
            successSummary = { res ->
                val item = res.results.firstOrNull()
                "Re-index status: ${item?.status ?: "SUBMITTED"}."
            }
        )
    }

    fun removeTargetUrl(target: String) {
        runWebmasterMutation(
            action = "remove_url",
            urlValue = target,
            successSummary = { res ->
                val item = res.results.firstOrNull()
                "Removal status: ${item?.status ?: "SUBMITTED"}."
            }
        )
    }

    private fun runWebmasterMutation(
        action: String,
        domain: String? = null,
        urlValue: String? = null,
        bulkUrls: List<String>? = null,
        successSummary: (AdminWebmasterActionResponse) -> String
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true, errorMessage = null, statusBannerMessage = null) }
            when (val res = repository.submitWebmasterAction(action, domain, urlValue, bulkUrls)) {
                is AdminApiResult.Success -> {
                    _uiState.update {
                        it.copy(isSubmitting = false, statusBannerMessage = successSummary(res.data))
                    }
                    loadWebmasterSites()
                }
                else -> handleFailure(res, isSubmitting = true)
            }
        }
    }

    fun loadUpdates() {
        runProtectedLoad {
            repository.loadUpdates().also { res ->
                if (res is AdminApiResult.Success) {
                    _uiState.update { it.copy(updatesData = res.data) }
                }
            }
        }
    }

    fun saveUpdateDraft(input: AdminUpdateDraftInput, onSaved: () -> Unit = {}) {
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true, errorMessage = null, statusBannerMessage = null) }
            when (val res = repository.saveUpdateDraft(input)) {
                is AdminApiResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            statusBannerMessage = "Saved draft v${res.data.versionName} (${res.data.versionCode}). Not published yet."
                        )
                    }
                    onSaved()
                    loadUpdates()
                }
                else -> handleFailure(res, isSubmitting = true)
            }
        }
    }

    fun publishUpdate(updateId: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true, errorMessage = null, statusBannerMessage = null) }
            when (val res = repository.publishUpdate(updateId)) {
                is AdminApiResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            statusBannerMessage = "Published update v${res.data.versionName} (${res.data.versionCode})."
                        )
                    }
                    loadUpdates()
                }
                else -> handleFailure(res, isSubmitting = true)
            }
        }
    }

    fun unpublishUpdate(updateId: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true, errorMessage = null, statusBannerMessage = null) }
            when (val res = repository.unpublishUpdate(updateId)) {
                is AdminApiResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            statusBannerMessage = "Unpublished update v${res.data.versionName}."
                        )
                    }
                    loadUpdates()
                }
                else -> handleFailure(res, isSubmitting = true)
            }
        }
    }

    fun loadNotifications() {
        runProtectedLoad {
            repository.loadNotifications().also { res ->
                if (res is AdminApiResult.Success) {
                    _uiState.update { it.copy(notificationsData = res.data) }
                }
            }
        }
    }

    fun saveNotificationDraft(input: AdminNotificationDraftInput, onSaved: () -> Unit = {}) {
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true, errorMessage = null, statusBannerMessage = null) }
            when (val res = repository.saveNotificationDraft(input)) {
                is AdminApiResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            statusBannerMessage = "Saved draft notification \"${res.data.title}\". Not sent yet."
                        )
                    }
                    onSaved()
                    loadNotifications()
                }
                else -> handleFailure(res, isSubmitting = true)
            }
        }
    }

    fun publishNotification(notificationId: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true, errorMessage = null, statusBannerMessage = null) }
            when (val res = repository.publishNotification(notificationId)) {
                is AdminApiResult.Success -> {
                    val statusText = when (res.data.deliveryStatus) {
                        "SENT_FCM" -> "Notification published and dispatched via FCM."
                        "PENDING_FCM_CONFIG" -> "Published in Admin DB. FCM push is awaiting server & Android configuration."
                        else -> "Published (${res.data.deliveryStatus})."
                    }
                    _uiState.update {
                        it.copy(isSubmitting = false, statusBannerMessage = statusText)
                    }
                    loadNotifications()
                }
                else -> handleFailure(res, isSubmitting = true)
            }
        }
    }

    fun updateUserSearchQuery(query: String) {
        _uiState.update { it.copy(userSearchQuery = query) }
    }

    fun loadUsers(query: String = _uiState.value.userSearchQuery) {
        runProtectedLoad {
            repository.loadUsers(query).also { res ->
                if (res is AdminApiResult.Success) {
                    _uiState.update { it.copy(usersData = res.data) }
                }
            }
        }
    }

    fun loadAuditLogs() {
        runProtectedLoad {
            repository.loadAuditLogs().also { res ->
                if (res is AdminApiResult.Success) {
                    _uiState.update { it.copy(logsData = res.data) }
                }
            }
        }
    }

    fun updateInvoiceSearchQuery(query: String) {
        _uiState.update { it.copy(invoiceSearchQuery = query) }
    }

    fun selectInvoiceStatusFilter(status: String) {
        _uiState.update { it.copy(invoiceStatusFilter = status) }
        loadInvoices(_uiState.value.invoiceSearchQuery, status)
    }

    fun loadInvoices(
        query: String = _uiState.value.invoiceSearchQuery,
        statusFilter: String = _uiState.value.invoiceStatusFilter
    ) {
        runProtectedLoad {
            repository.loadInvoices(query, statusFilter).also { res ->
                if (res is AdminApiResult.Success) {
                    _uiState.update { it.copy(invoicesData = res.data) }
                }
            }
        }
    }

    fun openInvoiceDetail(invoiceId: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(busyInvoiceId = invoiceId, errorMessage = null) }
            when (val res = repository.loadInvoiceDetail(invoiceId)) {
                is AdminApiResult.Success -> _uiState.update {
                    it.copy(busyInvoiceId = null, selectedInvoiceDetail = res.data)
                }
                else -> {
                    _uiState.update { it.copy(busyInvoiceId = null) }
                    handleFailure(res, isSubmitting = false)
                }
            }
        }
    }

    fun dismissInvoiceDetail() {
        _uiState.update { it.copy(selectedInvoiceDetail = null) }
    }

    fun downloadInvoicePdf(
        invoice: AdminInvoiceSummary,
        onPdfBytes: (bytes: ByteArray, fileName: String) -> Unit
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(busyInvoiceId = invoice.invoiceId, errorMessage = null) }
            when (val res = repository.downloadInvoicePdf(invoice.invoiceId)) {
                is AdminApiResult.Success -> {
                    _uiState.update {
                        it.copy(
                            busyInvoiceId = null,
                            statusBannerMessage = "Invoice ${invoice.invoiceNumber} PDF downloaded."
                        )
                    }
                    onPdfBytes(res.data, "VEYRA-Invoice-${invoice.invoiceNumber}.pdf")
                }
                else -> {
                    _uiState.update { it.copy(busyInvoiceId = null) }
                    handleFailure(res, isSubmitting = false)
                }
            }
        }
    }

    fun downloadRefundPdf(
        invoiceId: String,
        invoiceNumber: String,
        refundId: String,
        onPdfBytes: (bytes: ByteArray, fileName: String) -> Unit
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(busyInvoiceId = invoiceId, errorMessage = null) }
            when (val res = repository.downloadRefundPdf(invoiceId, refundId)) {
                is AdminApiResult.Success -> {
                    _uiState.update {
                        it.copy(
                            busyInvoiceId = null,
                            statusBannerMessage = "Refund receipt PDF downloaded."
                        )
                    }
                    onPdfBytes(res.data, "VEYRA-Refund-$invoiceNumber-$refundId.pdf")
                }
                else -> {
                    _uiState.update { it.copy(busyInvoiceId = null) }
                    handleFailure(res, isSubmitting = false)
                }
            }
        }
    }

    fun resendInvoiceEmail(invoice: AdminInvoiceSummary) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(busyInvoiceId = invoice.invoiceId, errorMessage = null, statusBannerMessage = null)
            }
            when (val res = repository.resendInvoiceEmail(invoice.invoiceId)) {
                is AdminApiResult.Success -> {
                    val msg = if (res.data.ok) {
                        "Invoice ${invoice.invoiceNumber} email sent to ${invoice.customerEmail ?: "customer"}."
                    } else {
                        res.data.detail ?: "Email status: ${res.data.emailDeliveryStatus}."
                    }
                    _uiState.update { it.copy(busyInvoiceId = null, statusBannerMessage = msg) }
                    loadInvoices()
                }
                else -> {
                    _uiState.update { it.copy(busyInvoiceId = null) }
                    handleFailure(res, isSubmitting = true)
                }
            }
        }
    }

    private fun runProtectedLoad(block: suspend () -> AdminApiResult<*>) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val result = block()
            if (result is AdminApiResult.Success) {
                _uiState.update { it.copy(isLoading = false) }
            } else {
                handleFailure(result, isSubmitting = false)
            }
        }
    }

    private fun handleFailure(result: AdminApiResult<*>, isSubmitting: Boolean) {
        when (result) {
            is AdminApiResult.Unauthorized -> {
                lastVerifiedUid = null
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isSubmitting = false,
                        isSuperAdmin = false,
                        verifiedIdentity = null,
                        errorMessage = result.message
                    )
                }
            }
            is AdminApiResult.Forbidden -> {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isSubmitting = false,
                        isSuperAdmin = false,
                        verifiedIdentity = null,
                        errorMessage = result.message
                    )
                }
            }
            is AdminApiResult.NetworkError -> {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isSubmitting = false,
                        errorMessage = result.message
                    )
                }
            }
            is AdminApiResult.ServerError -> {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isSubmitting = false,
                        errorMessage = result.message
                    )
                }
            }
            is AdminApiResult.Success -> {
                _uiState.update {
                    if (isSubmitting) it.copy(isSubmitting = false) else it.copy(isLoading = false)
                }
            }
        }
    }

    class Factory(
        private val repository: AdminRepository = AdminRepository(),
        private val idTokenProvider: AdminIdTokenProvider = FirebaseAdminIdTokenProvider()
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return AdminViewModel(repository, idTokenProvider) as T
        }
    }

    companion object {
        private const val TAG = "VeyraAdmin"
    }
}
