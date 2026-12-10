package com.example.ghost

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.browser.GeckoRuntimeProvider
import com.example.privacy.PrivacyManager
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Minimal non-sensitive persistence for active Ghost session self-destruct scheduling across
 * Android process death, backgrounding, or device reboot.
 *
 * NEVER stores URLs, titles, cookies, credentials, or webpage contents — ONLY the opaque
 * `sessionId`, `expiresAtEpochMs`, and GeckoView `contextIds` needed for guaranteed destruction.
 */
object GhostSessionStateStore {
    private const val META_FILE = "session_deadline.json"

    data class PersistedGhostDeadline(
        val sessionId: String,
        val expiresAtEpochMs: Long,
        val contextIds: List<String>
    )

    private fun metaFile(context: Context): File {
        val dir = File(context.applicationContext.filesDir, GhostDownloadVault.GHOST_TEMP_ROOT_DIR)
        dir.mkdirs()
        return File(dir, META_FILE)
    }

    fun saveActiveDeadline(
        context: Context,
        sessionId: String,
        expiresAtEpochMs: Long,
        contextIds: List<String>
    ) {
        runCatching {
            val json = JSONObject().apply {
                put("sessionId", sessionId)
                put("expiresAtEpochMs", expiresAtEpochMs)
                put("contextIds", JSONArray(contextIds))
            }
            val file = metaFile(context)
            val tmp = File(file.parentFile, "$META_FILE.tmp")
            tmp.writeText(json.toString(), Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                tmp.copyTo(file, overwrite = true)
                tmp.delete()
            }
        }
    }

    fun readActiveDeadline(context: Context): PersistedGhostDeadline? {
        val file = metaFile(context)
        if (!file.exists()) return null
        return runCatching {
            val json = JSONObject(file.readText(Charsets.UTF_8))
            val sessionId = json.optString("sessionId").takeIf { it.isNotBlank() } ?: return null
            val expiresAt = json.optLong("expiresAtEpochMs", 0L)
            val arr = json.optJSONArray("contextIds")
            val ctxIds = buildList {
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        arr.optString(i).takeIf { it.isNotBlank() }?.let { add(it) }
                    }
                }
            }
            PersistedGhostDeadline(sessionId, expiresAt, ctxIds)
        }.getOrNull()
    }

    fun clearDeadline(context: Context) {
        runCatching { metaFile(context).delete() }
    }
}

/**
 * Reliable background & process-death-resilient Ghost Mode self-destruct cleaner powered by WorkManager.
 *
 * Guarantees that temporary Ghost cookies, contexts, downloads, and ephemeral encryption keys are
 * destroyed even when the Activity is stopped or the Android process is killed.
 * NEVER touches `VeyraPrivateStorage/`.
 */
class GhostSessionCleanupWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val forceWipe = inputData.getBoolean(KEY_FORCE_WIPE, false)
        val persisted = GhostSessionStateStore.readActiveDeadline(applicationContext)
        val now = System.currentTimeMillis()
        val shouldWipe = forceWipe ||
            persisted == null ||
            (persisted.expiresAtEpochMs in 1L..now)

        if (shouldWipe) {
            performBackgroundGhostCleanup(applicationContext, persisted?.contextIds.orEmpty())
        }
        return Result.success()
    }

    companion object {
        const val UNIQUE_WORK_NAME = "veyra_ghost_self_destruct_cleanup"
        private const val KEY_FORCE_WIPE = "force_wipe"

        fun scheduleExpirationCleanup(context: Context, delayMillis: Long) {
            if (delayMillis <= 0L) {
                cancelScheduledCleanup(context)
                return
            }
            runCatching {
                val request = OneTimeWorkRequestBuilder<GhostSessionCleanupWorker>()
                    .setInitialDelay(delayMillis.coerceAtLeast(5_000L), TimeUnit.MILLISECONDS)
                    .build()
                WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                    UNIQUE_WORK_NAME,
                    ExistingWorkPolicy.REPLACE,
                    request
                )
            }
        }

        fun cancelScheduledCleanup(context: Context) {
            runCatching {
                WorkManager.getInstance(context.applicationContext).cancelUniqueWork(UNIQUE_WORK_NAME)
            }
        }

        /**
         * Performs safe, self-contained destruction of temporary Ghost data without touching
         * permanent `VeyraPrivateStorage/` or normal browser persistent cookies.
         */
        fun performBackgroundGhostCleanup(context: Context, contextIds: List<String> = emptyList()) {
            val appContext = context.applicationContext
            // 1. Wipe all temporary encrypted Ghost downloads & ephemeral Keystore keys
            GhostDownloadVault(appContext).wipeAllTemporaryGhostData()
            // 2. Clear any live GeckoView private session contexts + auth sessions
            GeckoRuntimeProvider.clearGhostSessionContexts(contextIds)
            // 3. Clear WebView session-only cookies/form data if initialized
            runCatching { PrivacyManager.endIncognitoSession(appContext) }
            // 4. Clear deadline marker
            GhostSessionStateStore.clearDeadline(appContext)
        }
    }
}

/**
 * Ensures orphaned temporary Ghost Mode sessions and temporary files are wiped automatically
 * on device reboot or app update without ever touching VEYRA PRIVATE STORAGE.
 */
class GhostBootCleanupReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            val persisted = GhostSessionStateStore.readActiveDeadline(context)
            GhostSessionCleanupWorker.performBackgroundGhostCleanup(
                context = context,
                contextIds = persisted?.contextIds.orEmpty()
            )
        }
    }
}
