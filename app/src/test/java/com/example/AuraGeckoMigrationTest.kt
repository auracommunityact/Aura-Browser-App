package com.example

import com.example.browser.AuraGeckoSessionFactory
import com.example.browser.GeckoRuntimeProvider
import com.example.settings.BrowserPreferences
import com.example.settings.ThemeMode
import com.example.tabs.GeckoChoiceOption
import com.example.tabs.PendingGeckoPrompt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AuraGeckoMigrationTest {

    @Test
    fun `GeckoRuntimeProvider maps cookie preferences accurately`() {
        assertEquals(
            ContentBlocking.CookieBehavior.ACCEPT_ALL,
            GeckoRuntimeProvider.resolveCookieBehavior(
                BrowserPreferences(acceptCookies = true, blockThirdPartyCookies = false)
            )
        )
        assertEquals(
            ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS,
            GeckoRuntimeProvider.resolveCookieBehavior(
                BrowserPreferences(acceptCookies = true, blockThirdPartyCookies = true)
            )
        )
        assertEquals(
            ContentBlocking.CookieBehavior.ACCEPT_NONE,
            GeckoRuntimeProvider.resolveCookieBehavior(
                BrowserPreferences(acceptCookies = false, blockThirdPartyCookies = false)
            )
        )
    }

    @Test
    fun `GeckoRuntimeProvider maps theme mode to Gecko color scheme`() {
        assertEquals(
            GeckoRuntimeSettings.COLOR_SCHEME_DARK,
            GeckoRuntimeProvider.resolveColorScheme(ThemeMode.DARK)
        )
        assertEquals(
            GeckoRuntimeSettings.COLOR_SCHEME_LIGHT,
            GeckoRuntimeProvider.resolveColorScheme(ThemeMode.LIGHT)
        )
        assertEquals(
            GeckoRuntimeSettings.COLOR_SCHEME_SYSTEM,
            GeckoRuntimeProvider.resolveColorScheme(ThemeMode.SYSTEM)
        )
    }

    @Test
    fun `AuraGeckoSessionFactory normalizes file upload accept MIME types and extensions`() {
        val normalized = AuraGeckoSessionFactory.normalizeAcceptMimeTypes(
            arrayOf(" image/png ", "application/pdf", ".jpg", "", "invalid")
        )
        assertTrue(normalized.contains("image/png"))
        assertTrue(normalized.contains("application/pdf"))
    }

    @Test
    fun `PendingGeckoPrompt dismiss delegates cleanly for all prompt types`() {
        var alertDismissed = false
        val alert = PendingGeckoPrompt.Alert(
            originHost = "example.com",
            title = "Alert",
            message = "Hello",
            onDismissCallback = { alertDismissed = true }
        )
        alert.dismiss()
        assertTrue(alertDismissed)

        var confirmResult: Boolean? = null
        val confirm = PendingGeckoPrompt.Confirm(
            originHost = "example.com",
            title = "Confirm",
            message = "Continue?",
            onResult = { confirmResult = it }
        )
        confirm.dismiss()
        assertEquals(false, confirmResult)

        var choiceDismissed = false
        val choice = PendingGeckoPrompt.Choice(
            originHost = "example.com",
            title = "Country",
            message = "",
            options = listOf(GeckoChoiceOption("in", "India", selected = true, disabled = false)),
            isMultiple = false,
            onConfirmIds = {},
            onDismissCallback = { choiceDismissed = true }
        )
        choice.dismiss()
        assertTrue(choiceDismissed)
    }

    @Test
    fun `GeckoRuntimeProvider maps tracking protection and engine info accurately`() {
        assertEquals(
            ContentBlocking.AntiTracking.DEFAULT,
            GeckoRuntimeProvider.resolveAntiTracking(BrowserPreferences(trackingProtectionEnabled = true))
        )
        assertEquals(
            ContentBlocking.AntiTracking.NONE,
            GeckoRuntimeProvider.resolveAntiTracking(BrowserPreferences(trackingProtectionEnabled = false))
        )
        val info = GeckoRuntimeProvider.getEngineInfo(
            BrowserPreferences(httpsOnly = true, pageZoomPercent = 120)
        )
        assertEquals("Mozilla GeckoView", info.engineName)
        assertEquals(120, info.pageZoomPercent)
        assertTrue(info.httpsOnlyActive)
    }

    @Test
    fun `BrowserPreferencesRepository parses custom home shortcuts safely`() {
        val parsed = com.example.settings.BrowserPreferencesRepository.parseShortcuts(
            "Mozilla|https://www.mozilla.org\nVEYRA|https://example.com\ninvalid_line"
        )
        assertEquals(2, parsed.size)
        assertEquals("Mozilla", parsed[0].title)
        assertEquals("https://www.mozilla.org", parsed[0].url)
    }
}
