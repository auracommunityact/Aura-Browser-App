package com.example.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.webkit.WebView
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.MainActivity
import com.example.R
import com.example.database.WebsiteNotificationDao
import com.example.database.WebsiteNotificationEntity
import com.example.permissions.AndroidPermissionChecker
import com.example.permissions.OriginNormalizer
import com.example.permissions.PermissionState
import com.example.permissions.WebsitePermissionRepository
import com.example.permissions.WebsitePermissionType
import com.example.search.SearchUrlResolver
import com.example.settings.BrowserPreferences
import com.example.settings.NotificationLockScreenVisibility
import kotlinx.coroutines.flow.Flow
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

data class WebNotificationCapabilities(
    val webViewPackageName: String,
    val webViewVersionName: String,
    val supportsInPageNotifications: Boolean,
    val supportsAndroidNotificationChannels: Boolean,
    val supportsBackgroundWebPush: Boolean,
    val capabilitySummary: String
)

/**
 * Dedicated WebsiteNotificationManager for Aura Browser.
 *
 * - Inspects actual Android WebView capabilities without faking unsupported Service Worker Web Push.
 * - Integrates Android NotificationChannel with Sound, Vibration, and Lock Screen Visibility.
 * - Validates exact origin, permission state, rate limits, and safe target URLs before posting.
 * - Persists normal-mode website notifications to Aura Notification Center (Room); never persists Incognito.
 */
