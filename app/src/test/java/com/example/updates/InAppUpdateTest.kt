package com.example.updates

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InAppUpdateTest {

    private class InMemoryPreferenceBacking : UpdatePreferenceBacking {
        val longs = mutableMapOf<String, Long>()
        val ints = mutableMapOf<String, Int>()

        override fun getLong(key: String, defaultValue: Long): Long = longs[key] ?: defaultValue
        override fun putLong(key: String, value: Long) {
            longs[key] = value
        }

        override fun getInt(key: String, defaultValue: Int): Int = ints[key] ?: defaultValue
        override fun putInt(key: String, value: Int) {
            ints[key] = value
        }

        override fun remove(key: String) {
            longs.remove(key)
            ints.remove(key)
        }
    }

    private fun snapshot(
        availability: Int = PlayUpdateAvailability.UPDATE_AVAILABLE,
        versionCode: Int = 8,
        priority: Int = 0,
        stalenessDays: Int? = null,
        immediateAllowed: Boolean = true,
        flexibleAllowed: Boolean = true,
        isDownloaded: Boolean = false
    ) = UpdateMetadataSnapshot(
        updateAvailability = availability,
        availableVersionCode = versionCode,
        updatePriority = priority,
        clientVersionStalenessDays = stalenessDays,
        isImmediateAllowed = immediateAllowed,
        isFlexibleAllowed = flexibleAllowed,
        isDownloaded = isDownloaded
    )

    @Test
    fun normalUpdateSelectsFlexible() {
        val store = InAppUpdateCooldownStore(InMemoryPreferenceBacking())
        val decision = InAppUpdatePolicy.selectDecision(
            snapshot = snapshot(priority = 1, stalenessDays = 5),
            cooldownStore = store,
            nowMs = 1_000_000L
        )
        assertEquals(InAppUpdateDecision.Start(InAppUpdateMode.FLEXIBLE), decision)
    }

    @Test
    fun highPriorityUpdateSelectsImmediate() {
        val store = InAppUpdateCooldownStore(InMemoryPreferenceBacking())
        val decision = InAppUpdatePolicy.selectDecision(
            snapshot = snapshot(priority = 4, stalenessDays = 0),
            cooldownStore = store,
            nowMs = 1_000_000L
        )
        assertEquals(InAppUpdateDecision.Start(InAppUpdateMode.IMMEDIATE), decision)
    }

    @Test
    fun mediumPriorityAndThirtyDayStalenessSelectsImmediate() {
        val store = InAppUpdateCooldownStore(InMemoryPreferenceBacking())
        val decision = InAppUpdatePolicy.selectDecision(
            snapshot = snapshot(priority = 2, stalenessDays = 30),
            cooldownStore = store,
            nowMs = 1_000_000L
        )
        assertEquals(InAppUpdateDecision.Start(InAppUpdateMode.IMMEDIATE), decision)
    }

    @Test
    fun extremeStalenessSelectsImmediateEvenWithZeroPriority() {
        val store = InAppUpdateCooldownStore(InMemoryPreferenceBacking())
        val decision = InAppUpdatePolicy.selectDecision(
            snapshot = snapshot(priority = 0, stalenessDays = 90),
            cooldownStore = store,
            nowMs = 1_000_000L
        )
        assertEquals(InAppUpdateDecision.Start(InAppUpdateMode.IMMEDIATE), decision)
    }

    @Test
    fun missingPriorityAndStalenessFallsBackSafely() {
        val store = InAppUpdateCooldownStore(InMemoryPreferenceBacking())

        val flexibleDecision = InAppUpdatePolicy.selectDecision(
            snapshot = snapshot(priority = 0, stalenessDays = null, immediateAllowed = true, flexibleAllowed = true),
            cooldownStore = store,
            nowMs = 1_000_000L
        )
        assertEquals(InAppUpdateDecision.Start(InAppUpdateMode.FLEXIBLE), flexibleDecision)

        val immediateOnlyFallback = InAppUpdatePolicy.selectDecision(
            snapshot = snapshot(priority = 0, stalenessDays = null, immediateAllowed = true, flexibleAllowed = false),
            cooldownStore = store,
            nowMs = 1_000_000L
        )
        assertEquals(InAppUpdateDecision.Start(InAppUpdateMode.IMMEDIATE), immediateOnlyFallback)
    }

    @Test
    fun noUpdateOrUnknownReturnsNone() {
        val store = InAppUpdateCooldownStore(InMemoryPreferenceBacking())
        assertEquals(
            InAppUpdateDecision.None,
            InAppUpdatePolicy.selectDecision(snapshot(availability = PlayUpdateAvailability.UPDATE_NOT_AVAILABLE), store, 1_000_000L)
        )
        assertEquals(
            InAppUpdateDecision.None,
            InAppUpdatePolicy.selectDecision(snapshot(availability = PlayUpdateAvailability.UNKNOWN), store, 1_000_000L)
        )
    }

    @Test
    fun inProgressImmediateUpdateAlwaysResumesEvenDuringCooldown() {
        val backing = InMemoryPreferenceBacking()
        val store = InAppUpdateCooldownStore(backing)
        val now = 10_000_000L
        store.recordImmediateCanceled(versionCode = 8, nowMs = now)

        val decision = InAppUpdatePolicy.selectDecision(
            snapshot = snapshot(
                availability = PlayUpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS,
                versionCode = 8,
                priority = 5
            ),
            cooldownStore = store,
            nowMs = now + 5_000L
        )
        assertEquals(
            InAppUpdateDecision.Start(InAppUpdateMode.IMMEDIATE, isResumeInProgress = true),
            decision
        )
    }

    @Test
    fun cooldownPersistsAcrossRestartAndResetsOnNewVersionOrInstall() {
        val backing = InMemoryPreferenceBacking()
        val now = 1_000_000L
        val firstSession = InAppUpdateCooldownStore(backing)
        firstSession.recordFlexibleDismissedOrCanceled(versionCode = 8, nowMs = now)

        // Simulate app restart with a fresh store instance reading persisted backing
        val restartedSession = InAppUpdateCooldownStore(backing)
        assertEquals(
            InAppUpdateDecision.None,
            InAppUpdatePolicy.selectDecision(snapshot(versionCode = 8, priority = 1), restartedSession, now + 60_000L)
        )

        // Newer release version bypasses old version suppression
        assertEquals(
            InAppUpdateDecision.Start(InAppUpdateMode.FLEXIBLE),
            InAppUpdatePolicy.selectDecision(snapshot(versionCode = 9, priority = 1), restartedSession, now + 60_000L)
        )

        // After 24h cooldown expires, version 8 is eligible again
        assertEquals(
            InAppUpdateDecision.Start(InAppUpdateMode.FLEXIBLE),
            InAppUpdatePolicy.selectDecision(
                snapshot(versionCode = 8, priority = 1),
                restartedSession,
                now + InAppUpdateCooldownStore.FLEXIBLE_COOLDOWN_MS + 1L
            )
        )

        // Installed event clears suppression
        restartedSession.recordUpdateInstalled()
        assertTrue(restartedSession.canLaunchFlexible(versionCode = 8, nowMs = now + 1_000L))
    }

    @Test
    fun resumeCheckThrottleSkipsRapidForegroundSwitchesUnlessPending() {
        val store = InAppUpdateCooldownStore(InMemoryPreferenceBacking())
        val start = 5_000_000L

        assertTrue(store.shouldCheckNow(isResume = false, nowMs = start, hasPendingOrDownloadedState = false))
        store.recordCheckAttempt(start)

        // Rapid resume 2 minutes later is throttled
        assertFalse(store.shouldCheckNow(isResume = true, nowMs = start + 120_000L, hasPendingOrDownloadedState = false))

        // Pending/downloaded state always rechecks
        assertTrue(store.shouldCheckNow(isResume = true, nowMs = start + 120_000L, hasPendingOrDownloadedState = true))

        // Resume after 15 minutes proceeds
        assertTrue(
            store.shouldCheckNow(
                isResume = true,
                nowMs = start + InAppUpdateCooldownStore.RESUME_CHECK_INTERVAL_MS,
                hasPendingOrDownloadedState = false
            )
        )
    }

    @Test
    fun downloadedStatePromptsReadyDialogAndLaterPreservesDownloadedFlag() {
        val backing = InMemoryPreferenceBacking()
        val store = InAppUpdateCooldownStore(backing)
        val now = 2_000_000L

        assertEquals(
            InAppUpdateDecision.PromptDownloadedReady,
            InAppUpdatePolicy.selectDecision(snapshot(versionCode = 8, isDownloaded = true), store, now)
        )

        val downloading = InAppUpdateStateReducer.onDownloadProgress(
            current = InAppUpdateUiState(availableVersionCode = 8, isFlowInFlight = true),
            bytesDownloaded = 50L,
            totalBytesToDownload = 200L
        )
        assertEquals(25, downloading.downloadProgressPercent)
        assertTrue(downloading.isDownloading)

        val downloaded = InAppUpdateStateReducer.onDownloaded(downloading, showDialog = true)
        assertTrue(downloaded.isDownloadedReadyToInstall)
        assertTrue(downloaded.showReadyToInstallDialog)
        assertFalse(downloaded.isFlowInFlight)
        assertEquals(100, downloaded.downloadProgressPercent)

        store.recordReadyDialogLater(versionCode = 8, nowMs = now)
        val afterLater = InAppUpdateStateReducer.onLaterDismissed(downloaded)
        assertTrue(afterLater.isDownloadedReadyToInstall)
        assertFalse(afterLater.showReadyToInstallDialog)
        assertEquals(
            InAppUpdateDecision.None,
            InAppUpdatePolicy.selectDecision(snapshot(versionCode = 8, isDownloaded = true), store, now + 60_000L)
        )

        val installing = InAppUpdateStateReducer.onInstalling(afterLater)
        assertTrue(installing.isInstalling)
        assertFalse(installing.showReadyToInstallDialog)

        val installed = InAppUpdateStateReducer.onInstalled()
        assertEquals(InAppInstallStatus.INSTALLED, installed.installStatus)
        assertFalse(installed.isDownloadedReadyToInstall)
    }

    @Test
    fun failureAndCancellationResetInFlightFlagSafely() {
        val inFlight = InAppUpdateUiState(
            isChecking = true,
            isFlowInFlight = true,
            activeMode = InAppUpdateMode.FLEXIBLE,
            downloadProgressPercent = 40
        )

        val canceled = InAppUpdateStateReducer.onCanceled(inFlight)
        assertFalse(canceled.isChecking)
        assertFalse(canceled.isFlowInFlight)
        assertEquals(InAppInstallStatus.CANCELED, canceled.installStatus)
        assertNull(canceled.downloadProgressPercent)

        val failed = InAppUpdateStateReducer.onFailed(inFlight, errorMessageRes = 123)
        assertFalse(failed.isChecking)
        assertFalse(failed.isFlowInFlight)
        assertEquals(InAppInstallStatus.FAILED, failed.installStatus)
        assertEquals(123, failed.errorMessageRes)
    }

    @Test
    fun progressPercentHandlesUnknownOrOutOfBoundsSizes() {
        assertNull(InAppUpdatePolicy.calculateProgressPercent(bytesDownloaded = 10L, totalBytesToDownload = 0L))
        assertNull(InAppUpdatePolicy.calculateProgressPercent(bytesDownloaded = 10L, totalBytesToDownload = -5L))
        assertEquals(0, InAppUpdatePolicy.calculateProgressPercent(bytesDownloaded = -10L, totalBytesToDownload = 100L))
        assertEquals(100, InAppUpdatePolicy.calculateProgressPercent(bytesDownloaded = 150L, totalBytesToDownload = 100L))
        assertEquals(75, InAppUpdatePolicy.calculateProgressPercent(bytesDownloaded = 75L, totalBytesToDownload = 100L))
    }
}
