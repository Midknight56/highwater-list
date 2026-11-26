package com.midknightltd.highwaterlist.ui

import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.debug.FakeDeviceControl
import com.midknightltd.highwaterlist.logic.TestShared
import com.midknightltd.hybridkit.gate.GateState
import kotlin.test.assertEquals
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

// With no model, "Check again" checks again and then says so by the button, and TalkBack reads it out (a polite live
// region); before, the press showed nothing.
@RunWith(RobolectricTestRunner::class)
class ModelCheckAgainTest {
    @get:Rule val rule = createComposeRule()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    @After fun tearDown() = scope.cancel()
    @Before fun setUp() = TestShared.install()

    @Test fun checkAgainWithNoModelSaysItIsStillMissingReadOutToScreenReaders() {
        val world = DebugWorld(scope)
        rule.setContent { ScreensModel(world.core, onBack = {}) }
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Check again").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("gate-still-none").assertDoesNotExist()
        rule.onNodeWithText("Check again").performScrollTo().performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("gate-still-none").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("gate-still-none")
            .assertTextEquals(LINE)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
    }

    @Test fun failedCheckKeepsCheckAgainAndReportsMissingOnlyWhenConfirmed() {
        val device = FakeDeviceControl().apply { failStatusCheck = true }
        val world = DebugWorld(scope, device = device)
        rule.setContent { ScreensModel(world.core, onBack = {}) }
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Check again").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("gate-words").assertTextEquals("Could not check the on device model. Try again.")
        assertEquals("error", gateWord(world.core.gate.state.value))

        rule.onNodeWithText("Check again").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("gate-still-none").assertDoesNotExist()
        assertEquals(GateState.CheckFailed(), world.core.gate.state.value)

        device.failStatusCheck = false
        rule.onNodeWithText("Check again").performScrollTo().performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("gate-still-none").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("gate-still-none").assertTextEquals(LINE)
    }
}

private const val LINE = "Checked just now: still no on device model."
