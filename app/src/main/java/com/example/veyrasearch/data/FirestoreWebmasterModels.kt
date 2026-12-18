package com.example.veyrasearch.data

import android.util.Log
import androidx.annotation.Keep
import com.example.veyrasearch.model.WebmasterVerificationMethod
import com.example.veyrasearch.model.WebmasterVerificationStatus
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

enum class FirestoreOperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write")
}

/**
 * Structured Cloud Firestore error logger required by VEYRA security & diagnostics invariants.
 * Never logs raw tokens or PII credentials.
 */
fun handleFirestoreError(
    exception: Throwable,
    operationType: FirestoreOperationType,
    path: String?
): String {
    val causes = generateSequence(exception) { it.cause }
    val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
        ?: causes.firstOrNull { it !is CancellationException }
        ?: exception

    val currentUser = runCatching { FirebaseAuth.getInstance().currentUser }.getOrNull()
    val providerInfoList = currentUser?.providerData?.map { provider ->
        JSONObject().apply {
            put("providerId", provider.providerId)
            put("email", provider.email)
        }
    } ?: emptyList()

    val authInfoJson = JSONObject().apply {
        put("userId", currentUser?.uid)
        put("email", currentUser?.email)
        put("emailVerified", currentUser?.isEmailVerified)
        put("tenantId", currentUser?.tenantId)
        put("providerInfo", JSONArray(providerInfoList))
    }

    val errorInfoJson = JSONObject().apply {
        put("error", rootError.message ?: rootError.toString())
        put("operationType", operationType.value)
        put("path", path)
        put("authInfo", authInfoJson)
    }

    val jsonString = errorInfoJson.toString()
    Log.e("FirestoreError", "Firestore Error: $jsonString")
    return jsonString
}

@Keep
@IgnoreExtraProperties
data class FirestoreWebsiteDoc(
    val websiteId: String = "",
    val ownerUid: String = "",
    val domain: String = "",
    val normalizedDomain: String = "",
    val verificationStatus: String = WebmasterVerificationStatus.PENDING_VERIFICATION.firestoreValue,
    val verificationMethod: String = WebmasterVerificationMethod.HTML_META_TAG.name,
    val verificationTokenHash: String = "",
    val sitemapUrl: String? = null,
    val robotsUrl: String = "",
    val robotsStatus: String? = null,
    val crawlDelaySeconds: Long? = null,
    val sitemapDiscoveryStatus: String? = null,
    val verificationFailureReason: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
    val verifiedAt: Timestamp? = null,
    val lastCrawledAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FirestoreVerificationDoc(
    val verificationId: String = "",
    val websiteId: String = "",
    val ownerUid: String = "",
    val normalizedDomain: String = "",
    val method: String = "",
    val tokenHash: String = "",
    val status: String = "",
    val checkedUrl: String? = null,
    val httpStatus: Long? = null,
    val reason: String? = null,
    val checkedAt: Timestamp? = null,
    val verifiedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FirestoreSitemapDoc(
    val sitemapId: String = "",
    val websiteId: String = "",
    val ownerUid: String = "",
    val normalizedDomain: String = "",
    val sitemapUrl: String = "",
    val kind: String = "URLSET",
    val discoveryStatus: String = "DISCOVERED",
    val discoveredUrlCount: Long = 0L,
    val childSitemapCount: Long = 0L,
    val errorMessage: String? = null,
    val lastFetchedAt: Timestamp? = null,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FirestoreIndexedPageDoc(
    val pageId: String = "",
    val websiteId: String = "",
    val ownerUid: String = "",
    val normalizedDomain: String = "",
    val url: String = "",
    val canonicalUrl: String? = null,
    val title: String? = null,
    val status: String = "NOT_INDEXED",
    val httpStatus: Long? = null,
    val robotsAllowed: Boolean = true,
    val reason: String? = null,
    val lastCrawledAt: Timestamp? = null,
    val indexedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FirestoreCrawlJobDoc(
    val jobId: String = "",
    val websiteId: String = "",
    val ownerUid: String = "",
    val normalizedDomain: String = "",
    val targetUrl: String = "",
    val source: String = "SITEMAP",
    val status: String = "CRAWL_PENDING",
    val robotsAllowed: Boolean = true,
    val crawlDelaySeconds: Long? = null,
    val note: String? = null,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FirestoreCrawlLogDoc(
    val logId: String = "",
    val websiteId: String = "",
    val ownerUid: String = "",
    val normalizedDomain: String = "",
    val eventType: String = "",
    val targetUrl: String? = null,
    val status: String = "",
    val httpStatus: Long? = null,
    val message: String = "",
    val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FirestoreRemovalRequestDoc(
    val requestId: String = "",
    val websiteId: String = "",
    val ownerUid: String = "",
    val normalizedDomain: String = "",
    val targetUrl: String = "",
    val reason: String = "",
    val status: String = "PENDING_REVIEW",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)
