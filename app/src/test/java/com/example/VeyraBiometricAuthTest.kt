package com.example

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.fragment.app.FragmentActivity
import androidx.test.core.app.ApplicationProvider
import com.example.adblock.VeyraPrivateDnsController
import com.example.browser.GeckoEngineInfo
import com.example.ghost.AuthOutcome
import com.example.ghost.BiometricAuthenticator
import com.example.ghost.BiometricAvailability
import com.example.ghost.GhostDownloadVault
import com.example.ghost.GhostModeController
import com.example.ghost.GhostSecurityConfig
import com.example.ghost.InMemoryGhostKeyProvider
import com.example.ghost.VeyraSecurityAuthManager
import com.example.passwords.PasswordGenerator
import com.example.passwords.SavedPasswordEntry
import com.example.passwords.SavedPasswordsRepository
import com.example.privatestorage.PrivateStorageCryptoEngine
import com.example.privatestorage.PrivateStorageRepository
import com.example.privatestorage.TestPermanentKeyProvider
import com.example.settings.BrowserPreferences
import com.example.settings.BrowserPreferencesRepository
import com.example.ui.passwords.SavedPasswordsScreen
import com.example.ui.settings.SettingsScreen
import com.example.ui.theme.VeyraBrowserTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-port")
class VeyraBiometricAuthTest {

    @get:Rule
    val composeRule = createComposeRule()

    private class FakeBiometricAuthenticator(
        var availability: BiometricAvailability = BiometricAvailability.AVAILABLE,
        var deviceCredAvailable: Boolean = true,
        var nextOutcome: AuthOutcome? = AuthOutcome.Success
    ) : BiometricAuthenticator {
        var callCount: Int = 0
        var lastTitle: String = ""
        private var pendingCallback: ((AuthOutcome) -> Unit)? = null

        override fun getAvailability(context: Context): BiometricAvailability = availability
        override fun canUseDeviceCredential(context: Context): Boolean = deviceCredAvailable
        override fun authenticate(
            activity: FragmentActivity,
            title: String,
            subtitle: String,
            negativeButtonText: String,
            allowDeviceCredentialFallback: Boolean,
            onResult: (AuthOutcome) -> Unit
        ) {
            callCount++
            lastTitle = title
            val outcome = nextOutcome
            if (outcome != null) {
                onResult(outcome)
            } else {
                pendingCallback = onResult
            }
        }

        fun resolvePending(outcome: AuthOutcome) {
            pendingCallback?.invoke(outcome)
            pendingCallback = null
        }
    }

    private lateinit var context: Context
    private lateinit var testScope: CoroutineScope
    private lateinit var fakeBio: FakeBiometricAuthenticator
    private var fakeNowMs: Long = 1_000_000L
    private lateinit var authManager: VeyraSecurityAuthManager
    private lateinit var passwordsRepo: SavedPasswordsRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        testScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        fakeBio = FakeBiometricAuthenticator()
        fakeNowMs = 1_000_000L

        File(context.filesDir, SavedPasswordsRepository.VAULT_DIR_NAME).deleteRecursively()
        context.getSharedPreferences("veyra_ghost_security_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("veyra_passwords_meta", Context.MODE_PRIVATE).edit().clear().commit()

        authManager = VeyraSecurityAuthManager(
            context = context,
            clock = { fakeNowMs },
            biometricAuthenticator = fakeBio
        )
        passwordsRepo = SavedPasswordsRepository(
            context = context,
            crypto = PrivateStorageCryptoEngine(TestPermanentKeyProvider())
        )
    }

    @After
    fun tearDown() {
        testScope.cancel()
        File(context.filesDir, SavedPasswordsRepository.VAULT_DIR_NAME).deleteRecursively()
    }

