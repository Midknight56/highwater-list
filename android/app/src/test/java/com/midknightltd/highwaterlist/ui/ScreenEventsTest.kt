package com.midknightltd.highwaterlist.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.midknightltd.highwaterlist.data.makeItem
import com.midknightltd.highwaterlist.data.offerCheckSummary
import com.midknightltd.highwaterlist.data.pairs
import com.midknightltd.highwaterlist.data.saveItem
import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.debug.FakeDeviceControl
import com.midknightltd.highwaterlist.logic.TestShared
import com.midknightltd.hybridkit.gate.DeviceStatus
import com.midknightltd.hybridkit.telemetry.LoggedEvent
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

/** The screens log web's events with web's values: tour, doubles, offer check, the model screen and item edit. */
@RunWith(RobolectricTestRunner::class)
class ScreenEventsTest {
    @get:Rule val rule = createComposeRule()

    @Before fun setUp() = TestShared.install()

    private fun world(device: DeviceStatus = DeviceStatus.UNAVAILABLE, populated: Boolean = true): DebugWorld {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main), device = FakeDeviceControl(device))
        runBlocking { w.core.start() }
        if (populated) Seed.populated(w.core)
        return w
    }

    private fun show(w: DebugWorld, screen: Screen) {
        rule.setContent { HighwaterListApp(core = w.core, initialScreen = screen) }
        rule.waitForIdle()
    }

    private fun event(w: DebugWorld, name: String): LoggedEvent {
        rule.waitUntil(5_000) { w.core.telemetry.events.value.any { it.name == name } }
        return w.core.telemetry.events.value.last { it.name == name }
    }

    private fun tapText(words: String) {
        rule.onNodeWithText(words, useUnmergedTree = true).scrollToIfScrolls().performClick()
        rule.waitForIdle()
    }

    @Test fun tourLogsStartAndASkippedEnd() {
        val w = world(populated = false)
        show(w, Screen.Tour)
        assertEquals(mapOf<String, Any>("skipped" to "0"), event(w, "tour_start").params)
        rule.onNodeWithText(S("common.skip"), useUnmergedTree = true).performClick()
        rule.waitForIdle()
        assertEquals(mapOf<String, Any>("skipped" to "1"), event(w, "tour_end").params)
    }

    @Test fun doublesLogStartAndEndWithTheMergeCount() {
        val w = world()
        val room = w.core.workspace.value.orderedRooms.first().id
        w.core.saveItem(w.core.makeItem(room, "Chair").copy(damageState = "damaged"))
        w.core.saveItem(w.core.makeItem(room, "chairs").copy(damageState = "damaged"))
        val start = w.core.pairs.size
        show(w, Screen.Doubles)
        assertEquals(mapOf<String, Any>("pairs" to start, "merged" to 0), event(w, "doubles_start").params)
        repeat(start) { tapText(S("doubles.same")) }
        assertEquals(mapOf<String, Any>("pairs" to start, "merged" to start), event(w, "doubles_end").params)
    }

    @Test fun offerCheckLogsItsStart() {
        val w = world()
        show(w, Screen.OfferCheckScreen)
        val e = event(w, "offer_check_start")
        assertEquals(w.core.offerCheckSummary.rows.size, e.params["rows_with_paid"])
        assertEquals(if (w.core.offerCheckSummary.flat) "1" else "0", e.params["flat_flag"])
    }

    @Test fun modelScreenLogsItsStateAndTheGet() {
        val w = world(device = DeviceStatus.DOWNLOADABLE)
        show(w, Screen.GateScreen)
        rule.waitUntil(5_000) { w.core.telemetry.events.value.any { it.name == "model_state" && it.params["state"] == "downloadable" } }
        tapText(S("gate.get"))
        assertEquals(mapOf<String, Any>("platform" to "android", "ok" to "1"), event(w, "model_get_end").params)
        rule.waitUntil(5_000) { w.core.telemetry.events.value.any { it.name == "model_state" && it.params["state"] == "available" } }
    }

    @Test fun savingAnItemLogsItemEdit() {
        val w = world()
        val item = w.core.workspace.value.confirmedItems.first()
        show(w, Screen.ItemDetail(item.id))
        rule.onNodeWithTag("item-save", useUnmergedTree = true).scrollToIfScrolls().performClick()
        rule.waitForIdle()
        assertEquals(mapOf<String, Any>("made_by" to item.madeBy), event(w, "item_edit").params)
    }
}
