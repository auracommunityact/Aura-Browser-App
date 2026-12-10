package com.example

import android.app.AuthenticationRequiredException
import android.content.Context
import android.content.pm.ProviderInfo
import android.net.Uri
import android.provider.DocumentsContract
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.adblock.BlockCategory
import com.example.adblock.VeyraPrivateDnsController
import com.example.ghost.AuthOutcome
import com.example.ghost.GhostDownloadVault
import com.example.ghost.GhostModeController
import com.example.ghost.GhostSecurityConfig
import com.example.ghost.GhostSelfDestructDuration
import com.example.ghost.GhostSessionSnapshot
import com.example.ghost.GhostShieldState
import com.example.ghost.InMemoryGhostKeyProvider
import com.example.ghost.VaultAuthGate
import com.example.ghost.VeyraSecurityAuthManager
import com.example.privatestorage.PrivateStorageCryptoEngine
import com.example.privatestorage.PrivateStorageFolder
import com.example.privatestorage.PrivateStorageRepository
import com.example.privatestorage.PrivateStorageSortOrder
import com.example.privatestorage.PrivateStorageUsageSummary
import com.example.privatestorage.TestPermanentKeyProvider
import com.example.privatestorage.VeyraPrivateDocumentsProvider
import com.example.settings.BrowserPreferencesRepository
import com.example.ui.ghost.GhostControlCenterScreen
import com.example.ui.ghost.GhostSecurityLockOverlay
import com.example.ui.privatestorage.PrivateStorageScreen
import com.example.ui.theme.VeyraBrowserTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-port")
class VeyraGhostAndPrivateStorageTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var testScope: CoroutineScope
    private lateinit var testKeyProvider: TestPermanentKeyProvider
    private lateinit var privateStorageRepo: PrivateStorageRepository
    private lateinit var ghostVault: GhostDownloadVault
    private lateinit var authManager: VeyraSecurityAuthManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        testScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        testKeyProvider = TestPermanentKeyProvider()

        // Clean isolated test directories before each test
        File(context.filesDir, PrivateStorageRepository.ROOT_DIR_NAME).deleteRecursively()
        File(context.filesDir, GhostDownloadVault.GHOST_TEMP_ROOT_DIR).deleteRecursively()
        context.getSharedPreferences(SECURITY_PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()

        VaultAuthGate.setLockRequired(true)
        VaultAuthGate.lockPrivateStorageNow()

        authManager = VeyraSecurityAuthManager(context)
        privateStorageRepo = PrivateStorageRepository(
            context = context,
            crypto = PrivateStorageCryptoEngine(testKeyProvider)
        )
        ghostVault = GhostDownloadVault(
            context = context,
            keyProvider = InMemoryGhostKeyProvider()
        )
    }

    @After
    fun tearDown() {
        testScope.cancel()
        VaultAuthGate.lockPrivateStorageNow()
        File(context.filesDir, PrivateStorageRepository.ROOT_DIR_NAME).deleteRecursively()
        File(context.filesDir, GhostDownloadVault.GHOST_TEMP_ROOT_DIR).deleteRecursively()
    }

    // =========================================================================
    // 1. GHOST LOCK — PBKDF2 PIN HASHING, CONSTANT-TIME VERIFY & RATE LIMITING
    // =========================================================================

    @Test
    fun pinAuth_validatesHashingRateLimitingAndClear() {
        // Reject too-short or non-numeric PINs
        assertTrue(authManager.setPin("123").isFailure)
        assertTrue(authManager.setPin("12ab").isFailure)
        assertFalse(authManager.hasPinConfigured())

        // Set valid 6-digit PIN
        assertTrue(authManager.setPin("246810").isSuccess)
        assertTrue(authManager.hasPinConfigured())

        // Verify PIN is NOT stored in plaintext inside SharedPreferences
        val rawPrefs = context.getSharedPreferences(SECURITY_PREFS_NAME, Context.MODE_PRIVATE).all
        rawPrefs.values.forEach { value ->
            assertFalse("PIN must never be stored in plaintext", value.toString().contains("246810"))
        }

        // Valid PIN unlocks
        assertEquals(AuthOutcome.Success, authManager.verifyPin("246810"))

        // 5 consecutive invalid attempts trigger lockout
        repeat(4) {
            val outcome = authManager.verifyPin("000000")
            assertTrue(outcome is AuthOutcome.Failed)
        }
        val fifthOutcome = authManager.verifyPin("000000")
        assertTrue(fifthOutcome is AuthOutcome.Failed)
        assertTrue((fifthOutcome as AuthOutcome.Failed).retryAfterSeconds > 0)

        // Even correct PIN is rejected while locked out
        val lockedAttempt = authManager.verifyPin("246810")
        assertTrue(lockedAttempt is AuthOutcome.Failed)

        // Clearing PIN removes hash
        authManager.clearPin()
        assertFalse(authManager.hasPinConfigured())
    }

    // =========================================================================
    // 2. GHOST DOWNLOAD VAULT — ENCRYPTED TEMP STORAGE & DESTRUCTION
    // =========================================================================

    @Test
    fun ghostDownloadVault_encryptsOnDiskDetectsTamperingAndDestroysCleanly() = runBlocking {
        val secretContent = "Confidential Ghost Receipt #9941".toByteArray()
        val sessionId = "ghost-session-test-001"

        val stored = ghostVault.storeEncryptedDownload(
            sessionId = sessionId,
            fileName = "receipt.txt",
            mimeType = "text/plain",
            sourceHost = "example.org",
            inputStream = ByteArrayInputStream(secretContent)
        ).getOrThrow()

        val encryptedFile = File(stored.encryptedFilePath)
        assertTrue(encryptedFile.exists())
        assertTrue(encryptedFile.absolutePath.contains(GhostDownloadVault.GHOST_TEMP_ROOT_DIR))

        // Verify raw ciphertext on disk does NOT contain plaintext
        val rawDiskBytes = encryptedFile.readBytes()
        assertFalse(String(rawDiskBytes).contains("Confidential Ghost Receipt"))

        // Round-trip decryption succeeds with authentic payload
        val decrypted = ghostVault.decryptBytes(stored).getOrThrow()
        assertArrayEquals(secretContent, decrypted)

        // Tampering with ciphertext causes GCM authentication failure
        val tampered = rawDiskBytes.copyOf()
        tampered[tampered.lastIndex] = (tampered[tampered.lastIndex].toInt() xor 0xFF).toByte()
        encryptedFile.writeBytes(tampered)
        assertTrue(ghostVault.decryptBytes(stored).isFailure)

        // Destroying session vault wipes ciphertext file and ephemeral key
        ghostVault.destroySessionVault(sessionId)
        assertFalse(encryptedFile.exists())
        assertTrue(ghostVault.entries.value.isEmpty())
    }

    // =========================================================================
    // 3. GHOST MODE CONTROLLER — IDENTITIES, SHIELD, AUTO-LOCK, PANIC
    // =========================================================================

    @Test
    fun ghostModeController_isolatesIdentitiesTracksRealBlocksAutoLocksAndPanicsSafely() = runBlocking {
        var clearedIncognitoPerms = false
        var closedGhostTabsCount = 0
        var returnedNormalHome = false

        val settingsRepo = BrowserPreferencesRepository(context)
        val dnsController = VeyraPrivateDnsController(
            appContext = context,
            settingsRepo = settingsRepo,
            scope = testScope,
            onStatusFeedback = {}
        )
        val controller = GhostModeController(
            context = context,
            scope = testScope,
            authManager = authManager,
            downloadVault = ghostVault,
            privateStorageRepo = privateStorageRepo,
            privateDnsController = dnsController,
            onCloseAllGhostTabs = { closedGhostTabsCount++ },
            onClearIncognitoPermissions = { clearedIncognitoPerms = true },
            onNavigateToNormalHome = { returnedNormalHome = true },
            onStatusFeedback = {}
        )

        // Configure PIN so auto-lock can enforce lock gate
        authManager.setPin("1357")

        // Start session & create a second isolated Ghost Identity
        val id1 = controller.ensureGhostSessionStarted()
        val id2 = controller.createIsolatedGhostIdentity("Work Account")
        assertNotEquals(id1.id, id2.id)
        assertNotEquals(id1.contextId, id2.contextId)
        assertEquals(2, controller.session.value.identities.size)

        // Real Ghost Shield counters start at 0 (zero fakes) and only increment on genuine blocks
        assertEquals(0, controller.shield.value.sessionTrackersBlocked)
        controller.updateActiveSiteHost("https://news.example.com/article")
        controller.recordRealGhostBlockedRequest("doubleclick.net", BlockCategory.TRACKERS)
        controller.recordRealGhostBlockedRequest("analytics.example.net", BlockCategory.TRACKERS)
        assertEquals(2, controller.shield.value.sessionTrackersBlocked)
        assertEquals("analytics.example.net", controller.shield.value.lastBlockedTrackerDomain)

        // Per-site pause prevents incrementing blocked count for paused site
        controller.toggleGhostShieldForActiveSite()
        assertTrue(controller.shield.value.isSiteShieldPaused)
        controller.recordRealGhostBlockedRequest("tracker.example.net", BlockCategory.TRACKERS)
        assertEquals(2, controller.shield.value.sessionTrackersBlocked)

        // Auto-lock on background locks session WITHOUT closing tabs
        controller.onAppEnteredBackground(hasOpenGhostTabs = true)
        assertTrue(controller.session.value.isLocked)
        assertTrue(controller.session.value.isActive)
        assertEquals(0, closedGhostTabsCount)

        controller.markGhostSessionUnlocked()
        assertFalse(controller.session.value.isLocked)

        // Save a permanent file in VEYRA PRIVATE STORAGE AND a temporary file in Ghost Vault
        val permanentDoc = privateStorageRepo.importBytesSync(
            parentId = PrivateStorageFolder.DOCUMENTS.folderId,
            rawDisplayName = "permanent_contract.txt",
            rawMimeType = "text/plain",
            plaintext = "Permanent encrypted document must survive Ghost Panic!".toByteArray()
        ).getOrThrow()

        val tempGhostDownload = ghostVault.storeEncryptedDownload(
            sessionId = controller.session.value.sessionId!!,
            fileName = "temp_ghost_file.txt",
            mimeType = "text/plain",
            sourceHost = "temp.example.com",
            inputStream = ByteArrayInputStream("Temporary ghost payload".toByteArray())
        ).getOrThrow()

        // Temporary Ghost downloads must NEVER appear automatically in VEYRA Private Storage
        assertTrue(
            privateStorageRepo.searchNodes("temp_ghost_file").isEmpty()
        )

        // Ghost Download open & export are strictly blocked while session is locked
        controller.onAppEnteredBackground(hasOpenGhostTabs = true)
        assertTrue(controller.session.value.isLocked)
        val lockedOpenResult = controller.prepareAuthenticatedGhostDownloadOpenIntent(tempGhostDownload)
        assertTrue("Locked session must block opening Ghost downloads", lockedOpenResult.isFailure)
        val exportFile = File(context.cacheDir, "ghost_export_test.txt").apply { delete() }
        val lockedExportResult = controller.exportGhostDownloadToUri(tempGhostDownload, Uri.fromFile(exportFile))
        assertTrue("Locked session must block exporting Ghost downloads", lockedExportResult.isFailure)
        assertFalse(exportFile.exists())

        // Unlocking allows exporting Ghost download directly via destination URI
        controller.markGhostSessionUnlocked()
        val unlockedExportResult = controller.exportGhostDownloadToUri(tempGhostDownload, Uri.fromFile(exportFile))
        assertTrue("Unlocked session should allow exporting Ghost download", unlockedExportResult.isSuccess)
        assertEquals("Temporary ghost payload", exportFile.readText())
        exportFile.delete()

        // Execute GHOST PANIC
        controller.executeGhostPanic()

        // Temporary Ghost session, tabs, permissions, and temp downloads are completely destroyed
        assertFalse(controller.session.value.isActive)
        assertEquals(1, closedGhostTabsCount)
        assertTrue(clearedIncognitoPerms)
        assertTrue(returnedNormalHome)
        assertFalse(File(tempGhostDownload.encryptedFilePath).exists())
        assertTrue(ghostVault.entries.value.isEmpty())

        // CRITICAL GUARANTEE: Permanent VEYRA PRIVATE STORAGE is 100% untouched & decryptable!
        val survivingBytes = privateStorageRepo.decryptDocumentBytesSync(permanentDoc.documentId).getOrThrow()
        assertEquals(
            "Permanent encrypted document must survive Ghost Panic!",
            String(survivingBytes)
        )

        controller.cleanup()
        dnsController.cleanup()
    }

    // =========================================================================
    // 4. VERIFIED PROMOTION: GHOST DOWNLOAD -> PERMANENT VEYRA PRIVATE STORAGE
    // =========================================================================

    @Test
    fun promoteGhostDownload_verifiesPermanentEncryptionBeforeDeletingTempOriginal() = runBlocking {
        val payload = "Promoted secure research PDF bytes".toByteArray()
        val tempEntry = ghostVault.storeEncryptedDownload(
            sessionId = "ghost-session-promote",
            fileName = "research.pdf",
            mimeType = "application/pdf",
            sourceHost = "papers.example.org",
            inputStream = ByteArrayInputStream(payload)
        ).getOrThrow()

        val tempFile = File(tempEntry.encryptedFilePath)
        assertTrue(tempFile.exists())

        val promoted = privateStorageRepo.promoteGhostDownloadToPermanent(
            entry = tempEntry,
            ghostVault = ghostVault
        ).getOrThrow()

        // Permanent copy exists, belongs to Documents folder, and decrypts identically
        assertEquals(PrivateStorageFolder.DOCUMENTS.folderId, promoted.parentId)
        val decryptedPermanent = privateStorageRepo.decryptDocumentBytesSync(promoted.documentId).getOrThrow()
        assertArrayEquals(payload, decryptedPermanent)

        // Temporary encrypted original was securely removed ONLY after verification
        assertFalse(tempFile.exists())
        assertTrue(ghostVault.entries.value.none { it.id == tempEntry.id })
    }

    // =========================================================================
    // 5. VEYRA PRIVATE STORAGE — CRYPTO INTEGRITY, PERSISTENCE, CRUD & SEARCH
    // =========================================================================

    @Test
    fun privateStorage_persistsEncryptedAcrossRestartsAndSupportsFullFileOperations() = runBlocking {
        // Verify all 7 permanent top-level folders exist immediately
        val rootChildren = privateStorageRepo.listChildren(PrivateStorageFolder.ROOT_DOCUMENT_ID)
        assertEquals(7, rootChildren.size)

        // Create subfolder under Documents
        val subFolder = privateStorageRepo.createFolderSync(
            parentId = PrivateStorageFolder.DOCUMENTS.folderId,
            rawName = "Tax 2026"
        ).getOrThrow()
        assertTrue(subFolder.isDirectory)

        // Import encrypted document
        val originalText = "AES-256-GCM authenticated vault content"
        val doc = privateStorageRepo.importBytesSync(
            parentId = subFolder.documentId,
            rawDisplayName = "statement.txt",
            rawMimeType = "text/plain",
            plaintext = originalText.toByteArray()
        ).getOrThrow()

        // Raw file on disk is encrypted (no plaintext leak)
        val diskBlob = File(privateStorageRepo.getRootDir(), doc.relativeBlobPath)
        assertTrue(diskBlob.exists())
        assertFalse(String(diskBlob.readBytes()).contains("AES-256-GCM authenticated"))

        // Rename, copy, move, search, and sort
        val renamed = privateStorageRepo.renameNodeSync(doc.documentId, "statement_final.txt").getOrThrow()
        assertEquals("statement_final.txt", renamed.displayName)

        val copied = privateStorageRepo.copyNodeSync(
            sourceDocumentId = renamed.documentId,
            targetParentId = PrivateStorageFolder.DOWNLOADS.folderId
        ).getOrThrow()
        assertEquals(PrivateStorageFolder.DOWNLOADS.folderId, copied.parentId)
        assertEquals(originalText, String(privateStorageRepo.decryptDocumentBytesSync(copied.documentId).getOrThrow()))

        val moved = privateStorageRepo.moveNodeSync(
            sourceDocumentId = copied.documentId,
            targetParentId = PrivateStorageFolder.ARCHIVED_SESSIONS.folderId
        ).getOrThrow()
        assertEquals(PrivateStorageFolder.ARCHIVED_SESSIONS.folderId, moved.parentId)

        val searchHits = privateStorageRepo.searchNodes("statement", PrivateStorageSortOrder.NAME_ASC)
        assertEquals(2, searchHits.size)

        // Save webpage snapshot & private bookmark directly
        val pageNode = privateStorageRepo.saveWebPageSnapshot(
            title = "Privacy Specification",
            url = "https://privacy.example.org/spec",
            htmlContent = "<html><body><h1>Offline Encrypted Copy</h1></body></html>"
        ).getOrThrow()
        assertEquals(PrivateStorageFolder.SAVED_PAGES.folderId, pageNode.parentId)

        val bookmarkNode = privateStorageRepo.savePrivateBookmark(
            title = "Secure Reference",
            url = "https://privacy.example.org/spec"
        ).getOrThrow()
        assertEquals(PrivateStorageFolder.BOOKMARKS.folderId, bookmarkNode.parentId)

        // Simulate app restart by instantiating a brand new PrivateStorageRepository with same key
        val orphanTmp = File(privateStorageRepo.getRootDir(), "interrupted_write.vps1.tmp")
        orphanTmp.writeText("partial-crash-garbage")
        assertTrue(orphanTmp.exists())

        val restartedRepo = PrivateStorageRepository(
            context = context,
            crypto = PrivateStorageCryptoEngine(testKeyProvider)
        )

        // Orphan temp file swept safely on startup
        assertFalse(orphanTmp.exists())

        // All encrypted documents and folders persisted cleanly across restart
        val reloadedBytes = restartedRepo.decryptDocumentBytesSync(renamed.documentId).getOrThrow()
        assertEquals(originalText, String(reloadedBytes))
        assertTrue(restartedRepo.usageSummary.value.totalFileCount >= 4)
        assertTrue(restartedRepo.usageSummary.value.totalUsedBytes > 0L)

        // Delete one node and confirm removal
        assertTrue(restartedRepo.deleteNodeSync(moved.documentId).isSuccess)
        assertEquals(null, restartedRepo.getNode(moved.documentId))
    }

    @Test
    fun privateStorageCryptoEngine_rejectsWrongAadContextAndTamperedEnvelope() {
        val engine = PrivateStorageCryptoEngine(testKeyProvider)
        val encrypted = engine.encryptBytes("secret-payload".toByteArray(), "doc:123")

        // Correct context decrypts cleanly
        assertEquals("secret-payload", String(engine.decryptBytes(encrypted, "doc:123")))

        // Mismatched AAD context fails authentication
        try {
            engine.decryptBytes(encrypted, "doc:999")
            fail("Expected AEAD failure for mismatched document AAD")
        } catch (_: Exception) {
            // Expected
        }

        // Corrupted magic header fails
        val badMagic = encrypted.copyOf().apply { this[0] = 'X'.code.toByte() }
        try {
            engine.decryptBytes(badMagic, "doc:123")
            fail("Expected failure for invalid VPS1 magic header")
        } catch (_: Exception) {
            // Expected
        }
    }

    // =========================================================================
    // 6. NATIVE ANDROID FILES INTEGRATION — VeyraPrivateDocumentsProvider
    // =========================================================================

    @Test
    fun documentsProvider_enforcesAuthGateAndStreamsEncryptedReadWriteViaAndroidFiles() {
        val providerInfo = ProviderInfo().apply {
            authority = VeyraPrivateDocumentsProvider.authorityFor(context.packageName)
            exported = true
            grantUriPermissions = true
            readPermission = android.Manifest.permission.MANAGE_DOCUMENTS
            writePermission = android.Manifest.permission.MANAGE_DOCUMENTS
        }
        val provider = Robolectric.buildContentProvider(VeyraPrivateDocumentsProvider::class.java)
            .create(providerInfo)
            .get()

        // 1. queryRoots exposes "VEYRA Private Storage" root
        val rootsCursor = provider.queryRoots(null)
        assertTrue(rootsCursor.moveToFirst())
        val rootIdIdx = rootsCursor.getColumnIndex(DocumentsContract.Root.COLUMN_ROOT_ID)
        val titleIdx = rootsCursor.getColumnIndex(DocumentsContract.Root.COLUMN_TITLE)
        assertEquals(PrivateStorageFolder.ROOT_ID, rootsCursor.getString(rootIdIdx))
        assertEquals("VEYRA Private Storage", rootsCursor.getString(titleIdx))
        rootsCursor.close()

        // 2. When vault is LOCKED, querying children, non-root documents, and isChildDocument throw AuthenticationRequiredException
        VaultAuthGate.setLockRequired(true)
        VaultAuthGate.lockPrivateStorageNow()

        // Root document metadata remains queryable so Android Files can show the locked root node
        val lockedRootDocCursor = provider.queryDocument(PrivateStorageFolder.ROOT_DOCUMENT_ID, null)
        assertTrue(lockedRootDocCursor.moveToFirst())
        lockedRootDocCursor.close()

        var authRequiredThrown = false
        try {
            provider.queryChildDocuments(PrivateStorageFolder.ROOT_DOCUMENT_ID, null, null as String?)
            fail("Locked DocumentsProvider MUST throw AuthenticationRequiredException")
        } catch (_: AuthenticationRequiredException) {
            authRequiredThrown = true
        }
        assertTrue("Expected AuthenticationRequiredException when locked", authRequiredThrown)

        var lockedDocThrown = false
        try {
            provider.queryDocument(PrivateStorageFolder.DOCUMENTS.folderId, null)
            fail("Locked queryDocument for non-root doc MUST throw AuthenticationRequiredException")
        } catch (_: AuthenticationRequiredException) {
            lockedDocThrown = true
        }
        assertTrue("Expected AuthenticationRequiredException for locked non-root queryDocument", lockedDocThrown)

        var lockedIsChildThrown = false
        try {
            provider.isChildDocument(
                PrivateStorageFolder.ROOT_DOCUMENT_ID,
                PrivateStorageFolder.DOCUMENTS.folderId
            )
            fail("Locked isChildDocument MUST throw AuthenticationRequiredException")
        } catch (_: AuthenticationRequiredException) {
            lockedIsChildThrown = true
        }
        assertTrue("Expected AuthenticationRequiredException for locked isChildDocument", lockedIsChildThrown)

        // 3. Unlock vault -> full DocumentsProvider CRUD + zero-disk reliable pipe encryption/decryption
        VaultAuthGate.markPrivateStorageUnlocked()
        val childrenCursor = provider.queryChildDocuments(
            PrivateStorageFolder.ROOT_DOCUMENT_ID,
            null,
            null as String?
        )
        assertEquals(7, childrenCursor.count)
        childrenCursor.close()

        val createdDocId = provider.createDocument(
            PrivateStorageFolder.DOCUMENTS.folderId,
            "text/plain",
            "files_app_note.txt"
        )
        assertNotNull(createdDocId)

        // Write through Android Files zero-disk reliable pipe (no temp plaintext file created on disk)
        val writePayload = "Written from Android Files app and encrypted transparently!"
        val writePfd = provider.openDocument(createdDocId, "w", null)
        FileOutputStream(writePfd.fileDescriptor).use { out ->
            out.write(writePayload.toByteArray())
            out.flush()
        }
        writePfd.close()

        // Wait briefly for the background reliable-pipe reader to complete AES-256-GCM encryption
        val providerRepo = PrivateStorageRepository.getInstance(context)
        val deadlineMs = System.currentTimeMillis() + 3_000L
        while (System.currentTimeMillis() < deadlineMs) {
            if (providerRepo.getNode(createdDocId)?.plaintextSizeBytes == writePayload.toByteArray().size.toLong()) {
                break
            }
            Thread.sleep(25L)
        }
        assertEquals(
            "Reliable write pipe should encrypt and persist payload automatically",
            writePayload.toByteArray().size.toLong(),
            providerRepo.getNode(createdDocId)?.plaintextSizeBytes
        )

        val readPfd = provider.openDocument(createdDocId, "r", null)
        val readBack = FileInputStream(readPfd.fileDescriptor).use { input ->
            input.readBytes().decodeToString()
        }
        readPfd.close()
        assertEquals(writePayload, readBack)

        // Rename, copy, move, search, and delete through DocumentsProvider
        val renamedId = provider.renameDocument(createdDocId, "files_app_renamed.txt")
        assertEquals(createdDocId, renamedId)

        val copiedId = provider.copyDocument(createdDocId, PrivateStorageFolder.DOWNLOADS.folderId)
        assertNotNull(copiedId)
        val movedId = provider.moveDocument(
            copiedId,
            PrivateStorageFolder.DOWNLOADS.folderId,
            PrivateStorageFolder.ARCHIVED_SESSIONS.folderId
        )
        assertEquals(copiedId, movedId)

        val searchCursor = provider.querySearchDocuments(PrivateStorageFolder.ROOT_ID, "files_app_renamed", null)
        assertTrue(searchCursor.count >= 1)
        searchCursor.close()

        provider.deleteDocument(createdDocId)
        provider.deleteDocument(copiedId)
        val afterDeleteSearch = provider.querySearchDocuments(PrivateStorageFolder.ROOT_ID, "files_app_renamed", null)
        assertEquals(0, afterDeleteSearch.count)
        afterDeleteSearch.close()
    }

    // =========================================================================
    // 7. COMPOSE UI SMOKE & INTERACTION TESTS
    // =========================================================================

    @Test
    fun ghostControlCenter_displaysRealStatsSelfDestructAndPanicAction() {
        var panicClicked = false
        var selectedDuration: GhostSelfDestructDuration? = null

        composeRule.setContent {
            VeyraBrowserTheme(isPrivate = true) {
                GhostControlCenterScreen(
                    session = GhostSessionSnapshot(
                        isActive = true,
                        sessionId = "s-ui",
                        remainingSeconds = 900L
                    ),
                    shield = GhostShieldState(
                        enabled = true,
                        sessionTrackersBlocked = 7,
                        activeSiteHost = "example.com"
                    ),
                    securityConfig = GhostSecurityConfig(
                        selfDestructDuration = GhostSelfDestructDuration.FIFTEEN_MIN
                    ),
                    privateStorageUsage = PrivateStorageUsageSummary(totalFileCount = 3),
                    onToggleGhostMode = {},
                    onExecuteGhostPanic = { panicClicked = true },
                    onLockGhostNow = {},
                    onSelectSelfDestruct = { selectedDuration = it },
                    onCreateIsolatedIdentity = {},
                    onToggleGhostShield = {},
                    onToggleSiteShield = {},
                    onRefreshFilterLists = {},
                    onToggleBiometricLock = {},
                    onToggleAutoLockBackground = {},
                    onToggleFlagSecure = {},
                    onToggleHideRecents = {},
                    onSavePin = { Result.success(Unit) },
                    onClearPin = {},
                    onOpenGhostDownload = {},
                    onPromoteGhostDownloadToPrivateStorage = {},
                    onDeleteGhostDownload = {},
                    onOpenPrivateStorage = {},
                    onBack = {}
                )
            }
        }

        composeRule.onNodeWithText("VEYRA Ghost Mode").assertIsDisplayed()
        composeRule.onNodeWithTag("ghost_panic_button").assertIsDisplayed().performClick()
        assertTrue(panicClicked)

        composeRule.onNodeWithTag("ghost_timer_30").performClick()
        assertEquals(GhostSelfDestructDuration.THIRTY_MIN, selectedDuration)
    }

    @Test
    fun ghostLockOverlay_displaysGateAndPanicEscape() {
        authManager.setPin("1234")
        var panicTriggered = false

        composeRule.setContent {
            VeyraBrowserTheme(isPrivate = true) {
                GhostSecurityLockOverlay(
                    title = "VEYRA Ghost Mode Locked",
                    subtitle = "Authenticate to resume",
                    authManager = authManager,
                    biometricEnabled = false,
                    pinConfigured = true,
                    showGhostPanicAction = true,
                    onAuthenticated = {},
                    onGhostPanic = { panicTriggered = true }
                )
            }
        }

        composeRule.onNodeWithTag("ghost_security_lock_overlay").assertIsDisplayed()
        composeRule.onNodeWithTag("ghost_lock_pin_input").assertIsDisplayed()
        composeRule.onNodeWithTag("ghost_lock_panic_button").performClick()
        assertTrue(panicTriggered)
    }

    @Test
    fun privateStorageScreen_gatesAccessUntilUnlocked() {
        composeRule.setContent {
            VeyraBrowserTheme(isPrivate = true) {
                PrivateStorageScreen(
                    repository = privateStorageRepo,
                    authManager = authManager,
                    securityConfig = GhostSecurityConfig(biometricLockEnabled = false, pinConfigured = true),
                    isUnlocked = false,
                    nodesMap = privateStorageRepo.nodes.value,
                    usageSummary = privateStorageRepo.usageSummary.value,
                    onUnlocked = {},
                    onLockVault = {},
                    onImportUris = { _, _ -> },
                    onExportNodeToUri = { _, _ -> },
                    onPrepareAuthorizedIntent = { _, _ -> Result.failure(IllegalStateException()) },
                    onShowMessage = {},
                    onBack = {}
                )
            }
        }

        // When locked, Private Storage shows security overlay and does NOT reveal folders
        composeRule.onNodeWithTag("ghost_security_lock_overlay").assertIsDisplayed()
        composeRule.onNodeWithText("Unlock VEYRA Private Storage").assertIsDisplayed()
    }

    @Test
    fun privateStorageScreen_whenUnlockedDisplaysFolderUsageStripAndPermanentFolders() {
        composeRule.setContent {
            VeyraBrowserTheme(isPrivate = true) {
                PrivateStorageScreen(
                    repository = privateStorageRepo,
                    authManager = authManager,
                    securityConfig = GhostSecurityConfig(biometricLockEnabled = false, pinConfigured = false),
                    isUnlocked = true,
                    nodesMap = privateStorageRepo.nodes.value,
                    usageSummary = privateStorageRepo.usageSummary.value,
                    onUnlocked = {},
                    onLockVault = {},
                    onImportUris = { _, _ -> },
                    onExportNodeToUri = { _, _ -> },
                    onPrepareAuthorizedIntent = { _, _ -> Result.failure(IllegalStateException()) },
                    onShowMessage = {},
                    onBack = {}
                )
            }
        }

        val topRootFolder = privateStorageRepo
            .listChildren(PrivateStorageFolder.ROOT_DOCUMENT_ID, PrivateStorageSortOrder.DATE_DESC)
            .first()
        composeRule.onNodeWithTag("private_storage_folder_usage_strip").assertIsDisplayed()
        composeRule.onNodeWithTag("private_storage_open_files_app_button").assertIsDisplayed()
        composeRule.onNodeWithTag("private_storage_search_input").assertIsDisplayed()
        composeRule.onNodeWithTag("private_node_${topRootFolder.documentId}").assertIsDisplayed()
    }

    companion object {
        private const val SECURITY_PREFS_NAME = "veyra_ghost_security_prefs"
    }
}
