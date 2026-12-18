package com.example.veyrasearch.data

import android.content.Context
import android.content.SharedPreferences
import com.example.R
import com.example.veyrasearch.model.CrawlJobItem
import com.example.veyrasearch.model.CrawlLogItem
import com.example.veyrasearch.model.IndexedPageItem
import com.example.veyrasearch.model.RemovalRequestItem
import com.example.veyrasearch.model.SubmittedWebsiteRecord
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

interface CloudWebmasterDataSource {
    val isBackendWorkerConfigured: Boolean
    fun observeWebsites(uid: String): Flow<List<SubmittedWebsiteRecord>>
    fun observeVerifications(uid: String): Flow<List<WebsiteVerificationLogItem>>
    fun observeSitemaps(uid: String): Flow<List<WebmasterSitemapItem>>
    fun observeIndexedPages(uid: String): Flow<List<IndexedPageItem>>
    fun observeCrawlJobs(uid: String): Flow<List<CrawlJobItem>>
    fun observeCrawlLogs(uid: String): Flow<List<CrawlLogItem>>
    fun observeRemovalRequests(uid: String): Flow<List<RemovalRequestItem>>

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
                    val status = WebmasterVerificationStatus.fromRaw(doc.verificationStatus)
                    val method = WebmasterVerificationMethod.fromRaw(doc.verificationMethod)
                    val localToken = tokenVault.getToken(uid, doc.websiteId).orEmpty()
                    val resolvedStatusSummary = when (status) {
                        WebmasterVerificationStatus.VERIFIED -> "Verified"
                        WebmasterVerificationStatus.VERIFICATION_FAILED ->
                            doc.verificationFailureReason?.takeIf { it.isNotBlank() }
                                ?: "Verification failed"
                        WebmasterVerificationStatus.PENDING_VERIFICATION -> "Pending verification"
                    }
                    SubmittedWebsiteRecord(
                        id = doc.websiteId,
                        domain = doc.domain.ifBlank { doc.normalizedDomain },
                        verificationToken = localToken,
                        selectedMethod = method,
                        isVerified = status == WebmasterVerificationStatus.VERIFIED,
                        backendStatus = resolvedStatusSummary,
                        sitemapUrl = doc.sitemapUrl,
                        robotsStatus = doc.robotsStatus?.takeIf { it.isNotBlank() }
                            ?: "Not fetched yet (${doc.robotsUrl})",
                        indexedPagesCount = null,
                        crawlHistoryNote = doc.sitemapDiscoveryStatus ?: "No crawl jobs recorded yet",
                        ownerUid = doc.ownerUid,
                        verificationStatus = status,
                        verificationTokenHash = doc.verificationTokenHash,
                        robotsUrl = doc.robotsUrl,
                        crawlDelaySeconds = doc.crawlDelaySeconds?.toInt(),
                        sitemapDiscoveryStatus = doc.sitemapDiscoveryStatus ?: "Not submitted",
                        verificationFailureReason = doc.verificationFailureReason,
                        createdAtEpochMs = doc.createdAt?.toDate()?.time,
                        verifiedAtEpochMs = doc.verifiedAt?.toDate()?.time,
                        lastCrawledAtEpochMs = doc.lastCrawledAt?.toDate()?.time,
                        hasLocalRawToken = localToken.isNotBlank()
                    )
                }.sortedByDescending { it.createdAtEpochMs ?: 0L }
            }
            .wrapFirestoreFlowErrors(uid, path)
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

    override suspend fun submitWebsite(
        domainInput: String,
        method: WebmasterVerificationMethod
    ): Result<SubmittedWebsiteRecord> {
        var docPath = "websites"
        return try {
            val uid = requireUid()
            val normalizedDomain = WebmasterDomainNormalizer.normalizeDomain(domainInput)
                ?: return Result.failure(
                    IllegalArgumentException(
                        "Enter a valid public domain such as example.org or docs.example.org (IPs and localhost are blocked)."
                    )
                )
            val websiteId = WebmasterDomainNormalizer.deterministicWebsiteId(normalizedDomain)
            docPath = "websites/$websiteId"
            val docRef = db.collection("websites").document(websiteId)

            // Check duplicate ownership for the current owner (another owner's doc triggers PERMISSION_DENIED on get/update)
            val existingSnap = runCatching { docRef.get().await() }.getOrNull()
            if (existingSnap != null && existingSnap.exists()) {
                return Result.failure(
                    IllegalStateException("This domain ($normalizedDomain) is already registered in your Webmaster Console.")
                )
            }

            val rawToken = WebmasterTokenCrypto.generateVerificationToken()
            val tokenHash = WebmasterTokenCrypto.sha256Hex(rawToken)
            val robotsUrl = "https://$normalizedDomain/robots.txt"

            val payload = mapOf(
                "websiteId" to websiteId,
                "ownerUid" to uid,
                "domain" to normalizedDomain,
                "normalizedDomain" to normalizedDomain,
                "verificationStatus" to WebmasterVerificationStatus.PENDING_VERIFICATION.firestoreValue,
                "verificationMethod" to method.name,
                "verificationTokenHash" to tokenHash,
                "robotsUrl" to robotsUrl,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )

            docRef.set(payload).await()
            tokenVault.saveToken(uid, websiteId, rawToken)

            Result.success(
                SubmittedWebsiteRecord(
                    id = websiteId,
                    domain = normalizedDomain,
                    verificationToken = rawToken,
                    selectedMethod = method,
                    isVerified = false,
                    backendStatus = "Pending verification",
                    robotsStatus = "Not fetched yet ($robotsUrl)",
                    ownerUid = uid,
                    verificationStatus = WebmasterVerificationStatus.PENDING_VERIFICATION,
                    verificationTokenHash = tokenHash,
                    robotsUrl = robotsUrl,
                    hasLocalRawToken = true
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, FirestoreOperationType.CREATE, docPath)
            val firestoreEx = generateSequence<Throwable>(e) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            val friendly = if (firestoreEx?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                IllegalStateException(
                    "This domain may already be claimed by another owner or you lack permission to register it.",
                    e
                )
            } else e
            Result.failure(friendly)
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
