package com.example.update

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.settings.ThemeMode
import com.example.ui.theme.VeyraBrowserTheme
import com.example.ui.update.FlexibleUpdateProgressBanner
import com.example.ui.update.UpdateReadyDialog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class InAppUpdateTest {

    @get:Rule
    val composeRule = createComposeRule()

    private class FakeCooldownStore : InAppUpdateCooldownStore {
        override var lastCheckAtMs: Long = 0L
        override var lastDismissedFlexibleVersion: Int = SharedPreferencesInAppUpdateStore.NO_VERSION
        override var lastDismissedFlexibleAtMs: Long = 0L
        override var lastCancelledImmediateVersion: Int = SharedPreferencesInAppUpdateStore.NO_VERSION
        override var lastCancelledImmediateAtMs: Long = 0L
    }

    @Test
    fun policy_returnsNoneWhenNoUpdateAvailable() {
        val store = FakeCooldownStore()
        val snapshot = UpdateAvailabilitySnapshot(
            updateAvailable = false,
            immediateInProgress = false,
            availableVersionCode = 8,
            updatePriority = 5,
            clientVersionStalenessDays = 60,
            isImmediateAllowed = true,
            isFlexibleAllowed = true
        )
        assertEquals(UpdateDecision.NONE, InAppUpdatePolicy.decide(snapshot, 1_000L, store))
    }

    @Test
    fun policy_selectsFlexibleForNormalPriorityUpdate() {
        val store = FakeCooldownStore()
        val snapshot = UpdateAvailabilitySnapshot(
            updateAvailable = true,
            immediateInProgress = false,
            availableVersionCode = 8,
            updatePriority = 2,
            clientVersionStalenessDays = 3,
            isImmediateAllowed = true,
            isFlexibleAllowed = true
        )
        assertEquals(UpdateDecision.START_FLEXIBLE, InAppUpdatePolicy.decide(snapshot, 10_000L, store))
    }

    @Test
    fun policy_neverAssumesNormalUpdateIsCriticalWhenOnlyImmediateAllowed() {
        val store = FakeCooldownStore()
        val snapshot = UpdateAvailabilitySnapshot(
            updateAvailable = true,
            immediateInProgress = false,
            availableVersionCode = 8,
            updatePriority = 1,
            clientVersionStalenessDays = 5,
            isImmediateAllowed = true,
            isFlexibleAllowed = false
        )
        assertEquals(UpdateDecision.NONE, InAppUpdatePolicy.decide(snapshot, 10_000L, store))
    }

    @Test
    fun policy_selectsImmediateForHighPriorityAndStaleUpdates() {
        val store = FakeCooldownStore()
        val highPriority = UpdateAvailabilitySnapshot(
            updateAvailable = true,
            immediateInProgress = false,
            availableVersionCode = 9,
            updatePriority = 4,
            clientVersionStalenessDays = 0,
            isImmediateAllowed = true,
            isFlexibleAllowed = true
        )
        assertEquals(UpdateDecision.START_IMMEDIATE, InAppUpdatePolicy.decide(highPriority, 10_000L, store))

        val moderateStale = highPriority.copy(updatePriority = 3, clientVersionStalenessDays = 14)
        assertEquals(UpdateDecision.START_IMMEDIATE, InAppUpdatePolicy.decide(moderateStale, 10_000L, store))

        val severelyStale = highPriority.copy(updatePriority = 0, clientVersionStalenessDays = 30)
        assertEquals(UpdateDecision.START_IMMEDIATE, InAppUpdatePolicy.decide(severelyStale, 10_000L, store))
    }

    @Test
    fun policy_fallsBackToFlexibleWhenCriticalImmediateDisallowed() {
        val store = FakeCooldownStore()
        val snapshot = UpdateAvailabilitySnapshot(
            updateAvailable = true,
            immediateInProgress = false,
            availableVersionCode = 9,
            updatePriority = 5,
            clientVersionStalenessDays = 20,
            isImmediateAllowed = false,
            isFlexibleAllowed = true
        )
        assertEquals(UpdateDecision.START_FLEXIBLE, InAppUpdatePolicy.decide(snapshot, 10_000L, store))
    }

    @Test
    fun policy_alwaysResumesInterruptedImmediateUpdateEvenInsideCooldown() {
        val now = 1_000_000L
        val store = FakeCooldownStore().apply {
            lastCancelledImmediateVersion = 9
            lastCancelledImmediateAtMs = now - 1_000L
        }
        val snapshot = UpdateAvailabilitySnapshot(
            updateAvailable = false,
            immediateInProgress = true,
            availableVersionCode = 9,
            updatePriority = 5,
            clientVersionStalenessDays = 0,
            isImmediateAllowed = true,
            isFlexibleAllowed = false
        )
        assertEquals(UpdateDecision.RESUME_IMMEDIATE, InAppUpdatePolicy.decide(snapshot, now, store))
    }

    @Test
    fun policy_suppressesRepeatedFlexiblePromptUntilCooldownOrNewVersion() {
        val now = 10_000_000L
        val store = FakeCooldownStore().apply {
            lastDismissedFlexibleVersion = 8
            lastDismissedFlexibleAtMs = now - 60_000L
        }
        val sameVersion = UpdateAvailabilitySnapshot(
            updateAvailable = true,
            immediateInProgress = false,
            availableVersionCode = 8,
            updatePriority = 1,
            clientVersionStalenessDays = 1,
            isImmediateAllowed = true,
            isFlexibleAllowed = true
        )
        assertEquals(UpdateDecision.NONE, InAppUpdatePolicy.decide(sameVersion, now, store))
        assertFalse(InAppUpdatePolicy.shouldShowDownloadedDialog(8, now, store))

        // After 24h cooldown expires
        val later = now + InAppUpdatePolicy.FLEXIBLE_DISMISS_COOLDOWN_MS
        assertEquals(UpdateDecision.START_FLEXIBLE, InAppUpdatePolicy.decide(sameVersion, later, store))
        assertTrue(InAppUpdatePolicy.shouldShowDownloadedDialog(8, later, store))

        // Immediately allows a newer versionCode
        val newerVersion = sameVersion.copy(availableVersionCode = 9)
        assertEquals(UpdateDecision.START_FLEXIBLE, InAppUpdatePolicy.decide(newerVersion, now, store))
        assertTrue(InAppUpdatePolicy.shouldShowDownloadedDialog(9, now, store))
    }

    @Test
    fun policy_suppressesRepeatedImmediatePromptWithinCooldown() {
        val now = 10_000_000L
        val store = FakeCooldownStore().apply {
            lastCancelledImmediateVersion = 10
            lastCancelledImmediateAtMs = now - 10_000L
        }
        val critical = UpdateAvailabilitySnapshot(
            updateAvailable = true,
            immediateInProgress = false,
            availableVersionCode = 10,
            updatePriority = 5,
            clientVersionStalenessDays = 2,
            isImmediateAllowed = true,
            isFlexibleAllowed = true
        )
        assertEquals(UpdateDecision.NONE, InAppUpdatePolicy.decide(critical, now, store))
        assertEquals(
            UpdateDecision.START_IMMEDIATE,
            InAppUpdatePolicy.decide(critical, now + InAppUpdatePolicy.IMMEDIATE_CANCEL_COOLDOWN_MS, store)
        )
    }

    @Test
    fun policy_computeProgressPercentHandlesEdgeCases() {
        assertNull(InAppUpdatePolicy.computeProgressPercent(50L, 0L))
        assertNull(InAppUpdatePolicy.computeProgressPercent(50L, -10L))
        assertEquals(0, InAppUpdatePolicy.computeProgressPercent(0L, 100L))
        assertEquals(0, InAppUpdatePolicy.computeProgressPercent(-5L, 100L))
        assertEquals(45, InAppUpdatePolicy.computeProgressPercent(45L, 100L))
        assertEquals(100, InAppUpdatePolicy.computeProgressPercent(120L, 100L))
    }

    @Test
    fun policy_shouldRunAutomaticCheckHonorsCooldownAndActiveState() {
        val now = 5_000_000L
        assertTrue(InAppUpdatePolicy.shouldRunAutomaticCheck(true, false, now - 1_000L, now))
        assertTrue(InAppUpdatePolicy.shouldRunAutomaticCheck(false, true, now - 1_000L, now))
        assertFalse(InAppUpdatePolicy.shouldRunAutomaticCheck(false, false, now - 60_000L, now))
        assertTrue(
            InAppUpdatePolicy.shouldRunAutomaticCheck(
                false,
                false,
                now - InAppUpdatePolicy.FOREGROUND_CHECK_COOLDOWN_MS,
                now
            )
        )
    }

    @Test
    fun updateReadyDialog_displaysExpectedTextAndTriggersCallbacks() {
        var restartClicks = 0
        var laterClicks = 0
        composeRule.setContent {
            VeyraBrowserTheme(themeMode = ThemeMode.DARK, isPrivate = false) {
                UpdateReadyDialog(
                    onRestartAndInstall = { restartClicks++ },
                    onLater = { laterClicks++ }
                )
            }
        }

        composeRule.onNodeWithText("VEYRA update is ready").assertIsDisplayed()
        composeRule.onNodeWithTag("in_app_update_restart_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("in_app_update_later_button").assertIsDisplayed().performClick()
        assertEquals(1, restartClicks)
        assertEquals(1, laterClicks)
    }

    @Test
    fun flexibleUpdateProgressBanner_displaysDownloadPercentAndInstallingState() {
        composeRule.setContent {
            VeyraBrowserTheme(themeMode = ThemeMode.LIGHT, isPrivate = false) {
                FlexibleUpdateProgressBanner(
                    state = InAppUpdateUiState.Downloading(
                        bytesDownloaded = 60L,
                        totalBytesToDownload = 100L,
                        progressPercent = 60,
                        availableVersionCode = 8
                    )
                )
            }
        }

        composeRule.onNodeWithTag("in_app_update_progress_banner").assertIsDisplayed()
        composeRule.onNodeWithText("Downloading update… 60%").assertIsDisplayed()
    }
}
