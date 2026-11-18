package com.midknightltd.highwaterlist.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import com.midknightltd.highwaterlist.data.FeatureIds
import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.debug.FakeDeviceControl
import com.midknightltd.highwaterlist.logic.TestShared
import com.midknightltd.hybridkit.fake.FakeAnswer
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
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Spec A 3a Loading: "A Stop button is always there." As web (Reading with onStop on S5, S6, S7 note, S9, S10, S16):
 * Stop ends the read, the screen is usable again, and nothing from the stopped read is added.
 */
@RunWith(RobolectricTestRunner::class)
class StopReadTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Before fun setUp() { TestShared.install() }

    private fun has(text: String) = rule.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun world(answer: FakeAnswer): DebugWorld {
        val w = DebugWorld(
            CoroutineScope(SupervisorJob() + Dispatchers.Main),
            device = FakeDeviceControl(DeviceStatus.AVAILABLE),
            world = FakeWorld(deviceAvailable = true),
            answers = listOf(answer),
        )
        runBlocking { w.core.start() }
        Seed.populated(w.core)
        return w
    }

    @Test fun stopOnATypedLineEndsTheReadAndAddsNothing() {
        // The model holds its answer for 10 minutes: the read is still running when Stop is pressed.
        val w = world(FakeAnswer(FeatureIds.F2, side = "ON_DEVICE", text = """{"items":[{"name":"Lamp","qty":1,"cat":"other","age_years":null,"room":null}]}""", delayMs = 600_000))
        val room = w.core.workspace.value.orderedRooms.first()
        val before = w.core.workspace.value.items.size
        rule.setContent { HighwaterListApp(core = w.core, initialScreen = Screen.LineScreen(room.id)) }
        rule.waitForIdle()
        rule.onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag("line-text")), useUnmergedTree = true).performTextReplacement("a lamp")
        rule.onNodeWithTag("line-add").performClick(); rule.waitForIdle()
        assertTrue(has(S("common.reading")), "the read is running")
        rule.onNodeWithText(S("common.stop")).performClick(); rule.waitForIdle()
        assertFalse(has(S("common.stop")), "Stop ends the read")
        rule.onNodeWithTag("line-add").assertExists("Add is back")
        assertEquals(before, w.core.workspace.value.items.size, "nothing from the stopped read is added")
    }

    @Test fun stopOnTheDamageNoteEndsTheWriting() {
        val w = world(FakeAnswer(FeatureIds.F3, side = "ON_DEVICE", text = "Water damage.", delayMs = 600_000))
        val sofa = w.core.workspace.value.items.values.first { it.name == "Sofa" }
        rule.setContent { HighwaterListApp(core = w.core, initialScreen = Screen.ItemDetail(sofa.id)) }
        rule.waitForIdle()
        rule.onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag("note-words")), useUnmergedTree = true).performScrollTo().performTextReplacement("wet")
        rule.onNodeWithTag("note-write").performScrollTo().performClick(); rule.waitForIdle()
        assertTrue(has(S("common.writing")))
        rule.onNodeWithText(S("common.stop")).performScrollTo().performClick(); rule.waitForIdle()
        assertFalse(has(S("common.writing")), "Stop ends the writing")
        rule.onNodeWithTag("note-write").assertExists("Write it for me is back")
    }
}
