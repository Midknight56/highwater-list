package com.midknightltd.highwaterlist.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import com.midknightltd.highwaterlist.data.saveItem
import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.debug.FakeDeviceControl
import com.midknightltd.highwaterlist.logic.TestShared
import com.midknightltd.hybridkit.a11y.UnfilledSlots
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
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Kit bc8c337: no screen shows an unfilled string slot such as "{language}" (a string shown before its value was put in).
 * Opens every screen of the seeded claim, with and without the on device model, and reads every text, content
 * description and field value on it. Web: layout_gate checks every route it walks. iPhone: HW-IOS-GAPS row.
 */
@RunWith(RobolectricTestRunner::class)
class UnfilledSlotsWalkTest {
    @get:Rule val rule = createComposeRule()

    @Before fun setUp() { TestShared.install() }

    private fun world(model: Boolean): DebugWorld {
        val w = DebugWorld(
            CoroutineScope(SupervisorJob() + Dispatchers.Main),
            device = FakeDeviceControl(if (model) DeviceStatus.AVAILABLE else DeviceStatus.UNAVAILABLE),
            world = FakeWorld(deviceAvailable = model),
        )
        runBlocking { w.core.start() }
        Seed.populated(w.core)
        return w
    }

    private fun texts(): List<String> = rule.onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes().flatMap { root ->
        generateSequence(listOf(root)) { l -> l.flatMap { it.children }.ifEmpty { null } }.flatten().flatMap { n: SemanticsNode ->
            (n.config.getOrNull(SemanticsProperties.Text)?.map { it.text } ?: emptyList()) +
                (n.config.getOrNull(SemanticsProperties.ContentDescription) ?: emptyList()) +
                listOfNotNull(n.config.getOrNull(SemanticsProperties.EditableText)?.text)
        }.toList()
    }

    private fun screens(w: DebugWorld): List<Screen> {
        val room = w.core.workspace.value.orderedRooms.first()
        val item = w.core.workspace.value.items.values.first()
        val photo = w.core.workspace.value.photos.values.firstOrNull()
        val card = w.core.cards.firstOrNull()
        return MainTab.entries.map { Screen.Main(it) } + listOfNotNull(
            Screen.Tour, Screen.Setup, Screen.RoomDetail(room.id), Screen.ItemDetail(item.id), Screen.ItemDetail("new:${room.id}"),
            Screen.Prices, Screen.RoomPrices(room.id), Screen.Doubles, Screen.WhatElse(room.id), Screen.PersonalPageScreen,
            Screen.Booklet, card?.let { Screen.RuleCardDetail(it.id) }, Screen.LetterScreen, Screen.ExportScreen,
            Screen.OfferCheckScreen, Screen.GateScreen, Screen.WhatGoesUpScreen(), Screen.WhatGoesUpScreen(ask = true),
            Screen.LedgerScreen, Screen.AboutScreen, photo?.let { Screen.PhotoScreen(it.id) }, Screen.PhotoReview(room.id),
            Screen.LineScreen(room.id),
        )
    }

    private fun walk(model: Boolean): List<String> {
        val w = world(model)
        var screen by mutableStateOf<Screen>(Screen.Main(MainTab.List))
        rule.setContent { androidx.compose.runtime.key(screen) { HighwaterListApp(core = w.core, initialScreen = screen) } }
        val faults = mutableListOf<String>()
        for (s in screens(w)) {
            screen = s
            rule.waitForIdle()
            faults += UnfilledSlots.faults(texts(), "$s (model ${if (model) "on" else "off"})")
        }
        return faults
    }

    @Test fun noScreenShowsAnUnfilledSlotWithTheModel() {
        val f = walk(model = true)
        assertTrue(f.isEmpty(), f.joinToString("\n"))
    }

    @Test fun noScreenShowsAnUnfilledSlotWithoutTheModel() {
        val f = walk(model = false)
        assertTrue(f.isEmpty(), f.joinToString("\n"))
    }

    /** The walk reads what a screen shows: a planted "{language}" on a real screen is caught by name. */
    @Test fun aPlantedSlotIsCaught() {
        val w = world(model = true)
        val room = w.core.workspace.value.orderedRooms.first()
        val item = w.core.workspace.value.items.values.first { it.roomId == room.id }
        assertTrue(w.core.saveItem(item.copy(name = "Lamp {language}")))
        rule.setContent { HighwaterListApp(core = w.core, initialScreen = Screen.RoomDetail(room.id)) }
        rule.waitForIdle()
        val e = assertFailsWith<AssertionError> { UnfilledSlots.assertNone(texts(), "room") }
        assertTrue("{language}" in (e.message ?: ""), e.message)
    }
}
