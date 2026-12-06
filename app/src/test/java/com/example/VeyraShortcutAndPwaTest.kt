package com.example

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import com.example.favicons.FaviconHttpFetcher
import com.example.favicons.FaviconHttpResponse
import com.example.shortcuts.PwaInstallEligibility
import com.example.shortcuts.ShortcutIconRenderer
import com.example.shortcuts.ShortcutKind
import com.example.shortcuts.ShortcutPinOutcome
import com.example.shortcuts.ShortcutPinResultReceiver
import com.example.shortcuts.ShortcutPinnedEvent
import com.example.shortcuts.VeyraShortcutManager
import com.example.shortcuts.WebAppManifestInspector
import com.example.webapp.WebAppActivity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VeyraShortcutAndPwaTest {

    private val appContext: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun manifestInspector_parsesEligibleStandalonePwaManifest() {
        val inspector = WebAppManifestInspector()
        val json = JSONObject(
            """
            {
              "name": "Starlight Notes",
              "short_name": "Starlight",
              "start_url": "/app?source=pwa",
              "scope": "/",
              "display": "standalone",
              "theme_color": "#00CFFF",
              "background_color": "#071522",
              "icons": [
                { "src": "/icons/icon-192.png", "sizes": "192x192", "type": "image/png" },
                { "src": "/icons/icon-512.png", "sizes": "512x512", "type": "image/png", "purpose": "maskable" }
              ]
            }
            """.trimIndent()
        )

        val parsed = inspector.parseManifestJson(json, pageUrl = "https://notes.example.com/home")
        assertNotNull(parsed)
        assertEquals("Starlight Notes", parsed!!.name)
        assertEquals("Starlight", parsed.displayLabel)
        assertEquals("https://notes.example.com/app?source=pwa", parsed.startUrl)
        assertEquals("https://notes.example.com/", parsed.scopeUrl)
        assertEquals("standalone", parsed.display)
        assertEquals("https://notes.example.com/icons/icon-512.png", parsed.iconUrl)

        val eligibility = inspector.evaluateEligibility("https://notes.example.com/home", parsed)
        assertTrue(eligibility is PwaInstallEligibility.Eligible)
    }

    @Test
    fun manifestInspector_rejectsCrossOriginStartUrlAndInsecureHttpSites() {
        val inspector = WebAppManifestInspector()
        val crossOriginJson = JSONObject(
            """
            {
              "name": "Spoofed App",
              "start_url": "https://evil.example.org/phish",
              "display": "standalone",
              "icons": [{ "src": "/icon.png", "sizes": "192x192" }]
            }
            """.trimIndent()
        )
        assertNull(inspector.parseManifestJson(crossOriginJson, pageUrl = "https://bank.example.com/"))

        val validManifest = inspector.parseManifestJson(
            JSONObject(
                """
                {
                  "name": "Local Site",
                  "start_url": "/",
                  "display": "standalone",
                  "icons": [{ "src": "/icon.png", "sizes": "192x192" }]
                }
                """.trimIndent()
            ),
            pageUrl = "http://insecure.example.com/"
        )
        val httpEligibility = inspector.evaluateEligibility("http://insecure.example.com/", validManifest)
        assertTrue(httpEligibility is PwaInstallEligibility.NotSupported)
        assertTrue((httpEligibility as PwaInstallEligibility.NotSupported).reason.contains("HTTPS"))
    }

    @Test
    fun manifestInspector_marksBrowserOnlyDisplayAsNotInstallable() {
        val inspector = WebAppManifestInspector()
        val browserOnly = inspector.parseManifestJson(
            JSONObject(
                """
                {
                  "name": "News Portal",
                  "start_url": "/",
                  "display": "browser",
                  "icons": [{ "src": "/icon.png", "sizes": "192x192" }]
                }
                """.trimIndent()
            ),
            pageUrl = "https://news.example.com/"
        )
        val eligibility = inspector.evaluateEligibility("https://news.example.com/", browserOnly)
        assertTrue(eligibility is PwaInstallEligibility.NotSupported)
    }

    @Test
    fun manifestInspector_discoversManifestFromHtmlLinkTagFallback() = runTest {
        val fakeFetcher = object : FaviconHttpFetcher {
            override suspend fun fetchBytes(url: String, maxBytes: Int): FaviconHttpResponse? {
                return when (url) {
                    "https://app.example.com/dashboard" -> FaviconHttpResponse(
                        statusCode = 200,
                        contentType = "text/html; charset=utf-8",
                        finalUrl = url,
                        body = """
                            <html><head>
                              <link rel="manifest" href="/manifest.webmanifest">
                            </head></html>
                        """.trimIndent().toByteArray()
                    )
                    "https://app.example.com/manifest.webmanifest" -> FaviconHttpResponse(
                        statusCode = 200,
                        contentType = "application/manifest+json",
                        finalUrl = url,
                        body = """
                            {
                              "name": "Dashboard Pro",
                              "short_name": "DashPro",
                              "start_url": "/dashboard",
                              "display": "minimal-ui",
                              "icons": [{ "src": "/icon-192.png", "sizes": "192x192", "type": "image/png" }]
                            }
                        """.trimIndent().toByteArray()
                    )
                    else -> null
                }
            }
        }

        val inspector = WebAppManifestInspector(fakeFetcher)
        val discovered = inspector.discoverManifestFromNetwork("https://app.example.com/dashboard")
        assertNotNull(discovered)
        assertEquals("DashPro", discovered!!.displayLabel)
        assertEquals("minimal-ui", discovered.display)
        assertTrue(WebAppManifestInspector.isUrlInScope("https://app.example.com/dashboard/settings", discovered.scopeUrl))
        assertFalse(WebAppManifestInspector.isUrlInScope("https://other.example.org/", discovered.scopeUrl))
    }

    @Test
    fun shortcutManager_buildsDeterministicIdsAndPreservesExactUrlInIntents() {
        val manager = VeyraShortcutManager(appContext)
        val exactUrl = "https://docs.example.com/guide/getting-started?tab=android#step-2"

        val id1 = VeyraShortcutManager.buildDeterministicShortcutId(exactUrl, ShortcutKind.HOME_SCREEN_SHORTCUT)
        val id2 = VeyraShortcutManager.buildDeterministicShortcutId(exactUrl, ShortcutKind.HOME_SCREEN_SHORTCUT)
        val pwaId = VeyraShortcutManager.buildDeterministicShortcutId(exactUrl, ShortcutKind.INSTALLED_WEB_APP)

        assertEquals(id1, id2)
        assertNotEquals(id1, pwaId)
        assertTrue(id1.startsWith("veyra_shortcut_"))
        assertTrue(pwaId.startsWith("veyra_pwa_"))

        val shortcutIntent = manager.buildBrowserShortcutLaunchIntent(exactUrl)
        assertEquals(VeyraShortcutManager.ACTION_OPEN_SHORTCUT, shortcutIntent.action)
        assertEquals(exactUrl, shortcutIntent.getStringExtra(VeyraShortcutManager.EXTRA_SHORTCUT_URL))
        assertEquals(exactUrl, shortcutIntent.dataString)
        assertEquals(MainActivity::class.java.name, shortcutIntent.component?.className)

        val manifest = WebAppManifestInspector().parseManifestJson(
            JSONObject(
                """
                {
                  "name": "Example PWA",
                  "short_name": "ExPWA",
                  "start_url": "/app",
                  "display": "standalone",
                  "icons": [{ "src": "/icon.png", "sizes": "192x192" }]
                }
                """.trimIndent()
            ),
            pageUrl = "https://docs.example.com/"
        )!!
        val webAppIntent = manager.buildWebAppLaunchIntent(manifest, "ExPWA")
        assertEquals(VeyraShortcutManager.ACTION_OPEN_WEB_APP, webAppIntent.action)
        assertEquals("https://docs.example.com/app", webAppIntent.getStringExtra(VeyraShortcutManager.EXTRA_SHORTCUT_URL))
        assertEquals(WebAppActivity::class.java.name, webAppIntent.component?.className)
    }

    @Test
    fun shortcutManager_rejectsNonHttpUrlsAndSanitizesLabels() {
        val manager = VeyraShortcutManager(appContext)
        val badOutcome = manager.createWebsiteShortcut("javascript:alert(1)", "Evil", null)
        assertTrue(badOutcome is ShortcutPinOutcome.Failed)

        assertEquals("VEYRA Docs", VeyraShortcutManager.sanitizeShortcutLabel("  VEYRA\nDocs\t ", "Fallback"))
        assertEquals("Fallback", VeyraShortcutManager.sanitizeShortcutLabel("   ", "Fallback"))
        val longLabel = VeyraShortcutManager.sanitizeShortcutLabel("A Very Long Website Title That Exceeds Launcher Limits", "Fallback", maxLen = 20)
        assertTrue(longLabel.length <= 20)
        assertTrue(longLabel.endsWith("…"))
    }

    @Test
    fun shortcutIconRenderer_rendersAdaptiveAndFallbackIconsCleanly() {
        val source = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        val adaptive = ShortcutIconRenderer.renderBitmapIntoAdaptiveCanvas(source)
        assertEquals(192, adaptive.width)
        assertEquals(192, adaptive.height)

        val fallback = ShortcutIconRenderer.renderFallbackMonogramBitmap("GitHub")
        assertEquals(192, fallback.width)
        assertEquals(192, fallback.height)

        val iconCompat = ShortcutIconRenderer.buildAdaptiveShortcutIcon(appContext, source, "GitHub")
        assertNotNull(iconCompat)
    }

    @Test
    fun shortcutPinResultReceiver_emitsPinnedConfirmationEvents() = runTest {
        val received = mutableListOf<ShortcutPinnedEvent>()
        val job = launch(UnconfinedTestDispatcher(testScheduler)) {
            ShortcutPinResultReceiver.events.collect { received.add(it) }
        }

        val receiver = ShortcutPinResultReceiver()
        val intent = Intent(ShortcutPinResultReceiver.ACTION_SHORTCUT_PINNED).apply {
            putExtra(ShortcutPinResultReceiver.EXTRA_PINNED_LABEL, "GitHub")
            putExtra(ShortcutPinResultReceiver.EXTRA_PINNED_KIND, ShortcutKind.INSTALLED_WEB_APP.name)
        }
        receiver.onReceive(appContext, intent)

        assertEquals(1, received.size)
        assertEquals("GitHub", received.first().label)
        assertEquals(ShortcutKind.INSTALLED_WEB_APP, received.first().kind)
        job.cancel()
    }
}
