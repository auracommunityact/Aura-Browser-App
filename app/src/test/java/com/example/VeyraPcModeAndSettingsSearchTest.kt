package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.settings.PcModeStore
import com.example.ui.settings.SettingsSearchEntry
import com.example.ui.settings.SettingsSearchMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VeyraPcModeAndSettingsSearchTest {

    private val sampleEntries = listOf(
        SettingsSearchEntry(
            id = "pc_mode",
            section = "PC MODE",
            title = "PC Mode (Ubuntu Desktop)",
            subtitle = "Ubuntu / Xfce landscape desktop UI, 1280px viewport & virtual mouse",
            keywords = "pc mode ubuntu desktop xfce linux computer virtual mouse cursor trackpad"
        ),
        SettingsSearchEntry(
            id = "private_dns_adblocker",
            section = "PRIVACY & SECURITY",
            title = "VEYRA Private DNS",
            subtitle = "Automatic • AdGuard DNS",
            keywords = "adblock adblocker ad blocker private dns doh adguard block ads trackers"
        ),
        SettingsSearchEntry(
            id = "theme_mode",
            section = "APPEARANCE",
            title = "Theme Mode",
            subtitle = "Dark-first Midnight Navy or Ice Light",
            keywords = "dark mode light mode theme appearance"
        ),
        SettingsSearchEntry(
            id = "wifi_only_downloads",
            section = "DOWNLOADS",
            title = "Wi-Fi Only Downloads",
            subtitle = "Pause downloads automatically when switched to cellular data",
            keywords = "wifi cellular data saver"
        ),
        SettingsSearchEntry(
            id = "passkeys_autofill",
            section = "PRIVACY & SECURITY",
            title = "Passkeys, WebAuthn & Autofill",
            subtitle = "WebAuthn/FIDO2 bridge, Credential Manager & password managers",
            keywords = "passkey webauthn fido2 credential manager autofill"
        )
    )

    @Test
    fun `pc mode store persists enabled flag and boot splash one-shot`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        PcModeStore.setPcModeEnabled(context, false)
        assertFalse(PcModeStore.isPcModeEnabled(context))
        assertFalse(PcModeStore.consumePendingBootSplash(context))

        PcModeStore.setPcModeEnabled(context, true)
        assertTrue(PcModeStore.isPcModeEnabled(context))
        assertTrue(PcModeStore.consumePendingBootSplash(context))
        assertFalse(PcModeStore.consumePendingBootSplash(context))

        PcModeStore.setPcModeEnabled(context, false)
        assertFalse(PcModeStore.isPcModeEnabled(context))
    }

    @Test
    fun `settings search matcher supports single and multi token queries across metadata`() {
        assertEquals(sampleEntries.size, SettingsSearchMatcher.filter(sampleEntries, "") { it }.size)
        assertEquals(sampleEntries.size, SettingsSearchMatcher.filter(sampleEntries, "   ") { it }.size)

        val pcByKeyword = SettingsSearchMatcher.filter(sampleEntries, "ubuntu mouse") { it }
        assertEquals(listOf("pc_mode"), pcByKeyword.map { it.id })

        val pcByShort = SettingsSearchMatcher.filter(sampleEntries, "PC") { it }
        assertEquals(listOf("pc_mode"), pcByShort.map { it.id })

        val dnsBySynonym = SettingsSearchMatcher.filter(sampleEntries, "adblocker") { it }
        assertEquals(listOf("private_dns_adblocker"), dnsBySynonym.map { it.id })

        val themeByQuery = SettingsSearchMatcher.filter(sampleEntries, "dark theme") { it }
        assertEquals(listOf("theme_mode"), themeByQuery.map { it.id })

        val wifiDownload = SettingsSearchMatcher.filter(sampleEntries, "downloads wifi") { it }
        assertEquals(listOf("wifi_only_downloads"), wifiDownload.map { it.id })

        val noMatch = SettingsSearchMatcher.filter(sampleEntries, "nonexistent_setting_xyz") { it }
        assertTrue(noMatch.isEmpty())
    }
}
