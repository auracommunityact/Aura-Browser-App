package com.example.veyrasearch.data

import android.content.Context
import android.content.SharedPreferences
import com.example.R
import com.example.veyrasearch.model.CrawlJobItem
import com.example.veyrasearch.model.CrawlLogItem
import com.example.veyrasearch.model.IndexedPageItem
import com.example.veyrasearch.model.RemovalRequestItem
import com.example.veyrasearch.model.SubmittedWebsiteRecord
import com.example.veyrasearch.model.WebmasterErrorCode
import com.example.veyrasearch.model.WebmasterSitemapItem
import com.example.veyrasearch.model.WebmasterVerificationMethod
import com.example.veyrasearch.model.WebmasterVerificationStatus
import com.example.veyrasearch.model.WebsiteVerificationLogItem
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID

/**
 * Keeps generated plaintext verification tokens strictly on-device keyed by (ownerUid, websiteId).
 * Only SHA-256 hashes (`verificationTokenHash`) are written to Cloud Firestore.
 */
interface WebmasterTokenVault {
    fun saveToken(uid: String, websiteId: String, rawToken: String)
    fun getToken(uid: String, websiteId: String): String?
    fun deleteToken(uid: String, websiteId: String)
}

class SharedPrefsWebmasterTokenVault(
    private val prefs: SharedPreferences
) : WebmasterTokenVault {
    constructor(context: Context) : this(
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    )

    override fun saveToken(uid: String, websiteId: String, rawToken: String) {
        prefs.edit().putString(key(uid, websiteId), rawToken).apply()
    }

    override fun getToken(uid: String, websiteId: String): String? {
        return prefs.getString(key(uid, websiteId), null)?.takeIf { it.isNotBlank() }
    }

    override fun deleteToken(uid: String, websiteId: String) {
        prefs.edit().remove(key(uid, websiteId)).apply()
    }

    private fun key(uid: String, websiteId: String): String = "wtok_${uid}_${websiteId}"

    private companion object {
        const val PREFS_NAME = "veyra_webmaster_token_vault"
    }
}

class WebmasterRegistrationException(
    val code: WebmasterErrorCode,
    override val message: String,
    cause: Throwable? = null
) : IllegalStateException(message, cause)

sealed interface WebmasterRegistrationOutcome {
    data class Created(
        val website: SubmittedWebsiteRecord,
        val message: String
    ) : WebmasterRegistrationOutcome

    data class AlreadyVerifiedByYou(
        val website: SubmittedWebsiteRecord,
        val code: WebmasterErrorCode = WebmasterErrorCode.DOMAIN_ALREADY_VERIFIED_BY_YOU,
        val message: String
    ) : WebmasterRegistrationOutcome

    data class PendingVerificationExists(
        val website: SubmittedWebsiteRecord,
        val code: WebmasterErrorCode = WebmasterErrorCode.PENDING_VERIFICATION_EXISTS,
        val tokenRegenerated: Boolean,
        val message: String
    ) : WebmasterRegistrationOutcome

    data class Failure(
        val code: WebmasterErrorCode,
        val message: String,
        val cause: Throwable? = null
    ) : WebmasterRegistrationOutcome
}

interface CloudWebmasterDataSource {
    val isBackendWorkerConfigured: Boolean
    fun observeWebsites(uid: String): Flow<List<SubmittedWebsiteRecord>>
    fun observeVerifications(uid: String): Flow<List<WebsiteVerificationLogItem>>
    fun observeSitemaps(uid: String): Flow<List<WebmasterSitemapItem>>
    fun observeIndexedPages(uid: String): Flow<List<IndexedPageItem>>
    fun observeCrawlJobs(uid: String): Flow<List<CrawlJobItem>>
    fun observeCrawlLogs(uid: String): Flow<List<CrawlLogItem>>
    fun observeRemovalRequests(uid: String): Flow<List<RemovalRequestItem>>

    suspend fun registerWebsite(
        domainInput: String,
        method: WebmasterVerificationMethod
    ): WebmasterRegistrationOutcome {
        return submitWebsite(domainInput, method).fold(
            onSuccess = { site ->
                if (site.isVerified) {
                    WebmasterRegistrationOutcome.AlreadyVerifiedByYou(
                        website = site,
                        message = "You already own and verified ${site.domain}."
                    )
                } else {
                    WebmasterRegistrationOutcome.Created(
                        website = site,
                        message = "Website ${site.domain} saved (Pending verification). Place the token below and tap Verify."
                    )
                }
            },
            onFailure = { err ->
                val regEx = err as? WebmasterRegistrationException
                WebmasterRegistrationOutcome.Failure(
                    code = regEx?.code ?: WebmasterErrorCode.REGISTRATION_FAILED,
                    message = err.message ?: "Unable to submit website.",
                    cause = err
                )
            }
        )
    }

    suspend fun submitWebsite(
        domainInput: String,
        method: WebmasterVerificationMethod
    ): Result<SubmittedWebsiteRecord>

