package com.midknightltd.highwaterlist.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import com.midknightltd.highwaterlist.data.money
import com.midknightltd.highwaterlist.data.saveItem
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
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * S7 parity with web S07Item.tsx and iPhone S07Item.swift (spec A S7 and 16.A9): back with unsaved changes asks
 * Save, Discard or Keep editing; Delete asks first; a Room field; the line total under the price; an estimate offers
 * "Use {amount}" and "Type my own", and a used estimate shows "Estimate you accepted" with "I checked this price".
 */
// A real phone size (Pixel 4a): Robolectric's default 320x470 is smaller than any phone in the table, and the
// two-row header of the 24 Nov 2026 redesign left no room there for the room's rows.
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w393dp-h851dp")
class ItemParityTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Before fun setUp() { TestShared.install() }

    private fun world(): DebugWorld {
        val w = DebugWorld(
            CoroutineScope(SupervisorJob() + Dispatchers.Main),
            device = FakeDeviceControl(DeviceStatus.AVAILABLE),
            world = FakeWorld(deviceAvailable = true),
        )
        runBlocking { w.core.start() }
        Seed.populated(w.core)
        return w
    }

    private fun item(w: DebugWorld, name: String) = w.core.workspace.value.items.values.first { it.name == name }

    private fun open(w: DebugWorld, id: String) {
        rule.setContent { HighwaterListApp(core = w.core, initialScreen = Screen.Main(MainTab.List)) }
        rule.waitForIdle()
        go(w, id)
    }

    /** From the List or a room: open the item's room, then the item. */
    private fun go(w: DebugWorld, id: String) {
        rule.onNodeWithText(w.core.workspace.value.rooms.getValue(w.core.workspace.value.item(id)!!.roomId).name).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(w.core.workspace.value.item(id)!!.name).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(S("item.title")).assertExists("the item screen is open")
    }

    private fun systemBack() {
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    private fun has(text: String) = rule.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    @Test fun backWithAnEditAsksAndEachAnswerDoesItsJob() {
        val w = world()
        val sofa = item(w, "Sofa")
        open(w, sofa.id)
        rule.onNode(hasSetTextAction() and hasText("Sofa")).performTextReplacement("Big sofa")
        rule.waitForIdle()
        // The on screen Back asks.
        rule.onNodeWithText(S("common.back")).performClick(); rule.waitForIdle()
        assertTrue(has(S("item.unsaved")), "Back with an edit asks: Save your changes?")
        assertTrue(has(S("common.discard")) && has(S("common.keep_editing")))
        // Keep editing: still here, the edit is kept.
        rule.onNodeWithText(S("common.keep_editing")).performClick(); rule.waitForIdle()
        assertFalse(has(S("item.unsaved")))
        rule.onNode(hasSetTextAction() and hasText("Big sofa")).assertExists("Keep editing keeps the edit")
        // The system Back asks too; Discard leaves and saves nothing.
        systemBack()
        assertTrue(has(S("item.unsaved")), "the system Back asks the same question")
        rule.onNodeWithText(S("common.discard")).performClick(); rule.waitForIdle()
        assertFalse(has(S("item.title")), "Discard leaves the item screen")
        assertEquals("Sofa", w.core.workspace.value.item(sofa.id)!!.name, "Discard saves nothing")
    }

    @Test fun backWithNoEditLeavesAtOnceAndSaveFromTheQuestionSaves() {
        val w = world()
        val sofa = item(w, "Sofa")
        open(w, sofa.id)
        rule.onNodeWithText(S("common.back")).performClick(); rule.waitForIdle()
        assertFalse(has(S("item.unsaved")), "no edit, no question")
        assertFalse(has(S("item.title")))
        rule.onNodeWithText("Sofa").performClick(); rule.waitForIdle()
        rule.onNode(hasSetTextAction() and hasText("Sofa")).performTextReplacement("Grey sofa")
        rule.waitForIdle()
        systemBack()
        rule.onAllNodes(hasText(S("common.save")), useUnmergedTree = true).fetchSemanticsNodes().let { assertTrue(it.size >= 2, "Save is in the question") }
        rule.onNode(hasText(S("common.save")) and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.hasTestTag("item-unsaved"))).performClick()
        rule.waitForIdle()
        assertEquals("Grey sofa", w.core.workspace.value.item(sofa.id)!!.name)
    }

    @Test fun deleteAsksFirst() {
        val w = world()
        val sofa = item(w, "Sofa")
        open(w, sofa.id)
        rule.onNodeWithText(S("common.delete")).scrollToIfScrolls().performClick(); rule.waitForIdle()
        assertTrue(has(S("room.delete_item", "name" to "Sofa")), "Delete asks first")
        assertNotNull(w.core.workspace.value.item(sofa.id), "nothing is deleted before the answer")
        rule.onNodeWithText(S("common.cancel")).performClick(); rule.waitForIdle()
        assertNotNull(w.core.workspace.value.item(sofa.id))
        rule.onNodeWithText(S("common.delete")).scrollToIfScrolls().performClick(); rule.waitForIdle()
        rule.onNode(hasText(S("common.delete")) and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.hasTestTag("item-delete-ask"))).performClick()
        rule.waitForIdle()
        assertNull(w.core.workspace.value.item(sofa.id))
    }

    @Test fun roomFieldAndLineTotal() {
        val w = world()
        val sofa = item(w, "Sofa")
        w.core.saveItem(sofa.copy(qty = 2))
        open(w, sofa.id)
        assertTrue(has(S("item.room")), "S7 has a Room field")
        assertTrue(has(S("item.line_total", "amount" to w.core.money(170000L))), "the line total is under the price")
    }

    // Room and Category are lists that open under the box, as the board draws them (24 Nov 2026), with the same choices.
    @Test fun roomAndCategoryAreDropdowns() {
        val w = world()
        val sofa = item(w, "Sofa")
        open(w, sofa.id)
        val lists = rule.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.Role, androidx.compose.ui.semantics.Role.DropdownList), useUnmergedTree = true)
        assertEquals(2, lists.fetchSemanticsNodes().size, "Room and Category are two dropdowns")
        val other = w.core.workspace.value.orderedRooms.first { it.id != sofa.roomId }
        lists[0].performClick(); rule.waitForIdle()
        rule.onAllNodesWithText(other.name).onFirst().performClick(); rule.waitForIdle()
        rule.onNode(hasText(S("common.save")) and androidx.compose.ui.test.hasTestTag("item-save")).scrollToIfScrolls().performClick(); rule.waitForIdle()
        assertEquals(other.id, w.core.workspace.value.item(sofa.id)!!.roomId, "the room chosen from the list is saved")
    }

    @Test fun anEstimateOffersUseAndTypeMyOwn() {
        val w = world()
        val sofa = item(w, "Sofa")
        w.core.saveItem(sofa.copy(priceState = "estimate", unitPriceMinor = null, estLowMinor = 38000L, estHighMinor = 52000L, priceOrigin = "device_estimate", priceChecked = false))
        open(w, sofa.id)
        assertTrue(has(S("item.suggested", "low" to w.core.money(38000L), "high" to w.core.money(52000L))))
        assertTrue(has(S("item.type_own")))
        rule.onNodeWithText(S("item.use", "amount" to w.core.money(45000L))).scrollToIfScrolls().performClick(); rule.waitForIdle()
        assertTrue(rule.onAllNodes(hasText("${S("item.accepted")}: ${w.core.money(45000L)}"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty(), "a used estimate says Estimate you accepted: the amount")
        rule.onNodeWithText(S("item.i_checked")).scrollToIfScrolls().performClick(); rule.waitForIdle()
        rule.onNode(hasText(S("common.save")) and androidx.compose.ui.test.hasTestTag("item-save")).scrollToIfScrolls().performClick(); rule.waitForIdle()
        val saved = w.core.workspace.value.item(sofa.id)!!
        assertEquals(45000L, saved.unitPriceMinor)
        assertEquals("confirmed", saved.priceState)
        assertTrue(saved.priceChecked, "only I checked this price makes it checked")
    }
}
