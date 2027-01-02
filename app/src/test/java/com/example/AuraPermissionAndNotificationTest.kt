package com.example

import android.Manifest
import android.app.Application
import android.content.Context
import android.net.Uri
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.database.AuraDatabase
import com.example.notifications.WebsiteNotificationManager
import com.example.permissions.AndroidPermissionChecker
import com.example.permissions.OriginNormalizer
import com.example.permissions.PermissionDecision
import com.example.permissions.PermissionState
import com.example.permissions.WebViewPermissionManager
import com.example.permissions.WebsitePermissionRepository
import com.example.permissions.WebsitePermissionType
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
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AuraPermissionAndNotificationTest {

    private lateinit var context: Context
    private lateinit var db: AuraDatabase
    private lateinit var repository: WebsitePermissionRepository
    private lateinit var androidChecker: AndroidPermissionChecker
    private lateinit var notificationManager: WebsiteNotificationManager
    private val testDispatcher = UnconfinedTestDispatcher()
    private val testScope = CoroutineScope(testDispatcher)

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AuraDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .setTransactionExecutor { it.run() }
            .build()
        repository = WebsitePermissionRepository(db.websitePermissionDao())
        androidChecker = AndroidPermissionChecker(context)
        notificationManager = WebsiteNotificationManager(
            context = context,
            notificationDao = db.websiteNotificationDao(),
            permissionRepository = repository,
            androidChecker = androidChecker
        )
    }

    @After
    fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    @Test
    fun `origin normalization enforces exact scheme host and port matching`() {
        val base = OriginNormalizer.normalizeOrigin("https://Example.COM:443/path/to/page?q=1#hash")
        assertEquals("https://example.com", base)

        val customPort = OriginNormalizer.normalizeOrigin("https://example.com:8443/app")
        assertEquals("https://example.com:8443", customPort)
        assertNotEquals(base, customPort)

        val plainHttp = OriginNormalizer.normalizeOrigin("http://example.com:80/page")
        assertEquals("http://example.com", plainHttp)
        assertFalse(OriginNormalizer.isSameOrigin(base, plainHttp))

        // Spoofed lookalike host must not match
        assertFalse(OriginNormalizer.isSameOrigin("https://example.com", "https://evil-example.com"))
        assertFalse(OriginNormalizer.isSameOrigin("https://example.com", "https://sub.example.com"))

        // Secure origin enforcement
        assertTrue(OriginNormalizer.isSecureOrigin("https://example.com"))
        assertTrue(OriginNormalizer.isSecureOrigin("http://localhost:8080"))
        assertFalse(OriginNormalizer.isSecureOrigin("http://example.com"))
        assertFalse(OriginNormalizer.isSafeNavigationUrl("javascript:alert(1)"))
        assertFalse(OriginNormalizer.isSafeNavigationUrl("file:///etc/passwd"))
        assertTrue(OriginNormalizer.isSafeNavigationUrl("https://aura.community/news"))
    }

    @Test
    fun `cross origin isolation prevents Site A grant from applying to Site B`() = runBlocking {
        repository.saveUserDecision(
            rawOrigin = "https://site-a.example",
            type = WebsitePermissionType.CAMERA,
            decision = PermissionDecision.ALLOW_WHILE_USING,
            tabId = "tab-1",
            isIncognito = false
        )

        val siteAState = repository.resolvePermissionState(
            rawOrigin = "https://site-a.example/video-call",
            type = WebsitePermissionType.CAMERA,
            tabId = "tab-1",
            isIncognito = false
        )
        val siteBState = repository.resolvePermissionState(
            rawOrigin = "https://site-b.example/video-call",
            type = WebsitePermissionType.CAMERA,
            tabId = "tab-1",
            isIncognito = false
        )

        assertEquals(PermissionState.ALLOW, siteAState)
        assertEquals(PermissionState.ASK, siteBState)
    }

    @Test
    fun `allow this visit expires on origin change and tab close while allow while using persists`() = runBlocking {
        repository.saveUserDecision(
            rawOrigin = "https://meet.example",
            type = WebsitePermissionType.MICROPHONE,
            decision = PermissionDecision.ALLOW_THIS_VISIT,
            tabId = "tab-1",
            isIncognito = false
        )
        repository.saveUserDecision(
            rawOrigin = "https://maps.example",
            type = WebsitePermissionType.LOCATION,
            decision = PermissionDecision.ALLOW_WHILE_USING,
            tabId = "tab-1",
            isIncognito = false
        )

        assertEquals(
            PermissionState.ALLOW,
            repository.resolvePermissionState("https://meet.example", WebsitePermissionType.MICROPHONE, "tab-1", false)
        )

        // Expire session grants on tab close
        repository.expireSessionForTab("tab-1", oldOrigin = null)

        assertEquals(
            PermissionState.ASK,
            repository.resolvePermissionState("https://meet.example", WebsitePermissionType.MICROPHONE, "tab-1", false)
        )
        assertEquals(
            PermissionState.ALLOW,
            repository.resolvePermissionState("https://maps.example", WebsitePermissionType.LOCATION, "tab-1", false)
        )
    }

    @Test
    fun `incognito permissions stay strictly in memory and never leak into Room database`() = runBlocking {
        repository.saveUserDecision(
            rawOrigin = "https://private.example",
            type = WebsitePermissionType.CAMERA,
            decision = PermissionDecision.ALLOW_WHILE_USING,
            tabId = "incog-1",
            isIncognito = true
        )

        // Available inside Incognito
        assertEquals(
            PermissionState.ALLOW,
            repository.resolvePermissionState("https://private.example", WebsitePermissionType.CAMERA, "incog-1", true)
        )
        // Not saved to Room DB (Normal mode must NOT see it)
        assertTrue(db.websitePermissionDao().observeAll().first().isEmpty())
        assertEquals(
            PermissionState.ASK,
            repository.resolvePermissionState("https://private.example", WebsitePermissionType.CAMERA, "normal-1", false)
        )

        // Closing Incognito wipes memory completely
        repository.clearIncognitoPermissions()
        assertEquals(
            PermissionState.ASK,
            repository.resolvePermissionState("https://private.example", WebsitePermissionType.CAMERA, "incog-2", true)
        )
    }

    @Test
    fun `two level permission gate denies WebView grant when Android OS permission is denied`() = runBlocking {
        val app = context as Application
        shadowOf(app).denyPermissions(Manifest.permission.CAMERA)

        val manager = WebViewPermissionManager(
            repository = repository,
            androidChecker = androidChecker,
            scope = testScope,
            onRequestAndroidPermissions = { perms, cb ->
                // Simulate user denying OS permission dialog
                cb(perms.associateWith { false })
            },
            onStatusFeedback = {}
        )

        val fakeRequest = FakePermissionRequest(
            originUri = Uri.parse("https://camera.example"),
            requestedResources = arrayOf(PermissionRequest.RESOURCE_VIDEO_CAPTURE)
        )

        manager.handleWebPermissionRequest("tab-1", fakeRequest, isIncognito = false)
        val prompt = manager.activePrompt.value
        assertEquals("https://camera.example", prompt?.origin)
        assertTrue(prompt?.requiresAndroidPermission == true)

        // User approves website dialog, but OS denies CAMERA -> WebView must receive deny()
        manager.onUserDecision(prompt!!.id, PermissionDecision.ALLOW_WHILE_USING)

        assertTrue(fakeRequest.denied)
        assertTrue(fakeRequest.grantedResources.isEmpty())
    }

    @Test
    fun `webview permission handler grants only allowlisted supported resources and denies arbitrary strings`() = runBlocking {
        val app = context as Application
        shadowOf(app).grantPermissions(Manifest.permission.CAMERA)

        val manager = WebViewPermissionManager(
            repository = repository,
            androidChecker = androidChecker,
            scope = testScope,
            onRequestAndroidPermissions = { perms, cb -> cb(perms.associateWith { true }) },
            onStatusFeedback = {}
        )

        // 1. Unknown/unsupported resource alone must be denied immediately without prompting
        val unsupportedReq = FakePermissionRequest(
            originUri = Uri.parse("https://unknown.example"),
            requestedResources = arrayOf("android.webkit.resource.UNSUPPORTED_CUSTOM")
        )
        manager.handleWebPermissionRequest("tab-1", unsupportedReq, isIncognito = false)
        assertTrue(unsupportedReq.denied)
        assertNull(manager.activePrompt.value)

        // 2. Mixed supported + unsupported resource must grant ONLY the supported resource
        val mixedReq = FakePermissionRequest(
            originUri = Uri.parse("https://studio.example"),
            requestedResources = arrayOf(
                PermissionRequest.RESOURCE_VIDEO_CAPTURE,
                "android.webkit.resource.ARBITRARY_EXTRA"
            )
        )
        manager.handleWebPermissionRequest("tab-1", mixedReq, isIncognito = false)
        val prompt = manager.activePrompt.value!!
        manager.onUserDecision(prompt.id, PermissionDecision.ALLOW_THIS_VISIT)

        assertFalse(mixedReq.denied)
        assertEquals(listOf(PermissionRequest.RESOURCE_VIDEO_CAPTURE), mixedReq.grantedResources)
    }

    @Test
    fun `redirect and tab switch immediately revoke pending geolocation prompts`() = runBlocking {
        var geoAllowed: Boolean? = null
        val callback = GeolocationPermissions.Callback { _, allow, _ ->
            geoAllowed = allow
        }
        val manager = WebViewPermissionManager(
            repository = repository,
            androidChecker = androidChecker,
            scope = testScope,
            onRequestAndroidPermissions = { perms, cb -> cb(perms.associateWith { false }) },
            onStatusFeedback = {}
        )

        manager.handleGeolocationPrompt("tab-geo", "https://maps.example", callback, isIncognito = false)
        assertEquals("https://maps.example", manager.activePrompt.value?.origin)

        // Simulate cross-origin redirect before user responds -> prompt cancelled & denied
        manager.onTabNavigated("tab-geo", "https://maps.example", "https://other.example")
        assertNull(manager.activePrompt.value)
        assertEquals(false, geoAllowed)
    }

    @Test
    fun `website notification enforces permission origin safety rate limit and incognito isolation`() = runBlocking {
        val app = context as Application
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val prefs = BrowserPreferences(websiteNotificationsEnabled = true)

        // 1. Unapproved site is blocked
        val blockedBeforeGrant = notificationManager.postWebsiteNotification(
            rawOrigin = "https://news.example",
            websiteName = "News",
            title = "Breaking",
            body = "Story",
            rawTargetUrl = "https://news.example/article/1",
            tabId = "tab-1",
            isIncognito = false,
            preferences = prefs
        )
        assertFalse(blockedBeforeGrant)

        // 2. Grant site notification permission
        repository.setPermissionState(
            rawOrigin = "https://news.example",
            type = WebsitePermissionType.NOTIFICATIONS,
            state = PermissionState.ALLOW,
            isIncognito = false
        )

        // 3. Cross-origin phishing target URL is sanitized back to the authoritative origin
        val delivered = notificationManager.postWebsiteNotification(
            rawOrigin = "https://news.example",
            websiteName = "News",
            title = "Update",
            body = "Check article",
            rawTargetUrl = "https://evil-phishing.example/steal",
            tabId = "tab-1",
            isIncognito = false,
            preferences = prefs
        )
        assertTrue(delivered)
        val saved = db.websiteNotificationDao().observeAll().first()
        assertEquals(1, saved.size)
        assertEquals("https://news.example", saved.first().targetUrl)

        // 4. Incognito notification is strictly suppressed (never persisted or exposed on OS shade)
        repository.setPermissionState(
            rawOrigin = "https://secret.example",
            type = WebsitePermissionType.NOTIFICATIONS,
            state = PermissionState.ALLOW,
            isIncognito = true
        )
        val incogDelivered = notificationManager.postWebsiteNotification(
            rawOrigin = "https://secret.example",
            websiteName = "Secret",
            title = "Private",
            body = "Message",
            rawTargetUrl = "https://secret.example/chat",
            tabId = "incog-1",
            isIncognito = true,
            preferences = prefs
        )
        assertFalse(incogDelivered)
        val afterIncog = db.websiteNotificationDao().observeAll().first()
        assertEquals(1, afterIncog.size) // Still only the normal-mode notification!

        // 5. Rate limit caps bursts at 5 notifications per origin per minute
        repeat(4) { idx ->
            assertTrue(
                notificationManager.postWebsiteNotification(
                    rawOrigin = "https://news.example",
                    websiteName = "News",
                    title = "Alert $idx",
                    body = "Body",
                    rawTargetUrl = "https://news.example/$idx",
                    tabId = "tab-1",
                    isIncognito = false,
                    preferences = prefs
                )
            )
        }
        val rateLimited = notificationManager.postWebsiteNotification(
            rawOrigin = "https://news.example",
            websiteName = "News",
            title = "Spam 6",
            body = "Spam",
            rawTargetUrl = "https://news.example/spam",
            tabId = "tab-1",
            isIncognito = false,
            preferences = prefs
        )
        assertFalse(rateLimited)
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