    suspend fun updateVerificationMethod(
        websiteId: String,
        method: WebmasterVerificationMethod
    ): Result<Unit>

    suspend fun regenerateVerificationToken(websiteId: String): Result<String>

    suspend fun saveSitemapDraftUrl(
        websiteId: String,
        domain: String,
        rawSitemapUrl: String
    ): Result<String>

    suspend fun verifyWebsiteLive(
        websiteId: String,
        method: WebmasterVerificationMethod
    ): WebmasterBackendResult<VerifyWebsiteServerResponse>

    suspend fun discoverSitemapsLive(
        websiteId: String,
        sitemapUrl: String?
    ): WebmasterBackendResult<SitemapDiscoveryServerResponse>

    suspend fun requestCrawlLive(
        websiteId: String,
        targetUrl: String
    ): WebmasterBackendResult<UrlInspectionServerResponse>

    suspend fun inspectUrlLive(
        websiteId: String,
        targetUrl: String
    ): WebmasterBackendResult<UrlInspectionServerResponse>

    suspend fun runCrawlLive(
        websiteId: String,
        maxJobs: Int = 5
    ): WebmasterBackendResult<CrawlRunServerResponse> =
        WebmasterBackendResult.WorkerNotConfigured("Crawler processor endpoint is not available.")

    suspend fun retryFailedLive(
        websiteId: String
    ): WebmasterBackendResult<RetryFailedServerResponse> =
        WebmasterBackendResult.WorkerNotConfigured("Retry failed jobs endpoint is not available.")

    suspend fun fetchWebsiteStatsLive(
        websiteId: String
    ): WebmasterBackendResult<WebsiteStatsServerResponse> =
        WebmasterBackendResult.WorkerNotConfigured("Website stats endpoint is not available.")

    suspend fun submitRemovalRequest(
        websiteId: String,
        domain: String,
        rawTargetUrl: String,
        reason: String
    ): Result<RemovalRequestItem>
}

/**
 * Production Cloud Firestore Webmaster Repository targeting ONLY the provisioned enterprise
 * database ID (`R.string.firestore_database_id`).
 *
 * Security invariants:
 * - Every query explicitly filters `.whereEqualTo("ownerUid", uid)` matching `firestore.rules`.
 * - Never writes `verifiedAt`, `verificationStatus = VERIFIED`, `indexed_pages`, or `crawl_jobs`
 *   from the Android client.
 * - Uses `FieldValue.serverTimestamp()` for `createdAt` / `updatedAt`.
 * - Uses `DocumentSnapshot.ServerTimestampBehavior.ESTIMATE` on real-time snapshots.
 */
