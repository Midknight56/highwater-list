package com.midknightltd.highwaterlist.ui

import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.debug.FakeDeviceControl
import com.midknightltd.highwaterlist.logic.TestShared
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.gate.DeviceStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Cloud help from More, as web (S19More.tsx, S21Up.tsx) and docs/JUDGES.md step 3 have it: the switch turns on, a
 * Continue appears under it, Continue opens the two questions, and the questions' Continue goes back to More.
 */
@RunWith(RobolectricTestRunner::class)
class CloudStepTest {
    @get:Rule val rule = createComposeRule()

    @Before fun setUp() { TestShared.install() }

    private fun count(tag: String) = rule.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().size

    @Test fun theSwitchThenContinueThenTheQuestionsThenBackOnMore() {
        val w = DebugWorld(
            CoroutineScope(SupervisorJob() + Dispatchers.Main),
            device = FakeDeviceControl(DeviceStatus.AVAILABLE),
            world = FakeWorld(deviceAvailable = true),
        )
        runBlocking { w.core.start() }
        Seed.populated(w.core)
        rule.setContent { HighwaterListApp(core = w.core, initialScreen = Screen.Main(MainTab.More)) }
        rule.waitForIdle()

        rule.onNodeWithText(S("more.cloud")).performScrollTo().performClick(); rule.waitForIdle()
        assertEquals(0, count("up-questions"), "the switch does not jump to the questions; web shows a Continue first")
        assertTrue(w.core.consent.cloudHelpOn, "the switch is on, as on web")
        rule.onNodeWithTag("more-cloud-continue").performScrollTo().performClick(); rule.waitForIdle()
        assertEquals(1, count("up-questions"), "Continue opens the questions")

        rule.onNode(hasText(S("common.yes")) and hasAnyAncestor(hasTestTag("up-questions")), useUnmergedTree = true).performScrollTo().performClick()
        rule.onNodeWithTag("country-US", useUnmergedTree = true).performScrollTo().performClick()
        rule.onNode(hasText(S("up.continue")) and hasAnyAncestor(hasTestTag("up-questions")), useUnmergedTree = true).performScrollTo().performClick()
        rule.waitForIdle()

        assertEquals(0, count("up-questions"), "the questions are done")
        assertEquals(0, count("more-cloud-continue"), "nothing is left to answer")
        rule.onNodeWithText(S("more.cloud")).assertExists("the last Continue goes back to More, as on web")
        assertEquals("yes", w.core.consent.adult)
        assertEquals("US", w.core.consent.currentCountry)
        assertTrue(w.core.consent.cloudHelpOn)
    }
}