class WebsiteNotificationManager(
    private val context: Context,
    private val notificationDao: WebsiteNotificationDao,
    private val permissionRepository: WebsitePermissionRepository,
    private val androidChecker: AndroidPermissionChecker
) {
    private val systemNotificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private val notificationIdCounter = AtomicInteger(2000)

    // Rate limiting: timestamps per origin (max 5 notifications per 60s)
    private val recentPostsByOrigin = ConcurrentHashMap<String, ArrayDeque<Long>>()

    val allNotifications: Flow<List<WebsiteNotificationEntity>> = notificationDao.observeAll()
    val unreadCount: Flow<Int> = notificationDao.observeUnreadCount()

    init {
        ensureNotificationChannel(BrowserPreferences())
    }

    fun inspectCapabilities(): WebNotificationCapabilities {
        val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                WebView.getCurrentWebViewPackage()
            } catch (_: Exception) {
                null
            }
        } else {
            null
        }
        val pkgName = pkgInfo?.packageName ?: "com.google.android.webview"
        val version = pkgInfo?.versionName ?: "System WebView"
        return WebNotificationCapabilities(
            webViewPackageName = pkgName,
            webViewVersionName = version,
            supportsInPageNotifications = true,
            supportsAndroidNotificationChannels = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O,
            supportsBackgroundWebPush = false,
            capabilitySummary = "Foreground website Notification API, permission prompts, Android Notification Channels, and Aura Notification Center are active. Background Service Worker Web Push (PushManager) is not natively provided by Android WebView and is intentionally not faked."
        )
    }

    fun ensureNotificationChannel(preferences: BrowserPreferences) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Website Notifications",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Notifications sent by approved websites in Aura Browser"
                enableVibration(preferences.notificationVibrationEnabled)
                lockscreenVisibility = mapLockScreenVisibility(preferences.notificationLockScreenVisibility)
                if (!preferences.notificationSoundEnabled) {
                    setSound(null, null)
                }
            }
            systemNotificationManager.createNotificationChannel(channel)
        }
    }

    fun openChannelSettings(): Boolean {
        return try {
            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    putExtra(Settings.EXTRA_CHANNEL_ID, CHANNEL_ID)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            } else {
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                    putExtra("app_package", context.packageName)
                    putExtra("app_uid", context.applicationInfo.uid)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Validates and delivers a website notification from an approved secure origin.
     * Returns true if delivered, false if blocked by permissions, rate limit, or URL validation.
     */
    suspend fun postWebsiteNotification(
        rawOrigin: String?,
        websiteName: String,
        title: String,
        body: String,
        rawTargetUrl: String?,
        tabId: String,
        isIncognito: Boolean,
        preferences: BrowserPreferences
    ): Boolean {
        if (!preferences.websiteNotificationsEnabled) return false

        val origin = OriginNormalizer.normalizeOrigin(rawOrigin) ?: return false
        if (!OriginNormalizer.isSecureOrigin(origin)) return false

        val permState = permissionRepository.resolvePermissionState(
            origin,
            WebsitePermissionType.NOTIFICATIONS,
            tabId,
            isIncognito
        )
        if (permState != PermissionState.ALLOW) return false

        if (isRateLimited(origin)) return false

        val safeTitle = title.trim().take(MAX_TITLE_LENGTH).ifBlank { OriginNormalizer.extractDisplayHost(origin) }
        val safeBody = body.trim().take(MAX_BODY_LENGTH)

        // Validate target URL strictly: must be safe http(s) AND same-origin to prevent phishing/unsafe intents
        val safeTargetUrl = when {
            !rawTargetUrl.isNullOrBlank() &&
                OriginNormalizer.isSafeNavigationUrl(rawTargetUrl) &&
                OriginNormalizer.isSameOrigin(rawTargetUrl, origin) -> rawTargetUrl.trim()
            else -> origin
        }

        val resolvedWebsiteName = websiteName.trim().ifBlank { OriginNormalizer.extractDisplayHost(origin) }.take(80)
        val faviconUrl = SearchUrlResolver.buildFaviconUrl(origin)

        // Save to Aura Notification Center (Normal browsing only; never persist Incognito!)
        if (!isIncognito) {
            notificationDao.insert(
                WebsiteNotificationEntity(
                    origin = origin,
                    websiteName = resolvedWebsiteName,
                    faviconUrl = faviconUrl,
                    title = safeTitle,
                    message = safeBody,
                    targetUrl = safeTargetUrl,
                    timestamp = System.currentTimeMillis(),
                    isRead = false
                )
            )
        }

        // Dispatch real Android system notification if OS permission is granted
        if (androidChecker.checkStatus().notificationsGranted) {
            dispatchAndroidNotification(
                websiteName = resolvedWebsiteName,
                title = safeTitle,
                body = safeBody,
                targetUrl = safeTargetUrl,
                preferences = preferences
            )
        }
        return true
    }

    private fun dispatchAndroidNotification(
        websiteName: String,
        title: String,
        body: String,
        targetUrl: String,
        preferences: BrowserPreferences
    ) {
        ensureNotificationChannel(preferences)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            action = ACTION_OPEN_WEBSITE_NOTIFICATION
            putExtra(EXTRA_NOTIFICATION_URL, targetUrl)
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val requestCode = notificationIdCounter.incrementAndGet()
        val pendingIntent = PendingIntent.getActivity(
            context,
            requestCode,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body.ifBlank { websiteName })
            .setSubText(websiteName)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body.ifBlank { websiteName }))
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .setVisibility(mapLockScreenVisibility(preferences.notificationLockScreenVisibility))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)

        if (!preferences.notificationSoundEnabled) {
            builder.setSilent(true)
        } else if (preferences.notificationVibrationEnabled) {
            builder.setDefaults(NotificationCompat.DEFAULT_SOUND or NotificationCompat.DEFAULT_VIBRATE)
        } else {
            builder.setDefaults(NotificationCompat.DEFAULT_SOUND)
        }

        try {
            NotificationManagerCompat.from(context).notify(requestCode, builder.build())
        } catch (_: SecurityException) {
            // Respect OS denial cleanly without crashing
        }
    }

    private fun isRateLimited(origin: String): Boolean {
        val now = System.currentTimeMillis()
        val deque = recentPostsByOrigin.getOrPut(origin) { ArrayDeque() }
        synchronized(deque) {
            while (deque.isNotEmpty() && now - deque.first() > RATE_LIMIT_WINDOW_MS) {
                deque.removeFirst()
            }
            if (deque.size >= RATE_LIMIT_MAX_PER_WINDOW) {
                return true
            }
            deque.addLast(now)
            return false
        }
    }

    suspend fun markAsRead(id: Long) = notificationDao.markAsRead(id)
    suspend fun markAllAsRead() = notificationDao.markAllAsRead()
    suspend fun deleteNotification(id: Long) = notificationDao.deleteById(id)
    suspend fun deleteByOrigin(origin: String) {
        val normalized = OriginNormalizer.normalizeOrigin(origin) ?: origin
        notificationDao.deleteByOrigin(normalized)
    }
    suspend fun clearAllNotifications() = notificationDao.clearAll()

    companion object {
        const val CHANNEL_ID = "aura_website_notifications"
        const val ACTION_OPEN_WEBSITE_NOTIFICATION = "com.example.action.OPEN_WEBSITE_NOTIFICATION"
        const val EXTRA_NOTIFICATION_URL = "extra_website_notification_url"
        const val BRIDGE_NAME = "AuraWebNotifyBridge"

        private const val MAX_TITLE_LENGTH = 120
        private const val MAX_BODY_LENGTH = 400
        private const val RATE_LIMIT_WINDOW_MS = 60_000L
        private const val RATE_LIMIT_MAX_PER_WINDOW = 5

        fun mapLockScreenVisibility(visibility: NotificationLockScreenVisibility): Int = when (visibility) {
            NotificationLockScreenVisibility.PUBLIC -> NotificationCompat.VISIBILITY_PUBLIC
            NotificationLockScreenVisibility.PRIVATE -> NotificationCompat.VISIBILITY_PRIVATE
            NotificationLockScreenVisibility.SECRET -> NotificationCompat.VISIBILITY_SECRET
        }

        /**
         * Injects a standards-aligned foreground Web Notification API shim that routes
         * ONLY Notification.requestPermission() and new Notification() through Aura Browser's
         * strict origin-verified permission manager. Intentionally does NOT fake PushManager.
         */
        fun buildNotificationShimJs(initialPermission: PermissionState): String {
            val jsPerm = when (initialPermission) {
                PermissionState.ALLOW -> "granted"
                PermissionState.BLOCK -> "denied"
                PermissionState.ASK -> "default"
            }
            return """
                (function() {
                  if (typeof window.$BRIDGE_NAME === 'undefined') return;
                  if (window.__auraNotifyInstalled) {
                    window.__auraSetNotificationPermission('$jsPerm');
                    return;
                  }
                  window.__auraNotifyInstalled = true;
                  var currentPerm = '$jsPerm';
                  var pendingResolvers = {};
                  var seq = 0;

                  window.__auraSetNotificationPermission = function(state) {
                    currentPerm = state;
                  };
                  window.__auraResolveNotificationPermission = function(reqId, state) {
                    currentPerm = state;
                    var cb = pendingResolvers[reqId];
                    if (cb) {
                      delete pendingResolvers[reqId];
                      try { cb(state); } catch (e) {}
                    }
                  };

                  function AuraNotification(title, options) {
                    options = options || {};
                    this.title = String(title || '');
                    this.body = String(options.body || '');
                    this.tag = String(options.tag || '');
                    if (currentPerm === 'granted') {
                      try {
                        window.$BRIDGE_NAME.postNotification(
                          this.title,
                          this.body,
                          window.location.href
                        );
                      } catch (e) {}
                    }
                  }
                  Object.defineProperty(AuraNotification, 'permission', {
                    get: function() { return currentPerm; },
                    configurable: false
                  });
                  AuraNotification.requestPermission = function(callback) {
                    return new Promise(function(resolve) {
                      var reqId = 'n_' + (++seq);
                      pendingResolvers[reqId] = function(result) {
                        if (typeof callback === 'function') {
                          try { callback(result); } catch (e) {}
                        }
                        resolve(result);
                      };
                      try {
                        window.$BRIDGE_NAME.requestPermission(reqId);
                      } catch (e) {
                        delete pendingResolvers[reqId];
                        if (typeof callback === 'function') {
                          try { callback('denied'); } catch (e2) {}
                        }
                        resolve('denied');
                      }
                    });
                  };
                  try {
                    Object.defineProperty(window, 'Notification', {
                      value: AuraNotification,
                      writable: false,
                      configurable: false
                    });
                  } catch (e) {
                    window.Notification = AuraNotification;
                  }
                })();
            """.trimIndent()
        }
    }
}