class FirestoreWebmasterRepository(
    private val db: FirebaseFirestore,
    private val tokenVault: WebmasterTokenVault,
    private val backendClient: WebmasterBackendClient = WebmasterBackendClient(),
    private val auth: FirebaseAuth = Firebase.auth
) : CloudWebmasterDataSource {

    constructor(context: Context) : this(
        db = FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        ),
        tokenVault = SharedPrefsWebmasterTokenVault(context),
        backendClient = WebmasterBackendClient(),
        auth = Firebase.auth
    )

    override val isBackendWorkerConfigured: Boolean
        get() = backendClient.isConfigured

    private fun requireUid(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("Sign in with Firebase Auth before accessing Webmaster Console.")
    }

    private suspend fun requireIdToken(): String {
        val user = auth.currentUser
            ?: throw IllegalStateException("Sign in with Firebase Auth first.")
        val result = user.getIdToken(false).await()
        return result.token?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Unable to obtain Firebase ID token.")
    }

    override fun observeWebsites(uid: String): Flow<List<SubmittedWebsiteRecord>> {
        if (uid.isBlank()) return flow { emit(emptyList()) }
        val path = "websites"
        return db.collection(path)
            .whereEqualTo("ownerUid", uid)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(
                    FirestoreWebsiteDoc::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ).map { doc ->
                    doc.toSubmittedWebsiteRecord(uid)
                }.sortedByDescending { it.createdAtEpochMs ?: 0L }
            }
            .wrapFirestoreFlowErrors(uid, path)
    }

    private fun FirestoreWebsiteDoc.toSubmittedWebsiteRecord(uid: String): SubmittedWebsiteRecord {
        val status = WebmasterVerificationStatus.fromRaw(verificationStatus)
        val method = WebmasterVerificationMethod.fromRaw(verificationMethod)
        val localToken = tokenVault.getToken(uid, websiteId).orEmpty()
        val resolvedStatusSummary = when (status) {
            WebmasterVerificationStatus.VERIFIED -> "Verified"
            WebmasterVerificationStatus.VERIFICATION_FAILED ->
                verificationFailureReason?.takeIf { it.isNotBlank() }
                    ?: "Verification failed"
            WebmasterVerificationStatus.PENDING_VERIFICATION -> "Pending verification"
        }
        return SubmittedWebsiteRecord(
            id = websiteId,
            domain = domain.ifBlank { normalizedDomain },
            verificationToken = localToken,
            selectedMethod = method,
            isVerified = status == WebmasterVerificationStatus.VERIFIED,
            backendStatus = resolvedStatusSummary,
            sitemapUrl = sitemapUrl,
            robotsStatus = robotsStatus?.takeIf { it.isNotBlank() }
                ?: "Not fetched yet ($robotsUrl)",
            indexedPagesCount = null,
            crawlHistoryNote = sitemapDiscoveryStatus ?: "No crawl jobs recorded yet",
            ownerUid = ownerUid,
            verificationStatus = status,
            verificationTokenHash = verificationTokenHash,
            robotsUrl = robotsUrl,
            crawlDelaySeconds = crawlDelaySeconds?.toInt(),
            sitemapDiscoveryStatus = sitemapDiscoveryStatus ?: "Not submitted",
            verificationFailureReason = verificationFailureReason,
            createdAtEpochMs = createdAt?.toDate()?.time,
            verifiedAtEpochMs = verifiedAt?.toDate()?.time,
            lastCrawledAtEpochMs = lastCrawledAt?.toDate()?.time,
            hasLocalRawToken = localToken.isNotBlank()
        )
    }

    override fun observeVerifications(uid: String): Flow<List<WebsiteVerificationLogItem>> {
        if (uid.isBlank()) return flow { emit(emptyList()) }
        val path = "website_verifications"
        return db.collection(path)
            .whereEqualTo("ownerUid", uid)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(
                    FirestoreVerificationDoc::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ).map { doc ->
                    WebsiteVerificationLogItem(
                        verificationId = doc.verificationId,
                        websiteId = doc.websiteId,
                        normalizedDomain = doc.normalizedDomain,
                        method = WebmasterVerificationMethod.fromRaw(doc.method),
                        status = doc.status,
                        reason = doc.reason,
                        checkedAtEpochMs = doc.checkedAt?.toDate()?.time
                    )
                }.sortedByDescending { it.checkedAtEpochMs ?: 0L }
            }
            .wrapFirestoreFlowErrors(uid, path)
    }

    override fun observeSitemaps(uid: String): Flow<List<WebmasterSitemapItem>> {
        if (uid.isBlank()) return flow { emit(emptyList()) }
        val path = "sitemaps"
        return db.collection(path)
            .whereEqualTo("ownerUid", uid)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(
                    FirestoreSitemapDoc::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ).map { doc ->
                    WebmasterSitemapItem(
                        sitemapId = doc.sitemapId,
                        websiteId = doc.websiteId,
                        normalizedDomain = doc.normalizedDomain,
                        sitemapUrl = doc.sitemapUrl,
                        kind = doc.kind,
                        discoveryStatus = doc.discoveryStatus,
                        discoveredUrlCount = doc.discoveredUrlCount.toInt(),
                        childSitemapCount = doc.childSitemapCount.toInt(),
                        errorMessage = doc.errorMessage
                    )
                }
            }
            .wrapFirestoreFlowErrors(uid, path)
    }

    override fun observeIndexedPages(uid: String): Flow<List<IndexedPageItem>> {
        if (uid.isBlank()) return flow { emit(emptyList()) }
        val path = "indexed_pages"
        return db.collection(path)
            .whereEqualTo("ownerUid", uid)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(
                    FirestoreIndexedPageDoc::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ).map { doc ->
                    IndexedPageItem(
                        pageId = doc.pageId,
                        websiteId = doc.websiteId,
                        url = doc.url,
                        canonicalUrl = doc.canonicalUrl,
                        title = doc.title,
                        status = doc.status,
                        robotsAllowed = doc.robotsAllowed,
                        httpStatus = doc.httpStatus?.toInt(),
                        reason = doc.reason
                    )
                }
            }
            .wrapFirestoreFlowErrors(uid, path)
    }

    override fun observeCrawlJobs(uid: String): Flow<List<CrawlJobItem>> {
        if (uid.isBlank()) return flow { emit(emptyList()) }
        val path = "crawl_jobs"
        return db.collection(path)
            .whereEqualTo("ownerUid", uid)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(
                    FirestoreCrawlJobDoc::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ).map { doc ->
                    CrawlJobItem(
                        jobId = doc.jobId,
                        websiteId = doc.websiteId,
                        targetUrl = doc.targetUrl,
                        source = doc.source,
                        status = doc.status,
                        robotsAllowed = doc.robotsAllowed,
                        note = doc.note
                    )
                }
            }
            .wrapFirestoreFlowErrors(uid, path)
    }

    override fun observeCrawlLogs(uid: String): Flow<List<CrawlLogItem>> {
        if (uid.isBlank()) return flow { emit(emptyList()) }
        val path = "crawl_logs"
        return db.collection(path)
            .whereEqualTo("ownerUid", uid)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(
                    FirestoreCrawlLogDoc::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ).map { doc ->
                    CrawlLogItem(
                        logId = doc.logId,
                        websiteId = doc.websiteId,
                        eventType = doc.eventType,
                        targetUrl = doc.targetUrl,
                        status = doc.status,
                        message = doc.message,
                        createdAtEpochMs = doc.createdAt?.toDate()?.time
                    )
                }.sortedByDescending { it.createdAtEpochMs ?: 0L }
            }
            .wrapFirestoreFlowErrors(uid, path)
    }

    override fun observeRemovalRequests(uid: String): Flow<List<RemovalRequestItem>> {
        if (uid.isBlank()) return flow { emit(emptyList()) }
        val path = "removal_requests"
        return db.collection(path)
            .whereEqualTo("ownerUid", uid)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(
                    FirestoreRemovalRequestDoc::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ).map { doc ->
                    RemovalRequestItem(
                        requestId = doc.requestId,
                        websiteId = doc.websiteId,
                        targetUrl = doc.targetUrl,
                        reason = doc.reason,
                        status = doc.status,
                        createdAtEpochMs = doc.createdAt?.toDate()?.time
                    )
                }.sortedByDescending { it.createdAtEpochMs ?: 0L }
            }
            .wrapFirestoreFlowErrors(uid, path)
    }

    override suspend fun registerWebsite(
        domainInput: String,
        method: WebmasterVerificationMethod
    ): WebmasterRegistrationOutcome {
        val currentUser = auth.currentUser
        val uid = currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: return WebmasterRegistrationOutcome.Failure(
                code = WebmasterErrorCode.AUTH_REQUIRED,
                message = "Sign in with Firebase Auth before registering a website domain."
            )

        val normalizedDomain = WebmasterDomainNormalizer.normalizeDomain(domainInput)
            ?: return WebmasterRegistrationOutcome.Failure(
                code = WebmasterErrorCode.INVALID_DOMAIN,
                message = "Enter a valid public domain such as example.org or docs.example.org (IPs and localhost are blocked)."
            )

        val websiteId = WebmasterDomainNormalizer.deterministicWebsiteId(normalizedDomain)
        val localRawToken = tokenVault.getToken(uid, websiteId)
        val localTokenHash = localRawToken?.let { WebmasterTokenCrypto.sha256Hex(it) }
        val freshRawToken = WebmasterTokenCrypto.generateVerificationToken()
        val freshTokenHash = WebmasterTokenCrypto.sha256Hex(freshRawToken)

        if (backendClient.isConfigured) {
            val idToken = runCatching { requireIdToken() }.getOrElse { err ->
                if (err is CancellationException) throw err
                return WebmasterRegistrationOutcome.Failure(
                    code = WebmasterErrorCode.AUTH_REQUIRED,
                    message = "Your Firebase Auth session could not be verified. Sign in again and retry.",
                    cause = err
                )
            }

            when (
                val res = backendClient.registerWebsite(
                    firebaseIdToken = idToken,
                    normalizedDomain = normalizedDomain,
                    method = method,
                    verificationTokenHash = freshTokenHash,
                    existingTokenHash = localTokenHash,
                    regenerateToken = false
                )
            ) {
                is WebmasterBackendResult.Success -> {
                    val data = res.data
                    val w = data.website
                    val resolvedId = w.websiteId.ifBlank { websiteId }
                    val status = WebmasterVerificationStatus.fromRaw(w.verificationStatus)
                    val resolvedMethod = WebmasterVerificationMethod.fromRaw(w.verificationMethod)
                    val effectiveToken = when {
                        !data.generatedVerificationToken.isNullOrBlank() -> {
                            tokenVault.saveToken(uid, resolvedId, data.generatedVerificationToken)
                            data.generatedVerificationToken
                        }
                        data.tokenRotated -> {
                            tokenVault.saveToken(uid, resolvedId, freshRawToken)
                            freshRawToken
                        }
                        else -> localRawToken.orEmpty()
                    }
                    val record = SubmittedWebsiteRecord(
                        id = resolvedId,
                        domain = w.domain.ifBlank { normalizedDomain },
                        verificationToken = effectiveToken,
                        selectedMethod = resolvedMethod,
                        isVerified = status == WebmasterVerificationStatus.VERIFIED,
                        backendStatus = when (status) {
                            WebmasterVerificationStatus.VERIFIED -> "Verified"
                            WebmasterVerificationStatus.VERIFICATION_FAILED ->
                                w.verificationFailureReason ?: "Verification failed"
                            WebmasterVerificationStatus.PENDING_VERIFICATION -> "Pending verification"
                        },
                        sitemapUrl = w.sitemapUrl,
                        robotsStatus = w.robotsStatus ?: "Not fetched yet (${w.robotsUrl})",
                        crawlHistoryNote = w.sitemapDiscoveryStatus ?: "No crawl jobs recorded yet",
                        ownerUid = uid,
                        verificationStatus = status,
                        robotsUrl = w.robotsUrl,
                        crawlDelaySeconds = w.crawlDelaySeconds,
                        sitemapDiscoveryStatus = w.sitemapDiscoveryStatus ?: "Not submitted",
                        verificationFailureReason = w.verificationFailureReason,
                        hasLocalRawToken = effectiveToken.isNotBlank()
                    )
                    return when (WebmasterErrorCode.fromRaw(data.code)) {
                        WebmasterErrorCode.DOMAIN_ALREADY_VERIFIED_BY_YOU ->
                            WebmasterRegistrationOutcome.AlreadyVerifiedByYou(
                                website = record,
                                message = data.message
                            )
                        WebmasterErrorCode.PENDING_VERIFICATION_EXISTS ->
                            WebmasterRegistrationOutcome.PendingVerificationExists(
                                website = record,
                                tokenRegenerated = data.tokenRotated,
                                message = data.message
                            )
                        else ->
                            WebmasterRegistrationOutcome.Created(
                                website = record,
                                message = data.message
                            )
                    }
                }

                is WebmasterBackendResult.Failure -> {
                    val mappedCode = WebmasterErrorCode.fromRaw(res.errorCode) ?: when (res.httpCode) {
                        401 -> WebmasterErrorCode.AUTH_REQUIRED
                        403 -> WebmasterErrorCode.PERMISSION_DENIED
                        409 -> WebmasterErrorCode.DOMAIN_ALREADY_CLAIMED
                        400 -> WebmasterErrorCode.INVALID_DOMAIN
                        else -> WebmasterErrorCode.REGISTRATION_FAILED
                    }
                    return WebmasterRegistrationOutcome.Failure(
                        code = mappedCode,
                        message = res.message
                    )
                }

                is WebmasterBackendResult.WorkerNotConfigured -> {
                    // Fall through to direct Firestore registration
                }
            }
        }

        return registerWebsiteDirectFirestore(
            uid = uid,
            normalizedDomain = normalizedDomain,
            websiteId = websiteId,
            method = method,
            freshRawToken = freshRawToken,
            freshTokenHash = freshTokenHash
        )
    }

    override suspend fun submitWebsite(
        domainInput: String,
        method: WebmasterVerificationMethod
    ): Result<SubmittedWebsiteRecord> {
        return when (val outcome = registerWebsite(domainInput, method)) {
            is WebmasterRegistrationOutcome.Created -> Result.success(outcome.website)
            is WebmasterRegistrationOutcome.AlreadyVerifiedByYou -> Result.success(outcome.website)
            is WebmasterRegistrationOutcome.PendingVerificationExists -> Result.success(outcome.website)
            is WebmasterRegistrationOutcome.Failure -> Result.failure(
                WebmasterRegistrationException(outcome.code, outcome.message, outcome.cause)
            )
        }
    }

    private suspend fun registerWebsiteDirectFirestore(
        uid: String,
        normalizedDomain: String,
        websiteId: String,
        method: WebmasterVerificationMethod,
        freshRawToken: String,
        freshTokenHash: String
    ): WebmasterRegistrationOutcome {
        val docPath = "websites/$websiteId"
        val docRef = db.collection("websites").document(websiteId)

        // 1. Check caller's own websites collection first (single-field index, matches security rules).
        val ownQueryResult = runCatching {
            db.collection("websites")
                .whereEqualTo("ownerUid", uid)
                .get()
                .await()
        }
        ownQueryResult.exceptionOrNull()?.let { err ->
            if (err is CancellationException) throw err
        }

        val ownMatchedDoc = ownQueryResult.getOrNull()?.documents
            ?.firstOrNull { snap ->
                snap.id == websiteId ||
                    snap.getString("normalizedDomain").equals(normalizedDomain, ignoreCase = true)
            }
            ?.toObject(FirestoreWebsiteDoc::class.java)

        if (ownMatchedDoc != null) {
            return continueOwnWebsiteRegistration(
                uid = uid,
                existingDoc = ownMatchedDoc,
                method = method,
                freshRawToken = freshRawToken,
                freshTokenHash = freshTokenHash
            )
        }

        // 2. Check deterministic websiteId directly to detect another-owner claim vs unclaimed doc.
        val existingDocResult = runCatching { docRef.get().await() }
        if (existingDocResult.isFailure) {
            val err = existingDocResult.exceptionOrNull()!!
            if (err is CancellationException) throw err
            return mapDirectFirestoreFailure(
                exception = err,
                operationType = FirestoreOperationType.GET,
                docPath = docPath,
                normalizedDomain = normalizedDomain,
                callerCanListOwnWebsites = ownQueryResult.isSuccess
            )
        }

        val existingSnap = existingDocResult.getOrThrow()
        if (existingSnap.exists()) {
            val parsed = existingSnap.toObject(FirestoreWebsiteDoc::class.java)
            if (parsed != null && parsed.ownerUid == uid) {
                return continueOwnWebsiteRegistration(
                    uid = uid,
                    existingDoc = parsed,
                    method = method,
                    freshRawToken = freshRawToken,
                    freshTokenHash = freshTokenHash
                )
            }
            return WebmasterRegistrationOutcome.Failure(
                code = WebmasterErrorCode.DOMAIN_ALREADY_CLAIMED,
                message = "$normalizedDomain is already claimed by another owner."
            )
        }

        // 3. Create atomically via Firestore transaction to guard against concurrent duplicates.
        val robotsUrl = "https://$normalizedDomain/robots.txt"
        val payload = mapOf(
            "websiteId" to websiteId,
            "ownerUid" to uid,
            "domain" to normalizedDomain,
            "normalizedDomain" to normalizedDomain,
            "verificationStatus" to WebmasterVerificationStatus.PENDING_VERIFICATION.firestoreValue,
            "verificationMethod" to method.name,
            "verificationTokenHash" to freshTokenHash,
            "robotsUrl" to robotsUrl,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )

        return try {
            val existingWinner = db.runTransaction<FirestoreWebsiteDoc?> { transaction ->
                val snap = transaction.get(docRef)
                if (snap.exists()) {
                    snap.toObject(FirestoreWebsiteDoc::class.java)
                } else {
                    transaction.set(docRef, payload)
                    null
                }
            }.await()

            if (existingWinner != null) {
                if (existingWinner.ownerUid == uid) {
                    return continueOwnWebsiteRegistration(
                        uid = uid,
                        existingDoc = existingWinner,
                        method = method,
                        freshRawToken = freshRawToken,
                        freshTokenHash = freshTokenHash
                    )
                }
                return WebmasterRegistrationOutcome.Failure(
                    code = WebmasterErrorCode.DOMAIN_ALREADY_CLAIMED,
                    message = "$normalizedDomain is already claimed by another owner."
                )
            }

            tokenVault.saveToken(uid, websiteId, freshRawToken)
            WebmasterRegistrationOutcome.Created(
                website = SubmittedWebsiteRecord(
                    id = websiteId,
                    domain = normalizedDomain,
                    verificationToken = freshRawToken,
                    selectedMethod = method,
                    isVerified = false,
                    backendStatus = "Pending verification",
                    robotsStatus = "Not fetched yet ($robotsUrl)",
                    ownerUid = uid,
                    verificationStatus = WebmasterVerificationStatus.PENDING_VERIFICATION,
                    verificationTokenHash = freshTokenHash,
                    robotsUrl = robotsUrl,
                    hasLocalRawToken = true
                ),
                message = "Website $normalizedDomain saved (Pending verification). Place the token below and tap Verify."
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Re-check caller's own websites on race condition in case same user submitted twice concurrently
            val raceOwnDoc = runCatching {
                db.collection("websites")
                    .whereEqualTo("ownerUid", uid)
                    .get()
                    .await()
                    .documents
                    .firstOrNull { it.id == websiteId }
                    ?.toObject(FirestoreWebsiteDoc::class.java)
            }.getOrNull()
            if (raceOwnDoc != null) {
                return continueOwnWebsiteRegistration(
                    uid = uid,
                    existingDoc = raceOwnDoc,
                    method = method,
                    freshRawToken = freshRawToken,
                    freshTokenHash = freshTokenHash
                )
            }
            mapDirectFirestoreFailure(
                exception = e,
                operationType = FirestoreOperationType.CREATE,
                docPath = docPath,
                normalizedDomain = normalizedDomain,
                callerCanListOwnWebsites = ownQueryResult.isSuccess
            )
        }
    }

    private suspend fun continueOwnWebsiteRegistration(
        uid: String,
        existingDoc: FirestoreWebsiteDoc,
        method: WebmasterVerificationMethod,
        freshRawToken: String,
        freshTokenHash: String
    ): WebmasterRegistrationOutcome {
        val status = WebmasterVerificationStatus.fromRaw(existingDoc.verificationStatus)
        val record = existingDoc.toSubmittedWebsiteRecord(uid)
        if (status == WebmasterVerificationStatus.VERIFIED) {
            return WebmasterRegistrationOutcome.AlreadyVerifiedByYou(
                website = record,
                message = "You already own and verified ${record.domain}."
            )
        }

        val existingRawToken = tokenVault.getToken(uid, existingDoc.websiteId)
        val hasMatchingLocalToken = !existingRawToken.isNullOrBlank() &&
            WebmasterTokenCrypto.matchesTokenHash(existingRawToken, existingDoc.verificationTokenHash)

        if (hasMatchingLocalToken) {
            val resolvedRecord = if (method != record.selectedMethod) {
                runCatching {
                    db.collection("websites").document(existingDoc.websiteId).update(
                        mapOf(
                            "verificationMethod" to method.name,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
                record.copy(selectedMethod = method)
            } else {
                record
            }
            return WebmasterRegistrationOutcome.PendingVerificationExists(
                website = resolvedRecord,
                tokenRegenerated = false,
                message = "Continuing existing pending verification for ${resolvedRecord.domain}."
            )
        }

        // Local device lacks matching plaintext token (e.g., new device/reinstall); rotate hash safely
        return try {
            db.collection("websites").document(existingDoc.websiteId).update(
                mapOf(
                    "verificationMethod" to method.name,
                    "verificationTokenHash" to freshTokenHash,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            tokenVault.saveToken(uid, existingDoc.websiteId, freshRawToken)
            WebmasterRegistrationOutcome.PendingVerificationExists(
                website = record.copy(
                    verificationToken = freshRawToken,
                    verificationTokenHash = freshTokenHash,
                    selectedMethod = method,
                    hasLocalRawToken = true
                ),
                tokenRegenerated = true,
                message = "Continuing pending verification for ${record.domain} with a refreshed verification token."
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, FirestoreOperationType.UPDATE, "websites/${existingDoc.websiteId}")
            WebmasterRegistrationOutcome.PendingVerificationExists(
                website = record,
                tokenRegenerated = false,
                message = "Continuing pending verification for ${record.domain}. Tap Regenerate Token if needed."
            )
        }
    }

    private fun mapDirectFirestoreFailure(
        exception: Throwable,
        operationType: FirestoreOperationType,
        docPath: String,
        normalizedDomain: String,
        callerCanListOwnWebsites: Boolean
    ): WebmasterRegistrationOutcome.Failure {
        handleFirestoreError(exception, operationType, docPath)
        val firestoreEx = generateSequence<Throwable>(exception) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        return when (firestoreEx?.code) {
            FirebaseFirestoreException.Code.UNAUTHENTICATED -> WebmasterRegistrationOutcome.Failure(
                code = WebmasterErrorCode.AUTH_REQUIRED,
                message = "Sign in with Firebase Auth before registering a domain.",
                cause = exception
            )
            FirebaseFirestoreException.Code.PERMISSION_DENIED -> {
                if (auth.currentUser == null) {
                    WebmasterRegistrationOutcome.Failure(
                        code = WebmasterErrorCode.AUTH_REQUIRED,
                        message = "Sign in with Firebase Auth before registering a domain.",
                        cause = exception
                    )
                } else if (callerCanListOwnWebsites) {
                    WebmasterRegistrationOutcome.Failure(
                        code = WebmasterErrorCode.DOMAIN_ALREADY_CLAIMED,
                        message = "$normalizedDomain is already claimed by another owner.",
                        cause = exception
                    )
                } else {
                    WebmasterRegistrationOutcome.Failure(
                        code = WebmasterErrorCode.PERMISSION_DENIED,
                        message = "Permission denied while registering $normalizedDomain. Check your account sign-in and Firestore rules.",
                        cause = exception
                    )
                }
            }
            else -> WebmasterRegistrationOutcome.Failure(
                code = WebmasterErrorCode.REGISTRATION_FAILED,
                message = firestoreEx?.message?.takeIf { it.isNotBlank() }
                    ?: exception.message?.takeIf { it.isNotBlank() }
                    ?: "Unable to complete website registration right now.",
                cause = exception
            )
        }
    }

    override suspend fun updateVerificationMethod(
        websiteId: String,
        method: WebmasterVerificationMethod
    ): Result<Unit> {
        val docPath = "websites/$websiteId"
        return try {
            val uid = requireUid()
            require(websiteId.isNotBlank())
            val existingToken = tokenVault.getToken(uid, websiteId)
            val updates = mutableMapOf<String, Any>(
                "verificationMethod" to method.name,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (existingToken.isNullOrBlank()) {
                val fresh = WebmasterTokenCrypto.generateVerificationToken()
                tokenVault.saveToken(uid, websiteId, fresh)
                updates["verificationTokenHash"] = WebmasterTokenCrypto.sha256Hex(fresh)
            }
            db.collection("websites").document(websiteId).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, FirestoreOperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun regenerateVerificationToken(websiteId: String): Result<String> {
        val docPath = "websites/$websiteId"
        return try {
            val uid = requireUid()
            require(websiteId.isNotBlank())
            val freshToken = WebmasterTokenCrypto.generateVerificationToken()
            val hash = WebmasterTokenCrypto.sha256Hex(freshToken)
            db.collection("websites").document(websiteId).update(
                mapOf(
                    "verificationTokenHash" to hash,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            tokenVault.saveToken(uid, websiteId, freshToken)
            Result.success(freshToken)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, FirestoreOperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun saveSitemapDraftUrl(
        websiteId: String,
        domain: String,
        rawSitemapUrl: String
    ): Result<String> {
        val docPath = "websites/$websiteId"
        return try {
            requireUid()
            val resolved = WebmasterDomainNormalizer.resolveCandidateUrl(rawSitemapUrl, domain)
                ?: return Result.failure(IllegalArgumentException("Enter a sitemap URL (e.g. https://$domain/sitemap.xml)."))
            if (!WebmasterDomainNormalizer.isUrlWithinVerifiedDomain(resolved, domain)) {
                return Result.failure(
                    IllegalArgumentException("Sitemap URL must belong to $domain or one of its subdomains.")
                )
            }
            db.collection("websites").document(websiteId).update(
                mapOf(
                    "sitemapUrl" to resolved,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(resolved)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, FirestoreOperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun verifyWebsiteLive(
        websiteId: String,
        method: WebmasterVerificationMethod
    ): WebmasterBackendResult<VerifyWebsiteServerResponse> {
        return try {
            val uid = requireUid()
            val idToken = requireIdToken()
            val rawToken = tokenVault.getToken(uid, websiteId)
                ?: return WebmasterBackendResult.Failure(
                    400,
                    "Verification token is not present on this device. Tap 'Regenerate Token' first."
                )
            backendClient.verifyWebsite(idToken, websiteId, method, rawToken)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            WebmasterBackendResult.Failure(0, e.message ?: "Unable to verify website ownership.")
        }
    }

    override suspend fun discoverSitemapsLive(
        websiteId: String,
        sitemapUrl: String?
    ): WebmasterBackendResult<SitemapDiscoveryServerResponse> {
        return try {
            requireUid()
            val idToken = requireIdToken()
            backendClient.discoverSitemaps(idToken, websiteId, sitemapUrl)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            WebmasterBackendResult.Failure(0, e.message ?: "Unable to run sitemap discovery.")
        }
    }

    override suspend fun requestCrawlLive(
        websiteId: String,
        targetUrl: String
    ): WebmasterBackendResult<UrlInspectionServerResponse> {
        return try {
            requireUid()
            val idToken = requireIdToken()
            backendClient.requestCrawl(idToken, websiteId, targetUrl)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            WebmasterBackendResult.Failure(0, e.message ?: "Unable to enqueue crawl job.")
        }
    }

    override suspend fun inspectUrlLive(
        websiteId: String,
        targetUrl: String
    ): WebmasterBackendResult<UrlInspectionServerResponse> {
        return try {
            requireUid()
            val idToken = requireIdToken()
            backendClient.inspectUrl(idToken, websiteId, targetUrl)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            WebmasterBackendResult.Failure(0, e.message ?: "Unable to inspect URL.")
        }
    }

    override suspend fun runCrawlLive(
        websiteId: String,
        maxJobs: Int
    ): WebmasterBackendResult<CrawlRunServerResponse> {
        return try {
            requireUid()
            val idToken = requireIdToken()
            backendClient.runCrawl(idToken, websiteId, maxJobs)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            WebmasterBackendResult.Failure(0, e.message ?: "Unable to run crawler processor.")
        }
    }

    override suspend fun retryFailedLive(
        websiteId: String
    ): WebmasterBackendResult<RetryFailedServerResponse> {
        return try {
            requireUid()
            val idToken = requireIdToken()
            backendClient.retryFailedJobs(idToken, websiteId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            WebmasterBackendResult.Failure(0, e.message ?: "Unable to retry failed crawl jobs.")
        }
    }

    override suspend fun fetchWebsiteStatsLive(
        websiteId: String
    ): WebmasterBackendResult<WebsiteStatsServerResponse> {
        return try {
            requireUid()
            val idToken = requireIdToken()
            backendClient.getWebsiteStats(idToken, websiteId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            WebmasterBackendResult.Failure(0, e.message ?: "Unable to fetch website index statistics.")
        }
    }

    override suspend fun submitRemovalRequest(
        websiteId: String,
        domain: String,
        rawTargetUrl: String,
        reason: String
    ): Result<RemovalRequestItem> {
        var docPath = "removal_requests"
        return try {
            val uid = requireUid()
            val resolved = WebmasterDomainNormalizer.resolveCandidateUrl(rawTargetUrl, domain)
                ?: return Result.failure(IllegalArgumentException("Enter a target URL within $domain."))
            if (!WebmasterDomainNormalizer.isUrlWithinVerifiedDomain(resolved, domain)) {
                return Result.failure(IllegalArgumentException("Target URL must belong to $domain."))
            }
            val cleanReason = reason.trim()
            if (cleanReason.length < 3 || cleanReason.length > 500) {
                return Result.failure(IllegalArgumentException("Reason must be between 3 and 500 characters."))
            }
            val requestId = "rem_${UUID.randomUUID().toString().replace("-", "").take(24)}"
            docPath = "removal_requests/$requestId"
            val payload = mapOf(
                "requestId" to requestId,
                "websiteId" to websiteId,
                "ownerUid" to uid,
                "normalizedDomain" to domain,
                "targetUrl" to resolved,
                "reason" to cleanReason,
                "status" to "PENDING_REVIEW",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("removal_requests").document(requestId).set(payload).await()
            Result.success(
                RemovalRequestItem(
                    requestId = requestId,
                    websiteId = websiteId,
                    targetUrl = resolved,
                    reason = cleanReason,
                    status = "PENDING_REVIEW",
                    createdAtEpochMs = System.currentTimeMillis()
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, FirestoreOperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    private fun <T> Flow<List<T>>.wrapFirestoreFlowErrors(
        expectedUid: String,
        path: String
    ): Flow<List<T>> = catch { error ->
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == expectedUid) {
            handleFirestoreError(exceptionToLog, FirestoreOperationType.LIST, path)
        }
        throw (firestoreError ?: error)
    }
}
