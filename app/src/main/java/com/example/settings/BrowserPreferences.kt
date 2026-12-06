package com.example.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.search.SearchEngineType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.auraDataStore: DataStore<Preferences> by preferencesDataStore(name = "aura_browser_prefs")

enum class ThemeMode(val displayName: String) {
    DARK("Dark"),
    LIGHT("Light"),
    SYSTEM("System");

    companion object {
        fun fromRaw(raw: String?): ThemeMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: DARK
    }
}

enum class HomeBackground(val displayName: String) {
    AURORA_MESH("Aurora Mesh"),
    ORBITAL_HORIZON("Orbital Horizon"),
    MIDNIGHT("Deep Midnight"),
    OBSIDIAN_GRADIENT("Aura Gradient");

    companion object {
        fun fromRaw(raw: String?): HomeBackground =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: AURORA_MESH
    }
}

enum class NotificationLockScreenVisibility(val displayName: String) {
    PUBLIC("Show full notification"),
    PRIVATE("Hide sensitive content"),
    SECRET("Don't show on lock screen");

    companion object {
        fun fromRaw(raw: String?): NotificationLockScreenVisibility =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: PRIVATE
    }
}

data class BrowserPreferences(
    val searchEngine: SearchEngineType = SearchEngineType.GOOGLE,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val homeBackground: HomeBackground = HomeBackground.AURORA_MESH,
    val httpsOnly: Boolean = true,
    val blockThirdPartyCookies: Boolean = false,
    val acceptCookies: Boolean = true,
    val desktopModeDefault: Boolean = false,
    val restoreSessionOnStart: Boolean = true,
    val showShortcutsOnHome: Boolean = true,
    val showBookmarksOnHome: Boolean = true,
    val downloadSubfolder: String = "Downloads/AuraBrowser",
    val savedSessionUrls: List<String> = emptyList(),
    val websiteNotificationsEnabled: Boolean = true,
    val notificationSoundEnabled: Boolean = true,
    val notificationVibrationEnabled: Boolean = true,
    val notificationLockScreenVisibility: NotificationLockScreenVisibility = NotificationLockScreenVisibility.PRIVATE
)

class SettingsRepository(private val context: Context) {
    private object Keys {
        val SEARCH_ENGINE = stringPreferencesKey("search_engine")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val HOME_BACKGROUND = stringPreferencesKey("home_background")
        val HTTPS_ONLY = booleanPreferencesKey("https_only")
        val BLOCK_THIRD_PARTY_COOKIES = booleanPreferencesKey("block_third_party_cookies")
        val ACCEPT_COOKIES = booleanPreferencesKey("accept_cookies")
        val DESKTOP_MODE_DEFAULT = booleanPreferencesKey("desktop_mode_default")
        val RESTORE_SESSION = booleanPreferencesKey("restore_session")
        val SHOW_SHORTCUTS = booleanPreferencesKey("show_shortcuts")
        val SHOW_BOOKMARKS = booleanPreferencesKey("show_bookmarks")
        val DOWNLOAD_SUBFOLDER = stringPreferencesKey("download_subfolder")
        val SAVED_SESSION_URLS = stringPreferencesKey("saved_session_urls")
        val WEBSITE_NOTIFICATIONS_ENABLED = booleanPreferencesKey("website_notifications_enabled")
        val NOTIFICATION_SOUND_ENABLED = booleanPreferencesKey("notification_sound_enabled")
        val NOTIFICATION_VIBRATION_ENABLED = booleanPreferencesKey("notification_vibration_enabled")
        val NOTIFICATION_LOCK_SCREEN = stringPreferencesKey("notification_lock_screen")
    }

