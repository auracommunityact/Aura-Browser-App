package com.example.admin

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * HTTPS API client for the standalone VEYRA Super Admin Cloudflare Worker
 * (`https://veyra-admin-api.auralearning.workers.dev`).
 *
 * Security invariants:
 * - Never sends client-supplied role or admin flags.
 * - Never logs ID tokens or Admin session tokens.
 * - Strictly honors backend HTTP 401/403 authorization decisions.
 */
class AdminApiService(
    private val baseUrl: String = AdminConfig.BASE_URL,
    private val httpClient: OkHttpClient = defaultClient()
) {

    suspend fun authenticateWithIdToken(idToken: String): AdminApiResult<AdminAuthSession> =
        withContext(Dispatchers.IO) {
            val payload = JSONObject().put("id_token", idToken)
            val request = Request.Builder()
                .url(url(AdminConfig.ENDPOINT_AUTH_GOOGLE))
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                .header("Accept", "application/json")
                .build()
            execute(request) { json ->
                val sessionToken = json.optString("session_token").orEmpty()
                val adminObj = json.optJSONObject("admin")
                    ?: return@execute AdminApiResult.ServerError(
                        500,
                        "invalid_response",
                        "Missing admin identity in response."
                    )
                if (sessionToken.isBlank()) {
                    return@execute AdminApiResult.ServerError(
                        500,
                        "invalid_response",
                        "Missing session token in response."
                    )
                }
                AdminApiResult.Success(
                    AdminAuthSession(
                        sessionToken = sessionToken,
                        expiresAtIso = json.optString("expires_at"),
                        expiresInSeconds = json.optLong("expires_in_seconds", 1800L),
                        identity = parseIdentity(adminObj)
                    )
                )
            }
        }

    suspend fun fetchMe(sessionToken: String): AdminApiResult<AdminIdentity> =
        withContext(Dispatchers.IO) {
            val request = authorizedGet(AdminConfig.ENDPOINT_ADMIN_ME, sessionToken)
            execute(request) { json ->
                val adminObj = json.optJSONObject("admin")
                    ?: return@execute AdminApiResult.ServerError(
                        500,
                        "invalid_response",
                        "Missing admin profile."
                    )
                AdminApiResult.Success(parseIdentity(adminObj))
            }
        }

    suspend fun fetchDashboard(sessionToken: String): AdminApiResult<AdminDashboardData> =
        withContext(Dispatchers.IO) {
            val request = authorizedGet(AdminConfig.ENDPOINT_DASHBOARD, sessionToken)
            execute(request) { json ->
                val adminObj = json.optJSONObject("admin") ?: JSONObject()
                val appObj = json.optJSONObject("app_info") ?: JSONObject()
                val latestObj = appObj.optJSONObject("latest_published_update")
                val metricsObj = json.optJSONObject("metrics") ?: JSONObject()
                val integrationsObj = json.optJSONObject("integrations") ?: JSONObject()

                val services = mutableListOf<AdminServiceStatus>()
                val servicesArr = json.optJSONArray("services") ?: JSONArray()
                for (i in 0 until servicesArr.length()) {
                    val s = servicesArr.optJSONObject(i) ?: continue
                    services.add(
                        AdminServiceStatus(
                            service = s.optString("service"),
                            baseUrl = s.optStringOrNull("base_url"),
                            status = s.optString("status", "UNKNOWN"),
                            httpStatus = s.optIntOrNull("http_status"),
                            detail = s.optStringOrNull("detail")
                        )
                    )
                }

                AdminApiResult.Success(
                    AdminDashboardData(
                        generatedAtIso = json.optString("generated_at"),
                        identity = parseIdentity(adminObj),
                        appInfo = AdminAppVersionInfo(
                            currentVersionName = appObj.optString("current_version_name", "1.0.0"),
                            currentVersionCode = appObj.optInt("current_version_code", 1),
                            latestPublishedVersionName = latestObj?.optStringOrNull("version_name"),
                            latestPublishedVersionCode = latestObj?.optIntOrNull("version_code")
                        ),
                        metrics = AdminDashboardMetrics(
                            totalUsers = metricsObj.optIntOrNull("total_users"),
                            premiumSubscribers = metricsObj.optIntOrNull("premium_subscribers"),
                            usersSourceNote = metricsObj.optStringOrNull("users_source_note"),
                            indexedPages = metricsObj.optInt("indexed_pages", 0),
                            pendingSubmissions = metricsObj.optInt("pending_submissions", 0),
                            failedSubmissions = metricsObj.optInt("failed_submissions", 0),
                            totalSubmissions = metricsObj.optInt("total_submissions", 0),
                            publishedUpdates = metricsObj.optInt("published_updates", 0),
                            draftUpdates = metricsObj.optInt("draft_updates", 0),
                            publishedNotifications = metricsObj.optInt("published_notifications", 0),
                            draftNotifications = metricsObj.optInt("draft_notifications", 0)
                        ),
                        services = services,
                        integrations = AdminIntegrationsStatus(
                            webmasterOverrideConfigured = integrationsObj.optBoolean("webmaster_override_configured", false),
                            fcmConfigured = integrationsObj.optBoolean("fcm_configured", false),
                            usersDirectorySyncConfigured = integrationsObj.optBoolean("users_directory_sync_configured", false),
                            invoicingAdminConfigured = integrationsObj.optBoolean("invoicing_admin_configured", false)
                        ),
                        recentNotifications = parseNotificationList(json.optJSONArray("recent_notifications")),
                        recentActivity = parseAuditLogList(json.optJSONArray("recent_activity"))
                    )
                )
            }
        }

    suspend fun fetchWebmasterSites(sessionToken: String): AdminApiResult<AdminWebmasterSitesResponse> =
        withContext(Dispatchers.IO) {
            val request = authorizedGet(AdminConfig.ENDPOINT_WEBMASTER_SITES, sessionToken)
            execute(request) { json ->
                val sites = mutableListOf<AdminWebmasterSite>()
                val sitesArr = json.optJSONArray("sites") ?: JSONArray()
                for (i in 0 until sitesArr.length()) {
                    val o = sitesArr.optJSONObject(i) ?: continue
                    sites.add(
                        AdminWebmasterSite(
                            id = o.optString("id"),
                            targetType = o.optString("target_type"),
                            targetValue = o.optString("target_value"),
                            normalizedDomain = o.optString("normalized_domain"),
                            status = o.optString("status"),
                            upstreamStatusCode = o.optIntOrNull("upstream_status_code"),
                            upstreamMessage = o.optStringOrNull("upstream_message"),
                            lastAction = o.optString("last_action"),
                            requestedBy = o.optString("requested_by"),
                            createdAtIso = o.optStringOrNull("created_at"),
                            updatedAtIso = o.optStringOrNull("updated_at")
                        )
                    )
                }

                val history = mutableListOf<AdminWebmasterHistoryItem>()
                val histArr = json.optJSONArray("history") ?: JSONArray()
                for (i in 0 until histArr.length()) {
                    val o = histArr.optJSONObject(i) ?: continue
                    history.add(
                        AdminWebmasterHistoryItem(
                            id = o.optString("id"),
                            submissionId = o.optStringOrNull("submission_id"),
                            targetValue = o.optString("target_value"),
                            action = o.optString("action"),
                            resultStatus = o.optString("result_status"),
                            upstreamStatusCode = o.optIntOrNull("upstream_status_code"),
                            detail = o.optStringOrNull("detail"),
                            actorEmail = o.optString("actor_email"),
                            createdAtIso = o.optStringOrNull("created_at")
                        )
                    )
                }

                AdminApiResult.Success(
                    AdminWebmasterSitesResponse(
                        webmasterOverrideConfigured = json.optBoolean("webmaster_override_configured", false),
                        sites = sites,
                        history = history,
                        note = json.optStringOrNull("note")
                    )
                )
            }
        }

    suspend fun runWebmasterAction(
        sessionToken: String,
        action: String,
        domain: String? = null,
        urlValue: String? = null,
        bulkUrls: List<String>? = null
    ): AdminApiResult<AdminWebmasterActionResponse> = withContext(Dispatchers.IO) {
        val body = JSONObject().put("action", action)
        if (!domain.isNullOrBlank()) body.put("domain", domain.trim())
        if (!urlValue.isNullOrBlank()) body.put("url", urlValue.trim())
        if (!bulkUrls.isNullOrEmpty()) {
            val arr = JSONArray()
            bulkUrls.forEach { arr.put(it.trim()) }
            body.put("urls", arr)
        }
        val request = authorizedPost(AdminConfig.ENDPOINT_WEBMASTER_INDEX, sessionToken, body)
        execute(request) { json ->
            val results = mutableListOf<AdminWebmasterActionItemResult>()
            val arr = json.optJSONArray("results") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                results.add(
                    AdminWebmasterActionItemResult(
                        id = o.optString("id"),
                        targetType = o.optString("target_type"),
                        targetValue = o.optString("target_value"),
                        status = o.optString("status"),
                        upstreamStatusCode = o.optIntOrNull("upstream_status_code"),
                        message = o.optString("message"),
                        confirmedIndexed = o.optBoolean("confirmed_indexed", false)
                    )
                )
            }
            AdminApiResult.Success(
                AdminWebmasterActionResponse(
                    action = json.optString("action", action),
                    processed = json.optInt("processed", results.size),
                    results = results,
                    message = json.optStringOrNull("message")
                )
            )
        }
    }

    suspend fun fetchUpdates(sessionToken: String): AdminApiResult<AdminUpdatesListResponse> =
        withContext(Dispatchers.IO) {
            val request = authorizedGet(AdminConfig.ENDPOINT_UPDATES, sessionToken)
            execute(request) { json ->
                val updates = mutableListOf<AdminAppUpdateRecord>()
                val arr = json.optJSONArray("updates") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    updates.add(parseUpdate(o))
                }
                AdminApiResult.Success(
                    AdminUpdatesListResponse(
                        currentAppVersionName = json.optString("current_app_version_name", "1.0.0"),
                        currentAppVersionCode = json.optInt("current_app_version_code", 1),
                        updates = updates
                    )
                )
            }
        }

    suspend fun saveUpdateDraft(
        sessionToken: String,
        input: AdminUpdateDraftInput
    ): AdminApiResult<AdminAppUpdateRecord> = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("action", "save_draft")
            .put("version_name", input.versionName.trim())
            .put("version_code", input.versionCode)
            .put("release_notes", input.releaseNotes.trim())
            .put("apk_download_url", input.apkDownloadUrl.trim())
            .put("force_update", input.forceUpdate)
        if (!input.id.isNullOrBlank()) body.put("id", input.id)
        if (!input.sha256Checksum.isNullOrBlank()) body.put("sha256_checksum", input.sha256Checksum.trim())
        if (input.minSupportedVersionCode != null) {
            body.put("min_supported_version_code", input.minSupportedVersionCode)
        }
        val request = authorizedPost(AdminConfig.ENDPOINT_UPDATES, sessionToken, body)
        execute(request) { json ->
            val obj = json.optJSONObject("update")
                ?: return@execute AdminApiResult.ServerError(500, "invalid_response", "Missing update object.")
            AdminApiResult.Success(parseUpdate(obj))
        }
    }

    suspend fun publishUpdate(
        sessionToken: String,
        updateId: String
    ): AdminApiResult<AdminAppUpdateRecord> = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("action", "publish")
            .put("id", updateId)
            .put("confirm_publish", true)
        val request = authorizedPost(AdminConfig.ENDPOINT_UPDATES, sessionToken, body)
        execute(request) { json ->
            val obj = json.optJSONObject("update")
                ?: return@execute AdminApiResult.ServerError(500, "invalid_response", "Missing update object.")
            AdminApiResult.Success(parseUpdate(obj))
        }
    }

    suspend fun unpublishUpdate(
        sessionToken: String,
        updateId: String
    ): AdminApiResult<AdminAppUpdateRecord> = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("action", "unpublish")
            .put("id", updateId)
        val request = authorizedPost(AdminConfig.ENDPOINT_UPDATES, sessionToken, body)
        execute(request) { json ->
            val obj = json.optJSONObject("update")
                ?: return@execute AdminApiResult.ServerError(500, "invalid_response", "Missing update object.")
            AdminApiResult.Success(parseUpdate(obj))
        }
    }

    suspend fun fetchNotifications(sessionToken: String): AdminApiResult<AdminNotificationsListResponse> =
        withContext(Dispatchers.IO) {
            val request = authorizedGet(AdminConfig.ENDPOINT_NOTIFICATIONS, sessionToken)
            execute(request) { json ->
                val deliveries = mutableListOf<AdminNotificationDeliveryLog>()
                val dArr = json.optJSONArray("deliveries") ?: JSONArray()
                for (i in 0 until dArr.length()) {
                    val o = dArr.optJSONObject(i) ?: continue
                    deliveries.add(
                        AdminNotificationDeliveryLog(
                            id = o.optString("id"),
                            notificationId = o.optString("notification_id"),
                            channel = o.optString("channel"),
                            audience = o.optString("audience"),
                            status = o.optString("status"),
                            providerMessageId = o.optStringOrNull("provider_message_id"),
                            errorMessage = o.optStringOrNull("error_message"),
                            attemptedAtIso = o.optStringOrNull("attempted_at")
                        )
                    )
                }
                AdminApiResult.Success(
                    AdminNotificationsListResponse(
                        fcmConfigured = json.optBoolean("fcm_configured", false),
                        notifications = parseNotificationList(json.optJSONArray("notifications")),
                        deliveries = deliveries
                    )
                )
            }
        }

    suspend fun saveNotificationDraft(
        sessionToken: String,
        input: AdminNotificationDraftInput
    ): AdminApiResult<AdminNotificationRecord> = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("action", "save_draft")
            .put("title", input.title.trim())
            .put("message", input.message.trim())
            .put("category", input.category.apiValue)
            .put("audience", input.audience.apiValue)
        if (!input.actionUrl.isNullOrBlank()) body.put("action_url", input.actionUrl.trim())
        if (!input.idempotencyKey.isNullOrBlank()) body.put("idempotency_key", input.idempotencyKey.trim())
        val request = authorizedPost(AdminConfig.ENDPOINT_NOTIFICATIONS, sessionToken, body)
        execute(request) { json ->
            val obj = json.optJSONObject("notification")
                ?: return@execute AdminApiResult.ServerError(500, "invalid_response", "Missing notification object.")
            AdminApiResult.Success(parseNotification(obj))
        }
    }

    suspend fun publishNotification(
        sessionToken: String,
        notificationId: String
    ): AdminApiResult<AdminNotificationRecord> = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("action", "publish")
            .put("id", notificationId)
            .put("confirm_publish", true)
        val request = authorizedPost(AdminConfig.ENDPOINT_NOTIFICATIONS, sessionToken, body)
        execute(request) { json ->
            val obj = json.optJSONObject("notification")
                ?: return@execute AdminApiResult.ServerError(500, "invalid_response", "Missing notification object.")
            AdminApiResult.Success(parseNotification(obj))
        }
    }

    suspend fun fetchUsers(
        sessionToken: String,
        query: String = ""
    ): AdminApiResult<AdminUsersListResponse> = withContext(Dispatchers.IO) {
        val path = if (query.isBlank()) {
            AdminConfig.ENDPOINT_USERS
        } else {
            val encoded = URLEncoder.encode(query.trim(), Charsets.UTF_8.name())
            "${AdminConfig.ENDPOINT_USERS}?q=$encoded"
        }
        val request = authorizedGet(path, sessionToken)
        execute(request) { json ->
            val users = mutableListOf<AdminUserRecord>()
            val arr = json.optJSONArray("users") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                users.add(
                    AdminUserRecord(
                        userId = o.optString("user_id"),
                        email = o.optString("email"),
                        displayName = o.optStringOrNull("display_name"),
                        accountStatus = o.optString("account_status", "ACTIVE"),
                        isPremium = o.optBoolean("is_premium", false),
                        subscriptionPlan = o.optStringOrNull("subscription_plan"),
                        subscriptionStatus = o.optStringOrNull("subscription_status"),
                        registeredAtIso = o.optStringOrNull("registered_at"),
                        lastSeenAtIso = o.optStringOrNull("last_seen_at")
                    )
                )
            }
            AdminApiResult.Success(
                AdminUsersListResponse(
                    query = json.optStringOrNull("query"),
                    count = json.optInt("count", users.size),
                    readOnly = json.optBoolean("read_only", true),
                    source = json.optString("source", "empty"),
                    note = json.optStringOrNull("note"),
                    users = users
                )
            )
        }
    }

    suspend fun fetchAuditLogs(sessionToken: String): AdminApiResult<AdminAuditLogsResponse> =
        withContext(Dispatchers.IO) {
            val request = authorizedGet(AdminConfig.ENDPOINT_LOGS, sessionToken)
            execute(request) { json ->
                AdminApiResult.Success(
                    AdminAuditLogsResponse(
                        immutable = json.optBoolean("immutable", true),
                        count = json.optInt("count", 0),
                        logs = parseAuditLogList(json.optJSONArray("logs"))
                    )
                )
            }
        }

    suspend fun fetchInvoices(
        sessionToken: String,
        query: String = "",
        statusFilter: String = "ALL"
    ): AdminApiResult<AdminInvoicesListResponse> = withContext(Dispatchers.IO) {
        val params = mutableListOf<String>()
        if (query.isNotBlank()) {
            params.add("q=${URLEncoder.encode(query.trim(), Charsets.UTF_8.name())}")
        }
        val cleanStatus = statusFilter.trim().uppercase()
        if (cleanStatus.isNotEmpty() && cleanStatus != "ALL") {
            params.add("status=${URLEncoder.encode(cleanStatus, Charsets.UTF_8.name())}")
        }
        val path = if (params.isEmpty()) {
            AdminConfig.ENDPOINT_INVOICES
        } else {
            "${AdminConfig.ENDPOINT_INVOICES}?${params.joinToString("&")}"
        }
        val request = authorizedGet(path, sessionToken)
        execute(request) { json ->
            val list = mutableListOf<AdminInvoiceSummary>()
            val arr = json.optJSONArray("invoices") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                parseInvoiceSummary(o)?.let { list.add(it) }
            }
            AdminApiResult.Success(
                AdminInvoicesListResponse(
                    count = json.optInt("count", list.size),
                    query = json.optStringOrNull("query"),
                    statusFilter = json.optStringOrNull("status"),
                    invoices = list
                )
            )
        }
    }

    suspend fun fetchInvoiceDetail(
        sessionToken: String,
        invoiceId: String
    ): AdminApiResult<AdminInvoiceDetail> = withContext(Dispatchers.IO) {
        val request = authorizedGet(
            "${AdminConfig.ENDPOINT_INVOICES}/${URLEncoder.encode(invoiceId.trim(), Charsets.UTF_8.name())}",
            sessionToken
        )
        execute(request) { json ->
            val inv = json.optJSONObject("invoice")
                ?: return@execute AdminApiResult.ServerError(500, "invalid_response", "Missing invoice payload.")
            val customer = inv.optJSONObject("customer")
            val summary = AdminInvoiceSummary(
                invoiceId = inv.optString("invoice_id"),
                invoiceNumber = inv.optString("invoice_number"),
                orderNumber = inv.optString("order_number"),
                uid = inv.optStringOrNull("uid"),
                customerEmail = customer?.optStringOrNull("email"),
                customerName = customer?.optStringOrNull("name"),
                productName = inv.optString("product_name", "VEYRA Premium"),
                durationLabel = inv.optStringOrNull("duration_label"),
                amountSubunits = inv.optLong("total_subunits", 0L),
                finalCostSubunits = inv.optLong("final_cost_subunits", 0L),
                totalRefundSubunits = inv.optLong("total_refund_subunits", 0L),
                currency = inv.optString("currency", "INR"),
                status = inv.optString("status", "PENDING"),
                razorpayPaymentId = inv.optStringOrNull("razorpay_payment_id"),
                razorpayOrderId = inv.optStringOrNull("razorpay_order_id"),
                razorpaySubscriptionId = inv.optStringOrNull("razorpay_subscription_id"),
                paymentSource = inv.optString("payment_source", "Razorpay"),
                orderDateEpochMs = inv.optLong("order_date", 0L).takeIf { it > 0L },
                emailDeliveryStatus = inv.optString("email_delivery_status", "PENDING_EMAIL_CONFIG"),
                refundCount = inv.optJSONArray("refunds")?.length() ?: 0
            )
            val refunds = mutableListOf<AdminInvoiceRefundItem>()
            val rArr = inv.optJSONArray("refunds") ?: JSONArray()
            for (i in 0 until rArr.length()) {
                val r = rArr.optJSONObject(i) ?: continue
                refunds.add(
                    AdminInvoiceRefundItem(
                        refundId = r.optString("refund_id"),
                        refundNumber = r.optString("refund_number"),
                        amountSubunits = r.optLong("amount_subunits", 0L),
                        currency = r.optString("currency", summary.currency),
                        status = r.optString("status", "processed"),
                        refundedTo = r.optStringOrNull("refunded_to"),
                        createdAtEpochMs = r.optLong("created_at", 0L).takeIf { it > 0L }
                    )
                )
            }
            AdminApiResult.Success(
                AdminInvoiceDetail(
                    summary = summary,
                    billingAddress = customer?.optStringOrNull("billing_address"),
                    paymentLinkId = inv.optStringOrNull("payment_link_id"),
                    transactionReference = inv.optStringOrNull("transaction_reference"),
                    approvalStatus = inv.optStringOrNull("approval_status"),
                    taxLabel = inv.optStringOrNull("tax_label"),
                    taxAmountSubunits = inv.optLong("tax_amount_subunits", 0L),
                    refunds = refunds
                )
            )
        }
    }

    suspend fun downloadInvoicePdf(
        sessionToken: String,
        invoiceId: String
    ): AdminApiResult<ByteArray> = executePdfDownload(
        "${AdminConfig.ENDPOINT_INVOICES}/${URLEncoder.encode(invoiceId.trim(), Charsets.UTF_8.name())}/pdf",
        sessionToken
    )

    suspend fun downloadRefundPdf(
        sessionToken: String,
        invoiceId: String,
        refundId: String
    ): AdminApiResult<ByteArray> = executePdfDownload(
        "${AdminConfig.ENDPOINT_INVOICES}/${URLEncoder.encode(invoiceId.trim(), Charsets.UTF_8.name())}/refunds/${URLEncoder.encode(refundId.trim(), Charsets.UTF_8.name())}/pdf",
        sessionToken
    )

    suspend fun resendInvoiceEmail(
        sessionToken: String,
        invoiceId: String
    ): AdminApiResult<AdminInvoiceResendResult> = withContext(Dispatchers.IO) {
        val request = authorizedPost(
            "${AdminConfig.ENDPOINT_INVOICES}/${URLEncoder.encode(invoiceId.trim(), Charsets.UTF_8.name())}/resend",
            sessionToken,
            JSONObject()
        )
        execute(request) { json ->
            AdminApiResult.Success(
                AdminInvoiceResendResult(
                    ok = json.optBoolean("ok", false),
                    emailDeliveryStatus = json.optString("email_delivery_status", "PENDING_EMAIL_CONFIG"),
                    detail = json.optStringOrNull("detail")
                )
            )
        }
    }

    private suspend fun executePdfDownload(
        path: String,
        sessionToken: String
    ): AdminApiResult<ByteArray> = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url(path))
            .get()
            .header("Accept", "application/pdf")
            .header("Authorization", "Bearer $sessionToken")
            .build()
        try {
            httpClient.newCall(request).execute().use { response ->
                when {
                    response.isSuccessful -> {
                        val bytes = response.body?.bytes()
                            ?: return@use AdminApiResult.ServerError(502, "empty_pdf", "Empty PDF response.")
                        AdminApiResult.Success(bytes)
                    }
                    response.code == 401 -> AdminApiResult.Unauthorized("unauthorized", "Admin session expired.")
                    response.code == 403 -> AdminApiResult.Forbidden("forbidden", "Super Admin access required.")
                    else -> AdminApiResult.ServerError(response.code, "pdf_error", "Failed to download PDF (HTTP ${response.code}).")
                }
            }
        } catch (e: IOException) {
            Log.w(TAG, "Admin PDF download failed: ${e.javaClass.simpleName}")
            AdminApiResult.NetworkError("Unable to reach Admin API to download PDF.")
        } catch (e: Exception) {
            Log.w(TAG, "Admin PDF unexpected failure: ${e.javaClass.simpleName}")
            AdminApiResult.ServerError(500, "client_error", "Unexpected error downloading PDF.")
        }
    }

    private fun parseInvoiceSummary(o: JSONObject): AdminInvoiceSummary? {
        val id = o.optStringOrNull("invoice_id") ?: return null
        return AdminInvoiceSummary(
            invoiceId = id,
            invoiceNumber = o.optString("invoice_number", id),
            orderNumber = o.optString("order_number", id),
            uid = o.optStringOrNull("uid"),
            customerEmail = o.optStringOrNull("customer_email"),
            customerName = o.optStringOrNull("customer_name"),
            productName = o.optString("product_name", "VEYRA Premium"),
            durationLabel = o.optStringOrNull("duration_label"),
            amountSubunits = o.optLong("amount_subunits", 0L),
            finalCostSubunits = o.optLong("final_cost_subunits", 0L),
            totalRefundSubunits = o.optLong("total_refund_subunits", 0L),
            currency = o.optString("currency", "INR"),
            status = o.optString("status", "PENDING"),
            razorpayPaymentId = o.optStringOrNull("razorpay_payment_id"),
            razorpayOrderId = o.optStringOrNull("razorpay_order_id"),
            razorpaySubscriptionId = o.optStringOrNull("razorpay_subscription_id"),
            paymentSource = o.optString("payment_source", "Razorpay"),
            orderDateEpochMs = o.optLong("order_date", 0L).takeIf { it > 0L },
            emailDeliveryStatus = o.optString("email_delivery_status", "PENDING_EMAIL_CONFIG"),
            refundCount = o.optInt("refund_count", 0)
        )
    }

    private fun url(path: String): String = "${baseUrl.trimEnd('/')}$path"

    private fun authorizedGet(path: String, sessionToken: String): Request =
        Request.Builder()
            .url(url(path))
            .get()
            .header("Accept", "application/json")
            .header("Authorization", "Bearer $sessionToken")
            .build()

    private fun authorizedPost(path: String, sessionToken: String, body: JSONObject): Request =
        Request.Builder()
            .url(url(path))
            .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
            .header("Accept", "application/json")
            .header("Authorization", "Bearer $sessionToken")
            .build()

    private fun <T> execute(
        request: Request,
        parser: (JSONObject) -> AdminApiResult<T>
    ): AdminApiResult<T> {
        return try {
            httpClient.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                val json = try {
                    if (rawBody.isBlank()) JSONObject() else JSONObject(rawBody)
                } catch (_: Exception) {
                    JSONObject()
                }
                if (response.isSuccessful) {
                    return parser(json)
                }
                val code = json.optString("error", "http_${response.code}")
                val message = json.optString(
                    "message",
                    "Admin API request failed (HTTP ${response.code})."
                )
                Log.w(TAG, "Admin API error path=${request.url.encodedPath} http=${response.code} code=$code")
                when (response.code) {
                    401 -> AdminApiResult.Unauthorized(code, message)
                    403 -> AdminApiResult.Forbidden(code, message)
                    else -> AdminApiResult.ServerError(response.code, code, message)
                }
            }
        } catch (e: IOException) {
            Log.w(TAG, "Admin API IO failure path=${request.url.encodedPath} err=${e.javaClass.simpleName}")
            AdminApiResult.NetworkError("Unable to reach Admin API. Check your connection and try again.")
        } catch (e: Exception) {
            Log.w(TAG, "Admin API unexpected error path=${request.url.encodedPath} err=${e.javaClass.simpleName}")
            AdminApiResult.ServerError(500, "client_error", "Unexpected response from Admin API.")
        }
    }

    private fun parseIdentity(obj: JSONObject): AdminIdentity = AdminIdentity(
        email = obj.optString("email"),
        role = obj.optString("role"),
        organization = obj.optString("organization", AdminConfig.DEFAULT_ORGANIZATION),
        uid = obj.optStringOrNull("uid"),
        authProvider = obj.optStringOrNull("auth_provider"),
        sessionId = obj.optStringOrNull("session_id"),
        expiresAtIso = obj.optStringOrNull("expires_at")
    )

    private fun parseUpdate(o: JSONObject): AdminAppUpdateRecord = AdminAppUpdateRecord(
        id = o.optString("id"),
        versionName = o.optString("version_name"),
        versionCode = o.optInt("version_code", 0),
        releaseNotes = o.optString("release_notes"),
        apkDownloadUrl = o.optString("apk_download_url"),
        sha256Checksum = o.optStringOrNull("sha256_checksum"),
        forceUpdate = o.optBoolean("force_update", false),
        minSupportedVersionCode = o.optIntOrNull("min_supported_version_code"),
        status = o.optString("status", "DRAFT"),
        createdBy = o.optString("created_by"),
        publishedBy = o.optStringOrNull("published_by"),
        createdAtIso = o.optStringOrNull("created_at"),
        updatedAtIso = o.optStringOrNull("updated_at"),
        publishedAtIso = o.optStringOrNull("published_at")
    )

    private fun parseNotification(o: JSONObject): AdminNotificationRecord = AdminNotificationRecord(
        id = o.optString("id"),
        title = o.optString("title"),
        message = o.optString("message"),
        category = AdminNotificationCategory.fromApi(o.optString("category")),
        audience = AdminNotificationAudience.fromApi(o.optString("audience")),
        actionUrl = o.optStringOrNull("action_url"),
        status = o.optString("status", "DRAFT"),
        deliveryStatus = o.optString("delivery_status", "NOT_SENT"),
        deliveryDetail = o.optStringOrNull("delivery_detail"),
        createdBy = o.optStringOrNull("created_by"),
        publishedBy = o.optStringOrNull("published_by"),
        createdAtIso = o.optStringOrNull("created_at"),
        updatedAtIso = o.optStringOrNull("updated_at"),
        publishedAtIso = o.optStringOrNull("published_at")
    )

    private fun parseNotificationList(arr: JSONArray?): List<AdminNotificationRecord> {
        if (arr == null) return emptyList()
        val list = mutableListOf<AdminNotificationRecord>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            list.add(parseNotification(o))
        }
        return list
    }

    private fun parseAuditLogList(arr: JSONArray?): List<AdminAuditLogEntry> {
        if (arr == null) return emptyList()
        val list = mutableListOf<AdminAuditLogEntry>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            list.add(
                AdminAuditLogEntry(
                    id = o.optString("id"),
                    actorEmail = o.optString("actor_email"),
                    actorRole = o.optString("actor_role", AdminConfig.ROLE_SUPER_ADMIN),
                    action = o.optString("action"),
                    targetType = o.optStringOrNull("target_type"),
                    targetId = o.optStringOrNull("target_id"),
                    outcome = o.optString("outcome", "SUCCESS"),
                    summary = o.optString("summary"),
                    createdAtIso = o.optStringOrNull("created_at")
                )
            )
        }
        return list
    }

    private fun JSONObject.optStringOrNull(key: String): String? {
        if (isNull(key)) return null
        val value = optString(key)
        return value.takeIf { it.isNotBlank() && it != "null" }
    }

    private fun JSONObject.optIntOrNull(key: String): Int? {
        if (isNull(key) || !has(key)) return null
        return optInt(key)
    }

    companion object {
        private const val TAG = "VeyraAdmin"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        private fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .build()
    }
}
