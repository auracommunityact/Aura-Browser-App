package com.example.downloads

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.ai.download.AiModelDownloadManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Foreground service (`foregroundServiceType="dataSync"`) keeping active VEYRA downloads
 * and AI model installations running reliably when the user minimizes the browser or switches apps.
 *
 * Automatically stops itself when there are no active or queued transfers remaining.
 */
class VeyraDownloadService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var monitorJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val repo = DownloadManagerRepository.getInstance(applicationContext)
        val aiDownloadManager = AiModelDownloadManager.getInstance(applicationContext)
        val notificationManager = DownloadNotificationManager(applicationContext)

        val initialNotification = notificationManager.buildServiceForegroundNotification(
            activeCount = 1,
            queuedCount = 0
        )
        startForegroundSafely(initialNotification)

        if (monitorJob == null) {
            monitorJob = serviceScope.launch {
                combine(repo.serviceSummary, aiDownloadManager.serviceSummary) { browserSummary, aiSummary ->
                    val totalActive = browserSummary.activeCount + aiSummary.activeCount
                    val totalQueued = browserSummary.queuedCount + aiSummary.queuedCount
                    val primaryName = browserSummary.primaryFileName ?: aiSummary.primaryFileName
                    val primaryPct = if (browserSummary.activeCount > 0) {
                        browserSummary.primaryPercent
                    } else {
                        aiSummary.primaryPercent
                    }
                    DownloadServiceSummary(
                        activeCount = totalActive,
                        queuedCount = totalQueued,
                        primaryFileName = primaryName,
                        primaryPercent = primaryPct
                    )
                }.collectLatest { summary ->
                    if (summary.activeCount == 0 && summary.queuedCount == 0) {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    } else {
                        val updated = notificationManager.buildServiceForegroundNotification(
                            activeCount = summary.activeCount,
                            queuedCount = summary.queuedCount,
                            primaryFileName = summary.primaryFileName,
                            primaryPercent = summary.primaryPercent
                        )
                        startForegroundSafely(updated)
                    }
                }
            }
        }

        return START_NOT_STICKY
    }

    private fun startForegroundSafely(notification: android.app.Notification) {
        val fgType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        runCatching {
            ServiceCompat.startForeground(
                this,
                DownloadNotificationManager.FOREGROUND_SERVICE_NOTIFICATION_ID,
                notification,
                fgType
            )
        }
    }

    override fun onDestroy() {
        monitorJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        fun ensureRunning(context: Context) {
            val appCtx = context.applicationContext
            val intent = Intent(appCtx, VeyraDownloadService::class.java)
            runCatching {
                ContextCompat.startForegroundService(appCtx, intent)
            }
        }
    }
}