    @Test
    fun savedPasswordsRepository_encryptsAtRestValidatesTamperAndClearsMemory() {
        val secretPassword = "SuperSecret#VaultPassword99!"
        val saved = passwordsRepo.addOrUpdate(
            SavedPasswordEntry(
                id = "entry-1",
                siteTitle = "Example Bank",
                siteUrl = "https://www.examplebank.com/login",
                username = "alex@example.com",
                password = secretPassword,
                notes = "2FA enabled"
            )
        ).getOrThrow()

        assertEquals("examplebank.com", saved.displayHost)
        assertEquals(1, passwordsRepo.entryCount.value)

        // Verify vault file on disk does NOT contain plaintext password or username
        val vaultFile = File(
            File(context.filesDir, SavedPasswordsRepository.VAULT_DIR_NAME),
            SavedPasswordsRepository.VAULT_FILE_NAME
        )
        assertTrue(vaultFile.exists())
        val rawDiskContent = String(vaultFile.readBytes(), Charsets.UTF_8)
        assertFalse(rawDiskContent.contains(secretPassword))
        assertFalse(rawDiskContent.contains("alex@example.com"))

        // Locking clears in-memory entries while keeping count badge available
        passwordsRepo.clearInMemoryCache()
        assertTrue(passwordsRepo.entries.value.isEmpty())
        assertEquals(1, passwordsRepo.entryCount.value)

        // Unlocking decrypts accurately
        val reloaded = passwordsRepo.loadUnlockedEntries().getOrThrow()
        assertEquals(1, reloaded.size)
        assertEquals(secretPassword, reloaded.first().password)

        // Validation rejects incomplete logins
        assertTrue(
            passwordsRepo.addOrUpdate(
                SavedPasswordEntry(siteTitle = "", siteUrl = "", username = "a@b.com", password = "pw")
            ).isFailure
        )
        assertTrue(
            passwordsRepo.addOrUpdate(
                SavedPasswordEntry(siteTitle = "Site", siteUrl = "https://s.com", username = "", password = "pw")
            ).isFailure
        )
        assertTrue(
            passwordsRepo.addOrUpdate(
                SavedPasswordEntry(siteTitle = "Site", siteUrl = "https://s.com", username = "u", password = "")
            ).isFailure
        )

        // Search filter matches domain/username
        assertEquals(1, passwordsRepo.filter("examplebank").size)
        assertEquals(1, passwordsRepo.filter("alex@").size)
        assertEquals(0, passwordsRepo.filter("unrelated").size)

        // Delete removes entry
        assertTrue(passwordsRepo.delete("entry-1").isSuccess)
        assertEquals(0, passwordsRepo.entryCount.value)
        assertTrue(passwordsRepo.entries.value.isEmpty())
    }

    @Test
    fun passwordGenerator_createsStrongMixedCharacterPasswords() {
        val p1 = PasswordGenerator.generate(20)
        val p2 = PasswordGenerator.generate(20)
        assertEquals(20, p1.length)
        assertEquals(20, p2.length)
        assertTrue(p1 != p2)
        assertTrue(p1.any { it.isUpperCase() })
        assertTrue(p1.any { it.isLowerCase() })
        assertTrue(p1.any { it.isDigit() })
        assertTrue(p1.any { !it.isLetterOrDigit() })
    }

    @Test
    fun authManager_savedPasswordsUnlockWindowAndBiometricPromptInFlight() {
        assertTrue(authManager.isSavedPasswordsLockRequired())
        assertFalse(authManager.checkSavedPasswordsUnlocked())

        authManager.markSavedPasswordsUnlocked(windowMs = 60_000L)
        assertTrue(authManager.checkSavedPasswordsUnlocked())

        // Still unlocked before expiry
        fakeNowMs += 30_000L
        assertTrue(authManager.checkSavedPasswordsUnlocked())

        // Automatically locked once window expires
        fakeNowMs += 35_000L
        assertFalse(authManager.checkSavedPasswordsUnlocked())

        // Disabling savedPasswordsLockEnabled bypasses lock gate
        authManager.updateConfig { it.copy(savedPasswordsLockEnabled = false) }
        assertFalse(authManager.isSavedPasswordsLockRequired())
        assertTrue(authManager.checkSavedPasswordsUnlocked())

        // Re-enabling restores lock gate
        authManager.updateConfig { it.copy(savedPasswordsLockEnabled = true) }
        assertTrue(authManager.isSavedPasswordsLockRequired())
        assertFalse(authManager.checkSavedPasswordsUnlocked())
    }