    val preferencesFlow: Flow<BrowserPreferences> = context.auraDataStore.data.map { prefs ->
        val rawUrls = prefs[Keys.SAVED_SESSION_URLS].orEmpty()
        val sessionUrls = if (rawUrls.isBlank()) emptyList() else rawUrls.split("\n").filter { it.isNotBlank() }
        BrowserPreferences(
            searchEngine = SearchEngineType.fromRaw(prefs[Keys.SEARCH_ENGINE]),
            themeMode = ThemeMode.fromRaw(prefs[Keys.THEME_MODE]),
            homeBackground = HomeBackground.fromRaw(prefs[Keys.HOME_BACKGROUND]),
            httpsOnly = prefs[Keys.HTTPS_ONLY] ?: true,
            blockThirdPartyCookies = prefs[Keys.BLOCK_THIRD_PARTY_COOKIES] ?: false,
            acceptCookies = prefs[Keys.ACCEPT_COOKIES] ?: true,
            desktopModeDefault = prefs[Keys.DESKTOP_MODE_DEFAULT] ?: false,
            restoreSessionOnStart = prefs[Keys.RESTORE_SESSION] ?: true,
            showShortcutsOnHome = prefs[Keys.SHOW_SHORTCUTS] ?: true,
            showBookmarksOnHome = prefs[Keys.SHOW_BOOKMARKS] ?: true,
            downloadSubfolder = prefs[Keys.DOWNLOAD_SUBFOLDER] ?: "Downloads/AuraBrowser",
            savedSessionUrls = sessionUrls,
            websiteNotificationsEnabled = prefs[Keys.WEBSITE_NOTIFICATIONS_ENABLED] ?: true,
            notificationSoundEnabled = prefs[Keys.NOTIFICATION_SOUND_ENABLED] ?: true,
            notificationVibrationEnabled = prefs[Keys.NOTIFICATION_VIBRATION_ENABLED] ?: true,
            notificationLockScreenVisibility = NotificationLockScreenVisibility.fromRaw(prefs[Keys.NOTIFICATION_LOCK_SCREEN])
        )
    }

    suspend fun setSearchEngine(engine: SearchEngineType) {
        context.auraDataStore.edit { it[Keys.SEARCH_ENGINE] = engine.name }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.auraDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setHomeBackground(bg: HomeBackground) {
        context.auraDataStore.edit { it[Keys.HOME_BACKGROUND] = bg.name }
    }

    suspend fun setHttpsOnly(enabled: Boolean) {
        context.auraDataStore.edit { it[Keys.HTTPS_ONLY] = enabled }
    }

    suspend fun setBlockThirdPartyCookies(enabled: Boolean) {
        context.auraDataStore.edit { it[Keys.BLOCK_THIRD_PARTY_COOKIES] = enabled }
    }

    suspend fun setAcceptCookies(enabled: Boolean) {
        context.auraDataStore.edit { it[Keys.ACCEPT_COOKIES] = enabled }
    }

    suspend fun setDesktopModeDefault(enabled: Boolean) {
        context.auraDataStore.edit { it[Keys.DESKTOP_MODE_DEFAULT] = enabled }
    }

    suspend fun setRestoreSessionOnStart(enabled: Boolean) {
        context.auraDataStore.edit { it[Keys.RESTORE_SESSION] = enabled }
    }

    suspend fun setShowShortcutsOnHome(enabled: Boolean) {
        context.auraDataStore.edit { it[Keys.SHOW_SHORTCUTS] = enabled }
    }

    suspend fun setShowBookmarksOnHome(enabled: Boolean) {
        context.auraDataStore.edit { it[Keys.SHOW_BOOKMARKS] = enabled }
    }

    suspend fun setDownloadSubfolder(subfolder: String) {
        context.auraDataStore.edit { it[Keys.DOWNLOAD_SUBFOLDER] = subfolder }
    }

    suspend fun setWebsiteNotificationsEnabled(enabled: Boolean) {
        context.auraDataStore.edit { it[Keys.WEBSITE_NOTIFICATIONS_ENABLED] = enabled }
    }

    suspend fun setNotificationSoundEnabled(enabled: Boolean) {
        context.auraDataStore.edit { it[Keys.NOTIFICATION_SOUND_ENABLED] = enabled }
    }

    suspend fun setNotificationVibrationEnabled(enabled: Boolean) {
        context.auraDataStore.edit { it[Keys.NOTIFICATION_VIBRATION_ENABLED] = enabled }
    }

    suspend fun setNotificationLockScreenVisibility(visibility: NotificationLockScreenVisibility) {
        context.auraDataStore.edit { it[Keys.NOTIFICATION_LOCK_SCREEN] = visibility.name }
    }

    suspend fun saveNormalSessionUrls(urls: List<String>) {
        context.auraDataStore.edit {
            it[Keys.SAVED_SESSION_URLS] = urls.take(15).joinToString("\n")
        }
    }

    suspend fun applyCloudPreferences(
        searchEngine: SearchEngineType,
        themeMode: ThemeMode,
        homeBackground: HomeBackground,
        httpsOnly: Boolean,
        blockThirdPartyCookies: Boolean,
        desktopModeDefault: Boolean
    ) {
        context.auraDataStore.edit {
            it[Keys.SEARCH_ENGINE] = searchEngine.name
            it[Keys.THEME_MODE] = themeMode.name
            it[Keys.HOME_BACKGROUND] = homeBackground.name
            it[Keys.HTTPS_ONLY] = httpsOnly
            it[Keys.BLOCK_THIRD_PARTY_COOKIES] = blockThirdPartyCookies
            it[Keys.DESKTOP_MODE_DEFAULT] = desktopModeDefault
        }
    }
}
