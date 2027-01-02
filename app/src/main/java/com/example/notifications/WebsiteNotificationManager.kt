package com.example.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.provider.Settings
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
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
 * Callback bridge for a live engine WebNotification instance (e.g., GeckoView WebNotification).
 */
interface LiveWebNotificationHandle {
    fun notifyShown()
    fun notifyClicked()
    fun notifyDismissed()
}

/**
 * Dedicated WebsiteNotificationManager for VEYRA Browser.
 *
 * - Routes real GeckoView `WebNotificationDelegate` events and foreground API notifications.
 * - Strictly enforces BOTH website origin consent (Room DB) AND Android POST_NOTIFICATIONS.
 * - Never exposes or persists Incognito / private browsing notifications.
 * - Sanitizes all titles, messages, website names, and target URLs against spoofing/control chars.
 * - Tracks active notifications & subscriptions per exact origin so revocation cancels immediately.
 * - Honestly reports `supportsBackgroundWebPush = false` (no fake background push simulation).
 */
class WebsiteNotificationManager(
    private val context: Context,
    private val notificationDao: WebsiteNotificationDao,
    private val permissionRepository: WebsitePermissionRepository,
    private val androidChecker: AndroidPermissionChecker,
    val subscriptionStore: WebsiteNotificationSubscriptionStore = WebsiteNotificationSubscriptionStore(context),
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val faviconLoader: suspend (String) -> Bitmap? = { iconUrl -> fetchFaviconBitmapSafely(iconUrl) }
) {
    private val systemNotificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private val notificationIdCounter = AtomicInteger(2000)

    // Rate limiting: timestamps per origin (max 5 notifications per 60s)
    private val recentPostsByOrigin = ConcurrentHashMap<String, ArrayDeque<Long>>()

    // Active notification tracking: origin -> (tag -> ActiveNotifEntry)
    private data class ActiveNotifEntry(
        val notificationId: Int,
        val handle: LiveWebNotificationHandle?
    )

    private val activeNotificationsByOrigin = ConcurrentHashMap<String, ConcurrentHashMap<String, ActiveNotifEntry>>()

    val allNotifications: Flow<List<WebsiteNotificationEntity>> = notificationDao.observeAll()
    val unreadCount: Flow<Int> = notificationDao.observeUnreadCount()

    init {
        ensureNotificationChannel(BrowserPreferences())
    }

    fun inspectCapabilities(): WebNotificationCapabilities {
        return WebNotificationCapabilities(
            webViewPackageName = "org.mozilla.geckoview",
            webViewVersionName = com.example.browser.GeckoRuntimeProvider.GECKOVIEW_VERSION,
            supportsInPageNotifications = true,
            supportsAndroidNotificationChannels = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O,
            supportsBackgroundWebPush = false,
            capabilitySummary = "Native foreground and active-session website notifications run through GeckoRuntime.webNotificationDelegate, Android Notification Channels, and VEYRA Notification Center. Closed-app background Web Push for arbitrary websites requires a dedicated VAPID/Autopush/FCM relay server and is honestly marked unavailable."
        )
    }

    fun ensureNotificationChannel(preferences: BrowserPreferences) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Website Notifications",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Notifications sent by approved websites in VEYRA Browser"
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
     *
     * Enforces:
     * 1. Global website notifications toggle
     * 2. Exact normalized HTTPS/loopback origin validation
     * 3. Explicit per-origin Room consent (`ALLOW`)
     * 4. Android OS `POST_NOTIFICATIONS` permission on Android 13+
     * 5. Per-origin burst rate limit (5 / 60s)
     * 6. Text sanitization + same-origin safe target URL validation
     * 7. Strict Incognito privacy (never persists to Room, never leaks to Android shade/lock screen)
     */
    suspend fun postWebsiteNotification(
        rawOrigin: String?,
        websiteName: String,
        title: String,
        body: String,
        rawTargetUrl: String?,
        tabId: String,
        isIncognito: Boolean,
        preferences: BrowserPreferences,
        rawTag: String? = null,
        rawIconUrl: String? = null,
        liveHandle: LiveWebNotificationHandle? = null
    ): Boolean {
        if (!preferences.websiteNotificationsEnabled) {
            liveHandle?.notifyDismissed()
            return false
        }

        val origin = OriginNormalizer.normalizeOrigin(rawOrigin) ?: run {
            liveHandle?.notifyDismissed()
            return false
        }
        if (!OriginNormalizer.isSecureOrigin(origin)) {
            liveHandle?.notifyDismissed()
            return false
        }

        // Strict private browsing protection: never expose private browsing notifications on OS shade
        if (isIncognito) {
            liveHandle?.notifyDismissed()
            return false
        }

        val permState = permissionRepository.resolvePermissionState(
            origin,
            WebsitePermissionType.NOTIFICATIONS,
            tabId,
            isIncognito = false
        )
        if (permState != PermissionState.ALLOW) {
            liveHandle?.notifyDismissed()
            return false
        }

        // Two-level OS gate: block completely when Android POST_NOTIFICATIONS is denied
        if (!androidChecker.checkStatus().notificationsGranted) {
            liveHandle?.notifyDismissed()
            return false
        }

        if (isRateLimited(origin)) {
            liveHandle?.notifyDismissed()
            return false
        }

        val displayHost = OriginNormalizer.extractDisplayHost(origin)
        val safeTitle = sanitizeNotificationText(title, MAX_TITLE_LENGTH).ifBlank { displayHost }
        val safeBody = sanitizeNotificationText(body, MAX_BODY_LENGTH)
        val resolvedWebsiteName = sanitizeNotificationText(websiteName, MAX_WEBSITE_NAME_LENGTH).ifBlank { displayHost }
        val safeTag = sanitizeNotificationText(rawTag.orEmpty(), 96).ifBlank { "default_${notificationIdCounter.get() + 1}" }

        // Validate target URL strictly: must be safe http(s) AND same-origin to prevent phishing/unsafe intents
        val safeTargetUrl = when {
            !rawTargetUrl.isNullOrBlank() &&
                OriginNormalizer.isSafeNavigationUrl(rawTargetUrl) &&
                OriginNormalizer.isSameOrigin(rawTargetUrl, origin) -> rawTargetUrl.trim()
            else -> origin
        }

        val candidateFaviconUrl = when {
            !rawIconUrl.isNullOrBlank() &&
                OriginNormalizer.isSafeNavigationUrl(rawIconUrl) &&
                OriginNormalizer.isSecureOrigin(rawIconUrl) -> rawIconUrl.trim()
            else -> SearchUrlResolver.buildFaviconUrl(origin)
        }

        // Track normal-mode subscription metadata (no sensitive payload stored)
        subscriptionStore.registerOrTouch(
            rawOrigin = origin,
            scope = if (liveHandle != null) "geckoview-session" else "foreground-session",
            isIncognito = false
        )

        // Save to VEYRA Notification Center (Normal browsing only)
        notificationDao.insert(
            WebsiteNotificationEntity(
                origin = origin,
                websiteName = resolvedWebsiteName,
                faviconUrl = candidateFaviconUrl,
                title = safeTitle,
                message = safeBody,
                targetUrl = safeTargetUrl,
                timestamp = clock(),
                isRead = false
            )
        )

        val largeIcon = runCatching {
            if (!candidateFaviconUrl.isNullOrBlank()) faviconLoader(candidateFaviconUrl) else null
        }.getOrNull()

        val notifId = dispatchAndroidNotification(
            origin = origin,
            tag = safeTag,
            websiteName = resolvedWebsiteName,
            title = safeTitle,
            body = safeBody,
            targetUrl = safeTargetUrl,
            largeIcon = largeIcon,
            preferences = preferences
        )

        val originMap = activeNotificationsByOrigin.getOrPut(origin) { ConcurrentHashMap() }
        // If replacing an existing notification with the same tag, notify the older handle safely
        originMap.put(safeTag, ActiveNotifEntry(notifId, liveHandle))?.handle?.notifyDismissed()
        liveHandle?.notifyShown()
        return true
    }

    /**
     * Handles `WebNotificationDelegate.onCloseNotification` from GeckoView.
     */
    fun onEngineNotificationClosed(rawOrigin: String?, rawTag: String?) {
        val origin = OriginNormalizer.normalizeOrigin(rawOrigin) ?: return
        val tag = sanitizeNotificationText(rawTag.orEmpty(), 96)
        val entry = activeNotificationsByOrigin[origin]?.remove(tag) ?: return
        runCatching { NotificationManagerCompat.from(context).cancel(entry.notificationId) }
        entry.handle?.notifyDismissed()
    }

    /**
     * Invoked when the user taps a native website notification in Android's shade.
     */
    fun onNotificationClicked(rawOrigin: String?, rawTag: String?) {
        val origin = OriginNormalizer.normalizeOrigin(rawOrigin) ?: return
        val tag = sanitizeNotificationText(rawTag.orEmpty(), 96)
        val entry = activeNotificationsByOrigin[origin]?.remove(tag) ?: return
        entry.handle?.notifyClicked()
    }

    /**
     * Immediately revokes active OS notifications and removes notification subscriptions
     * for [rawOrigin] (called whenever website notification permission is blocked/reset).
     */
    fun revokeOriginNotifications(rawOrigin: String?) {
        val origin = OriginNormalizer.normalizeOrigin(rawOrigin) ?: return
        subscriptionStore.removeForOrigin(origin)
        recentPostsByOrigin.remove(origin)
        val activeMap = activeNotificationsByOrigin.remove(origin) ?: return
        val compat = NotificationManagerCompat.from(context)
        activeMap.values.forEach { entry ->
            runCatching { compat.cancel(entry.notificationId) }
            entry.handle?.notifyDismissed()
        }
    }

    /**
     * Cancels all active website notifications and clears all tracked subscriptions.
     */
    fun revokeAllOriginNotifications() {
        subscriptionStore.clearAll()
        recentPostsByOrigin.clear()
        val compat = NotificationManagerCompat.from(context)
        activeNotificationsByOrigin.values.forEach { map ->
            map.values.forEach { entry ->
                runCatching { compat.cancel(entry.notificationId) }
                entry.handle?.notifyDismissed()
            }
        }
        activeNotificationsByOrigin.clear()
    }

    private fun dispatchAndroidNotification(
        origin: String,
        tag: String,
        websiteName: String,
        title: String,
        body: String,
        targetUrl: String,
        largeIcon: Bitmap?,
        preferences: BrowserPreferences
    ): Int {
        ensureNotificationChannel(preferences)
        val existingId = activeNotificationsByOrigin[origin]?.get(tag)?.notificationId
        val notifId = existingId ?: notificationIdCounter.incrementAndGet()

        val openIntent = Intent(context, MainActivity::class.java).apply {
            action = ACTION_OPEN_WEBSITE_NOTIFICATION
            putExtra(EXTRA_NOTIFICATION_URL, targetUrl)
            putExtra(EXTRA_NOTIFICATION_ORIGIN, origin)
            putExtra(EXTRA_NOTIFICATION_TAG, tag)
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            notifId,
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
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)

        if (largeIcon != null && !largeIcon.isRecycled) {
            builder.setLargeIcon(largeIcon)
        }

        if (!preferences.notificationSoundEnabled) {
            builder.setSilent(true)
        } else if (preferences.notificationVibrationEnabled) {
            builder.setDefaults(NotificationCompat.DEFAULT_SOUND or NotificationCompat.DEFAULT_VIBRATE)
        } else {
            builder.setDefaults(NotificationCompat.DEFAULT_SOUND)
        }

        try {
            NotificationManagerCompat.from(context).notify(notifId, builder.build())
        } catch (_: SecurityException) {
            // Respect OS denial cleanly without crashing
        }
        return notifId
    }

    private fun isRateLimited(origin: String): Boolean {
        val now = clock()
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
    suspend fun clearAllNotifications() {
        notificationDao.clearAll()
        revokeAllOriginNotifications()
    }

    companion object {
        const val CHANNEL_ID = "aura_website_notifications"
        const val ACTION_OPEN_WEBSITE_NOTIFICATION = "com.example.action.OPEN_WEBSITE_NOTIFICATION"
        const val EXTRA_NOTIFICATION_URL = "extra_website_notification_url"
        const val EXTRA_NOTIFICATION_ORIGIN = "extra_website_notification_origin"
        const val EXTRA_NOTIFICATION_TAG = "extra_website_notification_tag"
        const val BRIDGE_NAME = "AuraWebNotifyBridge"

        private const val MAX_TITLE_LENGTH = 120
        private const val MAX_BODY_LENGTH = 400
        private const val MAX_WEBSITE_NAME_LENGTH = 80
        private const val MAX_FAVICON_BYTES = 128 * 1024
        private const val MAX_LARGE_ICON_PX = 128
        private const val RATE_LIMIT_WINDOW_MS = 60_000L
        private const val RATE_LIMIT_MAX_PER_WINDOW = 5

        /**
         * Strips control characters, Unicode BiDi override characters, and excessive whitespace
         * to prevent notification shade spoofing or rendering corruption.
         */
        fun sanitizeNotificationText(raw: String, maxLength: Int): String {
            if (raw.isEmpty() || maxLength <= 0) return ""
            val cleaned = buildString(raw.length) {
                var prevSpace = false
                for (ch in raw) {
                    val isControl = ch.code < 0x20 || ch.code == 0x7F
                    val isBidiOverride = ch.code in 0x202A..0x202E || ch.code in 0x2066..0x2069 || ch.code == 0x200E || ch.code == 0x200F
                    if (isBidiOverride) continue
                    if (isControl || ch.isWhitespace()) {
                        if (!prevSpace && isNotEmpty()) {
                            append(' ')
                            prevSpace = true
                        }
                    } else {
                        append(ch)
                        prevSpace = false
                    }
                }
            }.trim()
            return cleaned.take(maxLength)
        }

        fun mapLockScreenVisibility(visibility: NotificationLockScreenVisibility): Int = when (visibility) {
            NotificationLockScreenVisibility.PUBLIC -> NotificationCompat.VISIBILITY_PUBLIC
            NotificationLockScreenVisibility.PRIVATE -> NotificationCompat.VISIBILITY_PRIVATE
            NotificationLockScreenVisibility.SECRET -> NotificationCompat.VISIBILITY_SECRET
        }

        private suspend fun fetchFaviconBitmapSafely(iconUrl: String): Bitmap? = withContext(Dispatchers.IO) {
            if (!OriginNormalizer.isSecureOrigin(iconUrl)) return@withContext null
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(iconUrl).openConnection() as? HttpURLConnection)?.apply {
                    connectTimeout = 2500
                    readTimeout = 2500
                    instanceFollowRedirects = false
                    requestMethod = "GET"
                } ?: return@withContext null
                if (connection.responseCode !in 200..299) return@withContext null
                val bytes = connection.inputStream.use { input ->
                    val out = java.io.ByteArrayOutputStream()
                    val buf = ByteArray(4096)
                    var total = 0
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        total += read
                        if (total > MAX_FAVICON_BYTES) return@withContext null
                        out.write(buf, 0, read)
                    }
                    out.toByteArray()
                }
                val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@withContext null
                if (decoded.width > MAX_LARGE_ICON_PX || decoded.height > MAX_LARGE_ICON_PX) {
                    Bitmap.createScaledBitmap(decoded, MAX_LARGE_ICON_PX, MAX_LARGE_ICON_PX, true).also {
                        if (it !== decoded) decoded.recycle()
                    }
                } else {
                    decoded
                }
            } catch (_: Throwable) {
                null
            } finally {
                runCatching { connection?.disconnect() }
            }
        }

        /**
         * Injects a standards-aligned foreground Web Notification API shim for legacy WebView
         * contexts. Active GeckoView browsing uses native `GeckoRuntime.webNotificationDelegate`.
         * Intentionally does NOT fake `PushManager`.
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