    @Test
    fun ghostModeController_backgroundAutoLocksSavedPasswordsAndPrivateTabsAndRespectsInFlightPrompt() {
        val settingsRepo = BrowserPreferencesRepository(context)
        val dnsController = VeyraPrivateDnsController(
            appContext = context,
            settingsRepo = settingsRepo,
            scope = testScope,
            onStatusFeedback = {}
        )
        val privateStorageRepo = PrivateStorageRepository(
            context = context,
            crypto = PrivateStorageCryptoEngine(TestPermanentKeyProvider())
        )
        val ghostVault = GhostDownloadVault(
            context = context,
            keyProvider = InMemoryGhostKeyProvider()
        )
        val controller = GhostModeController(
            context = context,
            scope = testScope,
            authManager = authManager,
            downloadVault = ghostVault,
            privateStorageRepo = privateStorageRepo,
            privateDnsController = dnsController,
            onCloseAllGhostTabs = {},
            onClearIncognitoPermissions = {},
            onNavigateToNormalHome = {},
            onStatusFeedback = {}
        )

        controller.ensureGhostSessionStarted()
        authManager.markPrivateStorageUnlocked()
        authManager.markSavedPasswordsUnlocked()

        // While a BiometricPrompt is actively showing, onAppEnteredBackground must NOT lock mid-flight
        fakeBio.nextOutcome = null
        val dummyActivity = org.robolectric.Robolectric.buildActivity(FragmentActivity::class.java).create().get()
        authManager.authenticateWithBiometric(dummyActivity, "Unlock", "Test") {}
        assertTrue(authManager.isBiometricPromptActive())

        controller.onAppEnteredBackground(hasOpenGhostTabs = true)
        assertFalse(controller.session.value.isLocked)
        assertTrue(authManager.isSavedPasswordsUnlocked.value)

        // Complete prompt; now backgrounding locks Ghost tabs, Private Storage, and Saved Passwords
        fakeBio.resolvePending(AuthOutcome.Success)
        assertFalse(authManager.isBiometricPromptActive())

        controller.onAppEnteredBackground(hasOpenGhostTabs = true)
        assertTrue(controller.session.value.isLocked)
        assertFalse(authManager.isPrivateStorageUnlocked.value)
        assertFalse(authManager.isSavedPasswordsUnlocked.value)
    }

    @Test
    fun savedPasswordsScreen_locksContentWhenLockedAndUnlocksViaBiometricPrompt() {
        var unlockedCalled = false
        val secretEntry = SavedPasswordEntry(
            id = "e-1",
            siteTitle = "Private Mail",
            siteUrl = "https://mail.example.org",
            username = "secret@example.org",
            password = "TopSecretPassword123!"
        )

        val hostActivity = org.robolectric.Robolectric.buildActivity(FragmentActivity::class.java).create().get()
        composeRule.setContent {
            CompositionLocalProvider(LocalContext provides hostActivity) {
                VeyraBrowserTheme {
                    SavedPasswordsScreen(
                        authManager = authManager,
                        securityConfig = GhostSecurityConfig(
                            biometricLockEnabled = true,
                            savedPasswordsLockEnabled = true,
                            pinConfigured = false
                        ),
                        isUnlocked = false,
                        entries = listOf(secretEntry),
                        onUnlocked = { unlockedCalled = true },
                        onLockNow = {},
                        onToggleBiometricLock = {},
                        onSaveEntry = { Result.success(it) },
                        onDeleteEntry = { Result.success(Unit) },
                        onSavePin = { Result.success(Unit) },
                        onClearPin = {},
                        onShowMessage = {},
                        onBack = {}
                    )
                }
            }
        }

        composeRule.waitForIdle()
        // Lock overlay is displayed and biometric prompt launched cleanly
        composeRule.onNodeWithTag("ghost_security_lock_overlay").assertIsDisplayed()
        assertTrue(fakeBio.callCount >= 1)
        assertTrue(unlockedCalled)
    }

    @Test
    fun savedPasswordsScreen_masksPasswordRevealsAndRequiresReauthToDisableLock() {
        authManager.setPin("4321")
        var lockNowCalled = false
        var lockToggledValue: Boolean? = null
        val entry = SavedPasswordEntry(
            id = "e-2",
            siteTitle = "Git Repo",
            siteUrl = "https://git.example.org",
            username = "dev@example.org",
            password = "MyRealPassword!42"
        )

        composeRule.setContent {
            VeyraBrowserTheme {
                SavedPasswordsScreen(
                    authManager = authManager,
                    securityConfig = GhostSecurityConfig(
                        biometricLockEnabled = true,
                        savedPasswordsLockEnabled = true,
                        pinConfigured = true
                    ),
                    isUnlocked = true,
                    entries = listOf(entry),
                    onUnlocked = {},
                    onLockNow = { lockNowCalled = true },
                    onToggleBiometricLock = { lockToggledValue = it },
                    onSaveEntry = { Result.success(it) },
                    onDeleteEntry = { Result.success(Unit) },
                    onSavePin = { Result.success(Unit) },
                    onClearPin = {},
                    onShowMessage = {},
                    onBack = {}
                )
            }
        }

        composeRule.waitForIdle()
        // Masked by default
        composeRule.onNodeWithTag("saved_password_value_e-2", useUnmergedTree = true)
            .assertTextEquals("••••••••••••")

        // Reveal shows plaintext
        composeRule.onNodeWithTag("saved_password_reveal_e-2").performClick()
        composeRule.onNodeWithTag("saved_password_value_e-2", useUnmergedTree = true)
            .assertTextEquals("MyRealPassword!42")

        // Clicking biometric lock toggle does NOT immediately disable lock (requires re-auth dialog)
        composeRule.onNodeWithTag("saved_passwords_bio_lock_toggle").performClick()
        assertEquals(null, lockToggledValue)

        // Lock button triggers immediate lock
        composeRule.onNodeWithTag("saved_passwords_lock_now_button").performClick()
        assertTrue(lockNowCalled)
    }

