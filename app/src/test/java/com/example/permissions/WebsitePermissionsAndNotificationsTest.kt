package com.example.permissions

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.net.Uri
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.database.AuraDatabase
import com.example.notifications.LiveWebNotificationHandle
import com.example.notifications.NotificationRoutableTab
import com.example.notifications.NotificationRouteAction
import com.example.notifications.NotificationTabRouter
import com.example.notifications.WebsiteNotificationManager
import com.example.notifications.WebsiteNotificationSubscriptionStore
import com.example.settings.BrowserPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

/**
 * Comprehensive verification suite covering all 12 production permission & notification scenarios.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WebsitePermissionsAndNotificationsTest {

    private lateinit var app: Application
    private lateinit var context: Context
    private lateinit var db: AuraDatabase
    private lateinit var repository: WebsitePermissionRepository
    private lateinit var androidChecker: AndroidPermissionChecker
    private lateinit var subscriptionStore: WebsiteNotificationSubscriptionStore
    private lateinit var notificationManager: WebsiteNotificationManager
    private lateinit var systemNotifManager: NotificationManager
    private val testDispatcher = UnconfinedTestDispatcher()
    private val testScope = CoroutineScope(testDispatcher)

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        app = ApplicationProvider.getApplicationContext()
        context = app
        db = Room.inMemoryDatabaseBuilder(context, AuraDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .setTransactionExecutor { it.run() }
            .build()
        repository = WebsitePermissionRepository(db.websitePermissionDao())
        androidChecker = AndroidPermissionChecker(context)
        subscriptionStore = WebsiteNotificationSubscriptionStore(context)
        subscriptionStore.clearAll()
        systemNotifManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        systemNotifManager.cancelAll()
        notificationManager = WebsiteNotificationManager(
            context = context,
            notificationDao = db.websiteNotificationDao(),
            permissionRepository = repository,
            androidChecker = androidChecker,
            subscriptionStore = subscriptionStore,
            faviconLoader = { null }
        )
    }

    @After
    fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    // 1. Camera denied without user consent
    @Test
    fun `01 camera is denied without user consent`() = runBlocking {
        shadowOf(app).grantPermissions(Manifest.permission.CAMERA)
        val manager = WebViewPermissionManager(
            repository = repository,
            androidChecker = androidChecker,
            scope = testScope,
            onRequestAndroidPermissions = { perms, cb -> cb(perms.associateWith { true }) },
            onStatusFeedback = {}
        )
        val req = FakePermissionRequest(
            originUri = Uri.parse("https://cam.example"),
            requestedResources = arrayOf(PermissionRequest.RESOURCE_VIDEO_CAPTURE)
        )
        manager.handleWebPermissionRequest("tab-1", req, isIncognito = false)

        // Must NOT auto-grant even though OS CAMERA is granted
        assertTrue(req.grantedResources.isEmpty())
        val prompt = manager.activePrompt.value
        assertNotNull(prompt)

        manager.onUserDecision(prompt!!.id, PermissionDecision.BLOCK)
        assertTrue(req.denied)
        assertTrue(req.grantedResources.isEmpty())
    }

    // 2. Camera granted only after website consent AND Android permission
    @Test
    fun `02 camera granted only after both website consent and Android CAMERA permission`() = runBlocking {
        shadowOf(app).denyPermissions(Manifest.permission.CAMERA)
        val manager = WebViewPermissionManager(
            repository = repository,
            androidChecker = androidChecker,
            scope = testScope,
            onRequestAndroidPermissions = { perms, cb ->
                shadowOf(app).grantPermissions(*perms.toTypedArray())
                cb(perms.associateWith { true })
            },
            onStatusFeedback = {}
        )
        val req = FakePermissionRequest(
            originUri = Uri.parse("https://video.example"),
            requestedResources = arrayOf(PermissionRequest.RESOURCE_VIDEO_CAPTURE)
        )
        manager.handleWebPermissionRequest("tab-1", req, isIncognito = false)
        val prompt = manager.activePrompt.value!!
        assertTrue(prompt.requiresAndroidPermission)

        manager.onUserDecision(prompt.id, PermissionDecision.ALLOW_WHILE_USING)
        assertFalse(req.denied)
        assertEquals(listOf(PermissionRequest.RESOURCE_VIDEO_CAPTURE), req.grantedResources)
    }

    // 3. Microphone denied when Android permission is missing
    @Test
    fun `03 microphone denied when Android RECORD_AUDIO permission is missing`() = runBlocking {
        shadowOf(app).denyPermissions(Manifest.permission.RECORD_AUDIO)
        repository.setPermissionState(
            rawOrigin = "https://voice.example",
            type = WebsitePermissionType.MICROPHONE,
            state = PermissionState.ALLOW,
            isIncognito = false
        )
        val manager = WebViewPermissionManager(
            repository = repository,
            androidChecker = androidChecker,
            scope = testScope,
            onRequestAndroidPermissions = { perms, cb -> cb(perms.associateWith { false }) },
            onStatusFeedback = {}
        )
        val req = FakePermissionRequest(
            originUri = Uri.parse("https://voice.example"),
            requestedResources = arrayOf(PermissionRequest.RESOURCE_AUDIO_CAPTURE)
        )
        manager.handleWebPermissionRequest("tab-1", req, isIncognito = false)

        // Even with persisted site ALLOW, missing OS permission forces DENY
        assertTrue(req.denied)
        assertTrue(req.grantedResources.isEmpty())
    }

    // 4. Location denied without origin approval
    @Test
    fun `04 location is denied without origin approval`() = runBlocking {
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        var geoResult: Boolean? = null
        val cb = GeolocationPermissions.Callback { _, allow, _ -> geoResult = allow }
        val manager = WebViewPermissionManager(
            repository = repository,
            androidChecker = androidChecker,
            scope = testScope,
            onRequestAndroidPermissions = { perms, result -> result(perms.associateWith { true }) },
            onStatusFeedback = {}
        )
        manager.handleGeolocationPrompt("tab-loc", "https://maps.example", cb, isIncognito = false)
        assertNull(geoResult) // Must wait for explicit origin approval

        val prompt = manager.activePrompt.value!!
        manager.onUserDecision(prompt.id, PermissionDecision.BLOCK)
        assertEquals(false, geoResult)
    }

    // 5. Website A cannot use Website B's permission (scheme, port, subdomain, trailing dot)
    @Test
    fun `05 strict origin isolation prevents scheme port subdomain or trailing dot bypass`() = runBlocking {
        repository.saveUserDecision(
            rawOrigin = "https://a.example.",
            type = WebsitePermissionType.CAMERA,
            decision = PermissionDecision.ALLOW_WHILE_USING,
            tabId = "tab-1",
            isIncognito = false
        )

        assertEquals(
            PermissionState.ALLOW,
            repository.resolvePermissionState("https://a.example/call", WebsitePermissionType.CAMERA, "tab-1", false)
        )
        assertEquals(
            PermissionState.ALLOW,
            repository.resolvePermissionState("https://a.example.:443/call", WebsitePermissionType.CAMERA, "tab-1", false)
        )
        // Different site, scheme, port, and subdomain MUST remain ASK
        assertEquals(
            PermissionState.ASK,
            repository.resolvePermissionState("https://b.example/call", WebsitePermissionType.CAMERA, "tab-1", false)
        )
        assertEquals(
            PermissionState.ASK,
            repository.resolvePermissionState("http://a.example/call", WebsitePermissionType.CAMERA, "tab-1", false)
        )
        assertEquals(
            PermissionState.ASK,
            repository.resolvePermissionState("https://a.example:8443/call", WebsitePermissionType.CAMERA, "tab-1", false)
        )
        assertEquals(
            PermissionState.ASK,
            repository.resolvePermissionState("https://sub.a.example/call", WebsitePermissionType.CAMERA, "tab-1", false)
        )
        assertFalse(OriginNormalizer.isSameOrigin("https://a.example", "https://evil-a.example"))
    }

    // 6. Permission survives app restart (file-backed Room DB reopen)
    @Test
    fun `06 persisted permission survives database close and app restart`() = runBlocking {
        val dbFile = File(context.cacheDir, "restart_perm_test_${System.nanoTime()}.db")
        try {
            val db1 = Room.databaseBuilder(context, AuraDatabase::class.java, dbFile.absolutePath)
                .allowMainThreadQueries()
                .build()
            val repo1 = WebsitePermissionRepository(db1.websitePermissionDao())
            repo1.saveUserDecision(
                rawOrigin = "https://meet.example:8443",
                type = WebsitePermissionType.MICROPHONE,
                decision = PermissionDecision.ALLOW_WHILE_USING,
                tabId = "tab-1",
                isIncognito = false
            )
            db1.close()

            val db2 = Room.databaseBuilder(context, AuraDatabase::class.java, dbFile.absolutePath)
                .allowMainThreadQueries()
                .build()
            val repo2 = WebsitePermissionRepository(db2.websitePermissionDao())
            val restored = repo2.resolvePermissionState(
                rawOrigin = "https://meet.example:8443/room/42",
                type = WebsitePermissionType.MICROPHONE,
                tabId = "tab-99",
                isIncognito = false
            )
            assertEquals(PermissionState.ALLOW, restored)
            db2.close()
        } finally {
            dbFile.delete()
            File("${dbFile.path}-wal").delete()
            File("${dbFile.path}-shm").delete()
        }
    }

    // 7. Revoked permissions stop working immediately (pending prompts + OS notification + subscription)
    @Test
    fun `07 revoking permission immediately cancels pending prompts active notifications and subscriptions`() = runBlocking {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val manager = WebViewPermissionManager(
            repository = repository,
            androidChecker = androidChecker,
            scope = testScope,
            onRequestAndroidPermissions = { perms, cb -> cb(perms.associateWith { true }) },
            onStatusFeedback = {}
        )

        val pendingCam = FakePermissionRequest(
            originUri = Uri.parse("https://revoke.example"),
            requestedResources = arrayOf(PermissionRequest.RESOURCE_VIDEO_CAPTURE)
        )
        manager.handleWebPermissionRequest("tab-1", pendingCam, isIncognito = false)
        assertNotNull(manager.activePrompt.value)

        // Revoke pending permission for exact origin
        manager.revokePendingForOriginAndType("https://revoke.example", WebsitePermissionType.CAMERA)
        assertTrue(pendingCam.denied)
        assertNull(manager.activePrompt.value)

        // Grant notifications, post one, then revoke -> OS notification & subscription vanish immediately
        repository.setPermissionState(
            rawOrigin = "https://revoke.example",
            type = WebsitePermissionType.NOTIFICATIONS,
            state = PermissionState.ALLOW,
            isIncognito = false
        )
        val handle = RecordingNotificationHandle()
        assertTrue(
            notificationManager.postWebsiteNotification(
                rawOrigin = "https://revoke.example",
                websiteName = "Revoke Site",
                title = "Hello",
                body = "Active alert",
                rawTargetUrl = "https://revoke.example/inbox",
                tabId = "tab-1",
                isIncognito = false,
                preferences = BrowserPreferences(websiteNotificationsEnabled = true),
                rawTag = "msg-1",
                liveHandle = handle
            )
        )
        assertTrue(handle.shown)
        assertTrue(subscriptionStore.hasSubscription("https://revoke.example"))
        assertEquals(1, shadowOf(systemNotifManager).allNotifications.size)

        repository.setPermissionState(
            rawOrigin = "https://revoke.example",
            type = WebsitePermissionType.NOTIFICATIONS,
            state = PermissionState.BLOCK,
            isIncognito = false
        )
        notificationManager.revokeOriginNotifications("https://revoke.example")

        assertTrue(handle.dismissed)
        assertFalse(subscriptionStore.hasSubscription("https://revoke.example"))
        assertEquals(0, shadowOf(systemNotifManager).allNotifications.size)
        assertEquals(
            PermissionState.BLOCK,
            repository.resolvePermissionState("https://revoke.example", WebsitePermissionType.NOTIFICATIONS, "tab-1", false)
        )
    }

    // 8. Notification blocked when website consent is denied
    @Test
    fun `08 notification blocked when website consent is denied`() = runBlocking {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        repository.setPermissionState(
            rawOrigin = "https://blocked.example",
            type = WebsitePermissionType.NOTIFICATIONS,
            state = PermissionState.BLOCK,
            isIncognito = false
        )
        val handle = RecordingNotificationHandle()

        val posted = notificationManager.postWebsiteNotification(
            rawOrigin = "https://blocked.example",
            websiteName = "Blocked",
            title = "Nope",
            body = "Should not show",
            rawTargetUrl = "https://blocked.example",
            tabId = "tab-1",
            isIncognito = false,
            preferences = BrowserPreferences(websiteNotificationsEnabled = true),
            liveHandle = handle
        )
        assertFalse(posted)
        assertTrue(handle.dismissed)
        assertFalse(handle.shown)
        assertEquals(0, shadowOf(systemNotifManager).allNotifications.size)
        assertTrue(db.websiteNotificationDao().observeAll().first().isEmpty())
    }

    // 9. Notification blocked when Android notification permission is denied
    @Test
    fun `09 notification blocked when Android POST_NOTIFICATIONS is denied`() = runBlocking {
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        repository.setPermissionState(
            rawOrigin = "https://allowed-site.example",
            type = WebsitePermissionType.NOTIFICATIONS,
            state = PermissionState.ALLOW,
            isIncognito = false
        )
        val handle = RecordingNotificationHandle()

        val posted = notificationManager.postWebsiteNotification(
            rawOrigin = "https://allowed-site.example",
            websiteName = "Allowed Site",
            title = "Alert",
            body = "Should be blocked by OS",
            rawTargetUrl = "https://allowed-site.example/alert",
            tabId = "tab-1",
            isIncognito = false,
            preferences = BrowserPreferences(websiteNotificationsEnabled = true),
            liveHandle = handle
        )
        assertFalse(posted)
        assertTrue(handle.dismissed)
        assertFalse(handle.shown)
        assertEquals(0, shadowOf(systemNotifManager).allNotifications.size)
        assertTrue(db.websiteNotificationDao().observeAll().first().isEmpty())
        assertFalse(subscriptionStore.hasSubscription("https://allowed-site.example"))
    }

    // 10. Authorized foreground notifications appear in Android NotificationManager with sanitization
    @Test
    fun `10 authorized foreground notification posts to Android NotificationManager with sanitized text and extras`() = runBlocking {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        repository.setPermissionState(
            rawOrigin = "https://chat.example",
            type = WebsitePermissionType.NOTIFICATIONS,
            state = PermissionState.ALLOW,
            isIncognito = false
        )
        val handle = RecordingNotificationHandle()

        val posted = notificationManager.postWebsiteNotification(
            rawOrigin = "https://chat.example",
            websiteName = "Chat\u202EApp",
            title = "New\nMessage\u202E",
            body = "Hello\u0007 world\u2066!",
            rawTargetUrl = "https://chat.example/room/7",
            tabId = "tab-1",
            isIncognito = false,
            preferences = BrowserPreferences(websiteNotificationsEnabled = true),
            rawTag = "room-7",
            liveHandle = handle
        )
        assertTrue(posted)
        assertTrue(handle.shown)

        val postedList = shadowOf(systemNotifManager).allNotifications
        assertEquals(1, postedList.size)
        val notif = postedList.first()
        assertEquals(WebsiteNotificationManager.CHANNEL_ID, notif.channelId)
        assertEquals("New Message", notif.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString())
        assertEquals("Hello world!", notif.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString())
        assertEquals("ChatApp", notif.extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString())

        val savedIntent = shadowOf(notif.contentIntent).savedIntent
        assertEquals("https://chat.example/room/7", savedIntent.getStringExtra(WebsiteNotificationManager.EXTRA_NOTIFICATION_URL))
        assertEquals("https://chat.example", savedIntent.getStringExtra(WebsiteNotificationManager.EXTRA_NOTIFICATION_ORIGIN))
        assertEquals("room-7", savedIntent.getStringExtra(WebsiteNotificationManager.EXTRA_NOTIFICATION_TAG))
    }

    // 11. Notification tap opens the correct website & avoids duplicate tabs
    @Test
    fun `11 notification tap routes to matching tab without duplicating and blocks unsafe URLs`() {
        val openTabs = listOf(
            NotificationRoutableTab(id = "incog-1", url = "https://chat.example/room/7", isIncognito = true, isHomePage = false),
            NotificationRoutableTab(id = "norm-1", url = "https://news.example/home", isIncognito = false, isHomePage = false),
            NotificationRoutableTab(id = "norm-2", url = "https://chat.example/inbox", isIncognito = false, isHomePage = false)
        )

        // Exact URL match on normal tab -> focus without reload
        assertEquals(
            NotificationRouteAction.FocusExistingNoReload("norm-1"),
            NotificationTabRouter.resolve("https://news.example/home/", openTabs)
        )

        // Same origin on normal tab (ignoring incognito tab!) -> reuse normal tab
        assertEquals(
            NotificationRouteAction.NavigateExistingTab("norm-2", "https://chat.example/room/7"),
            NotificationTabRouter.resolve("https://chat.example/room/7", openTabs)
        )

        // Different origin with blank home tab -> reuse home tab
        val withHome = openTabs + NotificationRoutableTab(id = "home-1", url = "", isIncognito = false, isHomePage = true)
        assertEquals(
            NotificationRouteAction.NavigateExistingTab("home-1", "https://docs.example/guide"),
            NotificationTabRouter.resolve("https://docs.example/guide", withHome)
        )

        // Different origin with no home tab -> create one new normal tab
        assertEquals(
            NotificationRouteAction.OpenNewTab("https://docs.example/guide"),
            NotificationTabRouter.resolve("https://docs.example/guide", openTabs)
        )

        // Unsafe URLs blocked strictly
        assertEquals(
            NotificationRouteAction.BlockUnsafe,
            NotificationTabRouter.resolve("javascript:alert(1)", openTabs)
        )
        assertEquals(
            NotificationRouteAction.BlockUnsafe,
            NotificationTabRouter.resolve("file:///data/data/secret", openTabs)
        )
    }

    // 12. Unsupported background Web Push and Web Bluetooth are honestly reported
    @Test
    fun `12 unsupported background Web Push and Web Bluetooth are never falsely reported as working`() {
        val notifCaps = notificationManager.inspectCapabilities()
        assertFalse(notifCaps.supportsBackgroundWebPush)
        assertTrue(notifCaps.supportsInPageNotifications)

        val caps = WebsitePermissionCapabilities.getAll()
        val bluetooth = caps.first { it.id == "bluetooth" }
        val bgPush = caps.first { it.id == "background_web_push" }
        assertFalse(bluetooth.isSupported)
        assertFalse(bgPush.isSupported)
    }

    private class RecordingNotificationHandle : LiveWebNotificationHandle {
        var shown = false
        var clicked = false
        var dismissed = false
        override fun notifyShown() { shown = true }
        override fun notifyClicked() { clicked = true }
        override fun notifyDismissed() { dismissed = true }
    }

    private class FakePermissionRequest(
        private val originUri: Uri,
        private val requestedResources: Array<String>
    ) : PermissionRequest() {
        var denied: Boolean = false
            private set
        val grantedResources = mutableListOf<String>()

        override fun getOrigin(): Uri = originUri
        override fun getResources(): Array<String> = requestedResources
        override fun grant(resources: Array<out String>?) {
            resources?.let { grantedResources.addAll(it) }
        }
        override fun deny() {
            denied = true
        }
    }
}
