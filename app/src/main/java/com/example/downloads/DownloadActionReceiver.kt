package com.example.downloads

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.ai.download.AiModelDownloadManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Handles notification action buttons (Pause / Resume / Cancel / Retry)
 * and safe interrupted-download reconciliation on device reboot.
 */
class DownloadActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val downloadId = intent.getLongExtra(DownloadNotificationManager.EXTRA_DOWNLOAD_ID, -1L)
        val pendingResult = goAsync()
        val appContext = context.applicationContext

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                if (downloadId == DownloadNotificationManager.AI_DOWNLOAD_TARGET_ID) {
                    val aiManager = AiModelDownloadManager.getInstance(appContext)
                    when (action) {
                        ACTION_PAUSE -> aiManager.pauseDownload()
                        ACTION_RESUME -> aiManager.resumeDownload()
                        ACTION_CANCEL -> aiManager.cancelDownload()
                        ACTION_RETRY -> aiManager.retryFailed()
                    }
                    return@launch
                }

                val repo = DownloadManagerRepository.getInstance(appContext)
                when (action) {
                    ACTION_PAUSE -> if (downloadId > 0L) repo.pauseDownload(downloadId)
                    ACTION_RESUME -> if (downloadId > 0L) repo.resumeDownload(downloadId)
                    ACTION_CANCEL -> if (downloadId > 0L) repo.cancelDownload(downloadId)
                    ACTION_RETRY -> if (downloadId > 0L) repo.retryDownload(downloadId)
                    Intent.ACTION_BOOT_COMPLETED -> {
                        repo.recoverInterruptedDownloads()
                        AiModelDownloadManager.getInstance(appContext).reconcileOnStartup()
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_PAUSE = "com.veyra.aurastudio.download.ACTION_PAUSE"
        const val ACTION_RESUME = "com.veyra.aurastudio.download.ACTION_RESUME"
        const val ACTION_CANCEL = "com.veyra.aurastudio.download.ACTION_CANCEL"
        const val ACTION_RETRY = "com.veyra.aurastudio.download.ACTION_RETRY"
    }
}