    @Test
    fun securityReauthConfirmDialog_verifiesPinAndBiometricsBeforeConfirming() {
        authManager.setPin("4321")
        var confirmedCount = 0
        val hostActivity = org.robolectric.Robolectric.buildActivity(FragmentActivity::class.java).create().get()
        fakeBio.nextOutcome = AuthOutcome.Success

        composeRule.setContent {
            CompositionLocalProvider(LocalContext provides hostActivity) {
                VeyraBrowserTheme {
                    com.example.ui.ghost.SecurityReauthConfirmDialog(
                        title = "Confirm Identity",
                        subtitle = "Authenticate to disable biometric lock for saved passwords.",
                        authManager = authManager,
                        biometricEnabled = true,
                        pinConfigured = true,
                        onConfirmed = { confirmedCount++ },
                        onDismiss = {}
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("reauth_confirm_pin_input").performTextInput("4321")
        composeRule.onNodeWithTag("reauth_confirm_pin_button").performClick()
        composeRule.waitForIdle()
        assertEquals(1, confirmedCount)

        composeRule.onNodeWithTag("reauth_confirm_biometric_button").performClick()
        composeRule.waitForIdle()
        assertEquals(2, confirmedCount)
        assertTrue(fakeBio.callCount >= 1)
    }

    @Test
    fun settingsScreen_showsSavedPasswordsVaultAndBiometricLockToggles() {
        var vaultOpened = false
        val engineInfo = GeckoEngineInfo(
            engineName = "Mozilla GeckoView",
            version = "Test",
            runtimeInitialized = false,
            trackingProtectionActive = true,
            httpsOnlyActive = false,
            cookiePolicyLabel = "Standard",
            pageZoomPercent = 100
        )

        composeRule.setContent {
            VeyraBrowserTheme {
                SettingsScreen(
                    preferences = BrowserPreferences(),
                    engineInfo = engineInfo,
                    unreadNotificationCount = 0,
                    onSearchEngineSelected = {},
                    onStartupBehaviorSelected = {},
                    onDefaultHomepageSaved = {},
                    onOpenLinksInNewTabChanged = {},
                    onThemeModeSelected = {},
                    onAccentPresetSelected = {},
                    onHomeWallpaperSelected = {},
                    onShowShortcutsChanged = {},
                    onShowBookmarksOnHomeChanged = {},
                    onTrackingProtectionChanged = {},
                    onHttpsOnlyChanged = {},
                    onAcceptCookiesChanged = {},
                    onBlockThirdPartyCookiesChanged = {},
                    onDesktopModeDefaultChanged = {},
                    onPageZoomChanged = {},
                    onAskBeforeDownloadChanged = {},
                    onAutoplayAllowedChanged = {},
                    onClearBrowsingData = {},
                    onClearCacheOnly = {},
                    onOpenNewPrivateTab = {},
                    onOpenSystemDownloads = {},
                    onOpenWebsitePermissions = {},
                    onOpenNotificationSettings = {},
                    onOpenNotificationCenter = {},
                    savedPasswordsSummary = "2 saved logins • Biometric lock on",
                    savedPasswordsCount = 2,
                    securityAuthManager = authManager,
                    onOpenSavedPasswords = { vaultOpened = true },
                    onBack = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_category_basics").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_saved_passwords_vault_row").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_detail_open_passwords_vault_button").performClick()
        assertTrue(vaultOpened)
    }
}
