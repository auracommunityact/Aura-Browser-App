package com.example.downloads

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.database.DownloadEntity

/**
 * Real Android Download Notifications for VEYRA Browser.
 *
 * - Dedicated low-importance active-progress channel (`veyra_downloads_active`)
 * - Dedicated default-importance completion/failure channel (`veyra_downloads_complete`)
 * - Determinate & indeterminate progress bars driven strictly by real transfer bytes
 * - Pause, Resume, and Cancel action buttons wired to [DownloadActionReceiver]
 * - Tap deep-link into VEYRA Downloads highlighting the specific download (and APK install prompt)
 * - Gracefully skips posting when Android 13+ POST_NOTIFICATIONS is denied without disrupting downloads
 */
class DownloadNotificationManager(private val context: Context) {

    init {
        ensureChannels()
    }

    fun ensureChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        val activeChannel = NotificationChannel(
            CHANNEL_ACTIVE_DOWNLOADS,
            "Active Downloads",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Real-time download progress, speed, and pause/cancel controls"
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }

        val completionChannel = NotificationChannel(
            CHANNEL_COMPLETED_DOWNLOADS,
            "Completed & Failed Downloads",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Alerts when VEYRA Browser downloads complete or fail"
            setShowBadge(true)
        }

        manager.createNotificationChannel(activeChannel)
        manager.createNotificationChannel(completionChannel)
    }

    fun canPostNotifications(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    fun buildServiceForegroundNotification(
        activeCount: Int,
        queuedCount: Int,
        primaryFileName: String? = null,
        primaryPercent: Int = -1
    ): Notification {
        val title = when {
            activeCount == 1 && !primaryFileName.isNullOrBlank() -> "Downloading $primaryFileName"
            activeCount > 1 -> "Downloading $activeCount files"
            queuedCount > 0 -> "$queuedCount download(s) queued"
            else -> "VEYRA Download Manager"
        }
        val subtitle = buildString {
            if (activeCount > 0) append("$activeCount active")
            if (queuedCount > 0) {
                if (isNotEmpty()) append(" • ")
                append("$queuedCount queued")
            }
            if (isEmpty()) append("Managing active transfers")
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_ACTIVE_DOWNLOADS)
            .setSmallIcon(R.drawable.ic_veyra_download)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setSubText("VEYRA Browser")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setContentIntent(buildOpenDownloadsIntent(-1L))

        if (activeCount == 1 && primaryPercent in 0..100) {
            builder.setProgress(100, primaryPercent, false)
        } else if (activeCount > 0) {
            builder.setProgress(0, 0, true)
        }

        return builder.build()
    }

    fun showActiveProgress(
        item: DownloadEntity,
        snapshot: DownloadProgressSnapshot,
        notificationsEnabled: Boolean
    ) {
        if (!notificationsEnabled || !canPostNotifications()) return

        val isPaused = DownloadStatus.isPaused(snapshot.status)
        val isQueued = DownloadStatus.isQueued(snapshot.status)

        val sizeText = DownloadFormatter.formatSizeSummary(
            snapshot.downloadedBytes,
            snapshot.totalBytes,
            snapshot.status
        )
        val speedText = DownloadFormatter.formatSpeed(snapshot.speedBytesPerSec)
        val etaText = DownloadFormatter.formatEta(snapshot.etaSeconds)

        val detailLine = when {
            isPaused -> "Paused • $sizeText"
            isQueued -> "Queued • Waiting for slot"
            else -> listOf(
                if (snapshot.progressPercent in 0..100) "${snapshot.progressPercent}%" else null,
                sizeText,
                speedText.ifBlank { null },
                etaText.ifBlank { null }
            ).filterNotNull().joinToString(" • ")
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_ACTIVE_DOWNLOADS)
            .setSmallIcon(R.drawable.ic_veyra_download)
            .setContentTitle(item.fileName)
            .setContentText(detailLine)
            .setSubText("VEYRA Browser")
            .setOngoing(!isPaused)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setContentIntent(buildOpenDownloadsIntent(item.id))

        if (isPaused) {
            if (snapshot.progressPercent in 0..100) {
                builder.setProgress(100, snapshot.progressPercent, false)
            }
            builder.addAction(
                0,
                "Resume",
                buildActionPendingIntent(DownloadActionReceiver.ACTION_RESUME, item.id)
            )
            builder.addAction(
                0,
                "Cancel",
                buildActionPendingIntent(DownloadActionReceiver.ACTION_CANCEL, item.id)
            )
        } else {
            val indeterminate = isQueued || snapshot.totalBytes <= 0L || snapshot.progressPercent < 0
            builder.setProgress(
                if (indeterminate) 0 else 100,
                if (indeterminate) 0 else snapshot.progressPercent.coerceIn(0, 100),
                indeterminate
            )
            builder.addAction(
                0,
                "Pause",
                buildActionPendingIntent(DownloadActionReceiver.ACTION_PAUSE, item.id)
            )
            builder.addAction(
                0,
                "Cancel",
                buildActionPendingIntent(DownloadActionReceiver.ACTION_CANCEL, item.id)
            )
        }

        runCatching {
            NotificationManagerCompat.from(context).notify(notificationIdFor(item.id), builder.build())
        }
    }

    fun showCompleted(
        item: DownloadEntity,
        completionNotificationsEnabled: Boolean
    ) {
        cancelNotification(item.id)
        if (!completionNotificationsEnabled || !canPostNotifications()) return

        val isPackage = DownloadFileCategory.isInstallablePackage(item.fileName, item.mimeType)
        val sizeText = DownloadFormatter.formatBytes(
            if (item.totalBytes > 0L) item.totalBytes else item.downloadedBytes
        )
        val contentText = if (isPackage) {
            "Download complete ($sizeText) • Tap to review & install"
        } else {
            "Download complete ($sizeText) • Tap to open in VEYRA"
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_COMPLETED_DOWNLOADS)
            .setSmallIcon(R.drawable.ic_veyra_download)
            .setContentTitle(item.fileName)
            .setContentText(contentText)
            .setSubText("VEYRA Browser")
            .setAutoCancel(true)
            .setOngoing(false)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setContentIntent(buildOpenDownloadsIntent(item.id, triggerApkReview = isPackage))

        runCatching {
            NotificationManagerCompat.from(context).notify(notificationIdFor(item.id), builder.build())
        }
    }

    fun showFailed(
        item: DownloadEntity,
        reason: String,
        completionNotificationsEnabled: Boolean
    ) {
        cancelNotification(item.id)
        if (!completionNotificationsEnabled || !canPostNotifications()) return

        val builder = NotificationCompat.Builder(context, CHANNEL_COMPLETED_DOWNLOADS)
            .setSmallIcon(R.drawable.ic_veyra_download)
            .setContentTitle("Download failed: ${item.fileName}")
            .setContentText(reason.ifBlank { "Tap to retry in VEYRA Downloads" })
            .setSubText("VEYRA Browser")
            .setAutoCancel(true)
            .setOngoing(false)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_ERROR)
            .setContentIntent(buildOpenDownloadsIntent(item.id))
            .addAction(
                0,
                "Retry",
                buildActionPendingIntent(DownloadActionReceiver.ACTION_RETRY, item.id)
            )

        runCatching {
            NotificationManagerCompat.from(context).notify(notificationIdFor(item.id), builder.build())
        }
    }

    fun cancelNotification(downloadId: Long) {
        runCatching {
            NotificationManagerCompat.from(context).cancel(notificationIdFor(downloadId))
        }
    }

    fun showAiDownloadProgress(
        title: String,
        detailLine: String,
        progressPercent: Int,
        isPaused: Boolean,
        isIndeterminate: Boolean,
        notificationsEnabled: Boolean
    ) {
        if (!notificationsEnabled || !canPostNotifications()) return

        val builder = NotificationCompat.Builder(context, CHANNEL_ACTIVE_DOWNLOADS)
            .setSmallIcon(R.drawable.ic_veyra_download)
            .setContentTitle(title)
            .setContentText(detailLine)
            .setSubText("VEYRA AI")
            .setOngoing(!isPaused)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setContentIntent(buildOpenAiDownloadCenterIntent())

        if (isPaused) {
            if (progressPercent in 0..100) {
                builder.setProgress(100, progressPercent, false)
            }
            builder.addAction(
                0,
                "Resume",
                buildActionPendingIntent(DownloadActionReceiver.ACTION_RESUME, AI_DOWNLOAD_TARGET_ID)
            )
            builder.addAction(
                0,
                "Cancel",
                buildActionPendingIntent(DownloadActionReceiver.ACTION_CANCEL, AI_DOWNLOAD_TARGET_ID)
            )
        } else {
            val useIndeterminate = isIndeterminate || progressPercent < 0
            builder.setProgress(
                if (useIndeterminate) 0 else 100,
                if (useIndeterminate) 0 else progressPercent.coerceIn(0, 100),
                useIndeterminate
            )
            builder.addAction(
                0,
                "Pause",
                buildActionPendingIntent(DownloadActionReceiver.ACTION_PAUSE, AI_DOWNLOAD_TARGET_ID)
            )
            builder.addAction(
                0,
                "Cancel",
                buildActionPendingIntent(DownloadActionReceiver.ACTION_CANCEL, AI_DOWNLOAD_TARGET_ID)
            )
        }

        runCatching {
            NotificationManagerCompat.from(context).notify(AI_DOWNLOAD_NOTIFICATION_ID, builder.build())
        }
    }

    fun showAiDownloadCompleted(notificationsEnabled: Boolean) {
        cancelAiDownloadNotification()
        if (!notificationsEnabled || !canPostNotifications()) return

        val builder = NotificationCompat.Builder(context, CHANNEL_COMPLETED_DOWNLOADS)
            .setSmallIcon(R.drawable.ic_veyra_download)
            .setContentTitle("VEYRA AI READY")
            .setContentText("Google Gemma 4 E2B verified & installed for offline AI. Tap to open.")
            .setSubText("VEYRA AI")
            .setAutoCancel(true)
            .setOngoing(false)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setContentIntent(buildOpenAiDownloadCenterIntent())

        runCatching {
            NotificationManagerCompat.from(context).notify(AI_DOWNLOAD_NOTIFICATION_ID, builder.build())
        }
    }

    fun showAiDownloadFailed(reason: String, notificationsEnabled: Boolean) {
        cancelAiDownloadNotification()
        if (!notificationsEnabled || !canPostNotifications()) return

        val builder = NotificationCompat.Builder(context, CHANNEL_COMPLETED_DOWNLOADS)
            .setSmallIcon(R.drawable.ic_veyra_download)
            .setContentTitle("VEYRA AI download interrupted")
            .setContentText(reason.ifBlank { "Tap to retry in AI Download Center" })
            .setSubText("VEYRA AI")
            .setAutoCancel(true)
            .setOngoing(false)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_ERROR)
            .setContentIntent(buildOpenAiDownloadCenterIntent())
            .addAction(
                0,
                "Retry",
                buildActionPendingIntent(DownloadActionReceiver.ACTION_RETRY, AI_DOWNLOAD_TARGET_ID)
            )

        runCatching {
            NotificationManagerCompat.from(context).notify(AI_DOWNLOAD_NOTIFICATION_ID, builder.build())
        }
    }

    fun cancelAiDownloadNotification() {
        runCatching {
            NotificationManagerCompat.from(context).cancel(AI_DOWNLOAD_NOTIFICATION_ID)
        }
    }

    private fun buildOpenAiDownloadCenterIntent(): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            action = ACTION_OPEN_AI_DOWNLOAD_CENTER
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            9091,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun buildOpenDownloadsIntent(
        downloadId: Long,
        triggerApkReview: Boolean = false
    ): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            action = ACTION_OPEN_DOWNLOAD_DETAILS
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_DOWNLOAD_ID, downloadId)
            putExtra(EXTRA_TRIGGER_APK_REVIEW, triggerApkReview)
        }
        val requestCode = (downloadId.toInt() and 0x7FFF) + 1000
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun buildActionPendingIntent(action: String, downloadId: Long): PendingIntent {
        val intent = Intent(context, DownloadActionReceiver::class.java).apply {
            this.action = action
            putExtra(EXTRA_DOWNLOAD_ID, downloadId)
        }
        val actionOffset = when (action) {
            DownloadActionReceiver.ACTION_PAUSE -> 10000
            DownloadActionReceiver.ACTION_RESUME -> 20000
            DownloadActionReceiver.ACTION_CANCEL -> 30000
            else -> 40000
        }
        val requestCode = actionOffset + (downloadId.toInt() and 0x1FFF)
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    companion object {
        const val CHANNEL_ACTIVE_DOWNLOADS = "veyra_downloads_active"
        const val CHANNEL_COMPLETED_DOWNLOADS = "veyra_downloads_complete"
        const val FOREGROUND_SERVICE_NOTIFICATION_ID = 7001
        const val AI_DOWNLOAD_NOTIFICATION_ID = 7090
        const val AI_DOWNLOAD_TARGET_ID = -9001L

        const val ACTION_OPEN_DOWNLOAD_DETAILS = "com.veyra.aurastudio.action.OPEN_DOWNLOAD_DETAILS"
        const val ACTION_OPEN_AI_DOWNLOAD_CENTER = "com.veyra.aurastudio.action.OPEN_AI_DOWNLOAD_CENTER"
        const val EXTRA_DOWNLOAD_ID = "extra_download_id"
        const val EXTRA_TRIGGER_APK_REVIEW = "extra_trigger_apk_review"

        fun notificationIdFor(downloadId: Long): Int =
            7100 + ((downloadId % 10000L).toInt().coerceAtLeast(1))
    }
}
