package com.midknightltd.highwaterlist.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.midknightltd.highwaterlist.data.RuleCard
import com.midknightltd.highwaterlist.data.saveRuleCard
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
import java.time.LocalDate
import kotlin.test.assertEquals

/** Spec A S3 due line ("Proof of loss due in 41 days") and S4 / 16.A9 room order (Move up, Move down), as web. */
@RunWith(RobolectricTestRunner::class)
class ListRoomParityTest {
    @get:Rule val rule = createComposeRule()

    @Before fun setUp() { TestShared.install() }

    private fun world(): DebugWorld {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main), device = FakeDeviceControl(DeviceStatus.UNAVAILABLE), world = FakeWorld(deviceAvailable = false))
        runBlocking { w.core.start() }
        Seed.populated(w.core)
        return w
    }

    private fun tap(tag: String) {
        rule.onNodeWithTag(tag, useUnmergedTree = true).performScrollTo().performClick()
        rule.waitForIdle()
    }

    @Test fun theListShowsTheProofOfLossDueLine() {
        val w = world()
        val due = LocalDate.parse(w.core.today()).plusDays(41).toString()
        w.core.saveRuleCard(RuleCard(id = "c1", kind = "deadline", title = "Proof of loss", deadlineTask = "proof_of_loss", dateMode = "exact_date",
            exactDueDate = due, inUse = true, createdAt = "x", updatedAt = "x"))
        rule.setContent { HighwaterListApp(core = w.core, initialScreen = Screen.Main()) }
        rule.waitForIdle()
        rule.onNodeWithText(S("list.due", "words" to "in 41 days"), useUnmergedTree = true).performScrollTo().assertIsDisplayed()
    }

    @Test fun noDueLineWithoutADueDate() {
        val w = world()
        // The seed keeps a 60 day proof of loss card; put every deadline card out of use.
        w.core.cards.filter { it.kind == "deadline" }.forEach { w.core.saveRuleCard(it.copy(inUse = false)) }
        rule.setContent { HighwaterListApp(core = w.core, initialScreen = Screen.Main()) }
        rule.waitForIdle()
        rule.onNodeWithTag("list-due", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test fun aRoomMovesUpAndDown() {
        val w = world()
        val rooms = w.core.workspace.value.orderedRooms
        val second = rooms[1].id
        rule.setContent { HighwaterListApp(core = w.core, initialScreen = Screen.RoomDetail(second)) }
        rule.waitForIdle()
        rule.onNodeWithTag("room-title", useUnmergedTree = true).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("room-move-up", useUnmergedTree = true).performClick(); rule.waitForIdle()
        assertEquals(second, w.core.workspace.value.orderedRooms[0].id)
        rule.onNodeWithTag("room-move-up", useUnmergedTree = true).assertIsNotEnabled()
        rule.onNodeWithTag("room-move-down", useUnmergedTree = true).performClick(); rule.waitForIdle()
        assertEquals(second, w.core.workspace.value.orderedRooms[1].id)
    }
}
