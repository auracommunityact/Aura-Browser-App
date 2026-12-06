package com.example.cloud

import android.content.Context
import androidx.annotation.Keep
import com.example.R
import com.example.search.SearchEngineType
import com.example.settings.BrowserPreferences
import com.example.settings.HomeBackground
import com.example.settings.ThemeMode
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.security.MessageDigest

@Keep
@IgnoreExtraProperties
data class CloudBookmark(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val url: String = "",
    val folder: String = "General",
    val faviconUrl: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudHistoryItem(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val url: String = "",
    val faviconUrl: String? = null,
    val visitCount: Long = 1L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudPreferences(
    @DocumentId val id: String = "",
    val userId: String = "",
    val searchEngine: String = "GOOGLE",
    val themeMode: String = "DARK",
    val homeBackground: String = "AURORA_MESH",
    val httpsOnly: Boolean = true,
    val blockThirdPartyCookies: Boolean = false,
    val desktopModeDefault: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

class CloudSyncRepository(private val db: FirebaseFirestore) {

    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth

    private fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    fun stableDocId(prefix: String, url: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(url.toByteArray())
        val hex = digest.take(12).joinToString("") { "%02x".format(it) }
        return "${prefix}_$hex"
    }

    fun observeBookmarks(): Flow<List<CloudBookmark>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/bookmarks"
        emitAll(
            db.collection("users").document(uid).collection("bookmarks")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CloudBookmark::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeHistory(): Flow<List<CloudHistoryItem>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/history"
        emitAll(
            db.collection("users").document(uid).collection("history")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CloudHistoryItem::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observePreferences(): Flow<CloudPreferences?> = flow {
        val uid = requireUserId()
        val path = "users/$uid/preferences/browser"
        emitAll(
            db.collection("users").document(uid).collection("preferences").document("browser")
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            CloudPreferences::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else null
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun upsertBookmark(
        title: String,
        url: String,
        folder: String,
        faviconUrl: String?
    ): Result<String> {
        val safeTitle = title.trim().ifBlank { url }.take(200)
        val safeUrl = url.trim().take(2048)
        val safeFolder = folder.trim().ifBlank { "General" }.take(60)
        val safeFavicon = faviconUrl?.trim()?.takeIf { it.isNotBlank() }?.take(2048)
        val docId = stableDocId("bm", safeUrl)
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/bookmarks/$docId"

        return try {
            val uid = requireUserId()
            require(safeUrl.isNotBlank()) { "Bookmark URL cannot be empty." }
            val docRef = db.collection("users").document(uid).collection("bookmarks").document(docId)
            docPath = docRef.path
            val existingSnap = docRef.get().await()
            if (existingSnap.exists()) {
                val updatePayload = buildMap<String, Any> {
                    put("title", safeTitle)
                    put("url", safeUrl)
                    put("folder", safeFolder)
                    if (safeFavicon != null) put("faviconUrl", safeFavicon)
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                docRef.update(updatePayload).await()
            } else {
                val createPayload = mapOf(
                    "userId" to uid,
                    "title" to safeTitle,
                    "url" to safeUrl,
                    "folder" to safeFolder,
                    "faviconUrl" to safeFavicon,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                docRef.set(createPayload).await()
            }
            Result.success(docId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteBookmarkByUrl(url: String): Result<Unit> {
        val docId = stableDocId("bm", url.trim().take(2048))
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/bookmarks/$docId"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("bookmarks").document(docId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun upsertHistory(
        title: String,
        url: String,
        faviconUrl: String?,
        visitCount: Int
    ): Result<String> {
        val safeTitle = title.trim().ifBlank { url }.take(300)
        val safeUrl = url.trim().take(2048)
        val safeFavicon = faviconUrl?.trim()?.takeIf { it.isNotBlank() }?.take(2048)
        val safeVisits = visitCount.coerceIn(1, 100000)
        val docId = stableDocId("hist", safeUrl)
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/history/$docId"

        return try {
            val uid = requireUserId()
            require(safeUrl.isNotBlank()) { "History URL cannot be empty." }
            val docRef = db.collection("users").document(uid).collection("history").document(docId)
            docPath = docRef.path
            val existingSnap = docRef.get().await()
            if (existingSnap.exists()) {
                val updatePayload = buildMap<String, Any> {
                    put("title", safeTitle)
                    put("url", safeUrl)
                    if (safeFavicon != null) put("faviconUrl", safeFavicon)
                    put("visitCount", safeVisits)
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                docRef.update(updatePayload).await()
            } else {
                val createPayload = mapOf(
                    "userId" to uid,
                    "title" to safeTitle,
                    "url" to safeUrl,
                    "faviconUrl" to safeFavicon,
                    "visitCount" to safeVisits,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                docRef.set(createPayload).await()
            }
            Result.success(docId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteHistoryByUrl(url: String): Result<Unit> {
        val docId = stableDocId("hist", url.trim().take(2048))
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/history/$docId"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("history").document(docId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun clearAllCloudHistory(): Result<Unit> {
        var colPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/history"
        return try {
            val uid = requireUserId()
            val colRef = db.collection("users").document(uid).collection("history")
            colPath = colRef.path
            val snapshot = colRef.get().await()
            for (doc in snapshot.documents) {
                doc.reference.delete().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, colPath)
            Result.failure(e)
        }
    }

    suspend fun savePreferences(prefs: BrowserPreferences): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/preferences/browser"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("preferences").document("browser")
            docPath = docRef.path
            val existingSnap = docRef.get().await()
            if (existingSnap.exists()) {
                val updatePayload = mapOf(
                    "searchEngine" to prefs.searchEngine.name,
                    "themeMode" to prefs.themeMode.name,
                    "homeBackground" to prefs.homeBackground.name,
                    "httpsOnly" to prefs.httpsOnly,
                    "blockThirdPartyCookies" to prefs.blockThirdPartyCookies,
                    "desktopModeDefault" to prefs.desktopModeDefault,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(updatePayload).await()
            } else {
                val createPayload = mapOf(
                    "userId" to uid,
                    "searchEngine" to prefs.searchEngine.name,
                    "themeMode" to prefs.themeMode.name,
                    "homeBackground" to prefs.homeBackground.name,
                    "httpsOnly" to prefs.httpsOnly,
                    "blockThirdPartyCookies" to prefs.blockThirdPartyCookies,
                    "desktopModeDefault" to prefs.desktopModeDefault,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(createPayload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    companion object {
        fun CloudPreferences.toResolvedEnums(): Triple<SearchEngineType, ThemeMode, HomeBackground> =
            Triple(
                SearchEngineType.fromRaw(searchEngine),
                ThemeMode.fromRaw(themeMode),
                HomeBackground.fromRaw(homeBackground)
            )
    }
}
