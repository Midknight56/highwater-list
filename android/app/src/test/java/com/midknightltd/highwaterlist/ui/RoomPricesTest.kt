package com.midknightltd.highwaterlist.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * S4 "Prices" pill (spec A S4), as web S04Room.tsx:110 and iPhone S04Room.swift:117: shown when a kept row in this room
 * has no checked price; it opens S10 for this room only.
 */
@RunWith(RobolectricTestRunner::class)
class RoomPricesTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Before fun setUp() { TestShared.install() }

    private fun has(text: String) = rule.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    @Test fun pricesShowsOnlyWhereAPriceIsUncheckedAndOpensThatRoom() {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main), device = FakeDeviceControl(DeviceStatus.AVAILABLE), world = FakeWorld(deviceAvailable = true))
        runBlocking { w.core.start() }
        Seed.populated(w.core)
        val rooms = w.core.workspace.value.orderedRooms
        val living = rooms[0]
        val kitchen = rooms[1]
        rule.setContent { HighwaterListApp(core = w.core, initialScreen = Screen.Main(MainTab.List)) }
        rule.waitForIdle()
        // The kitchen's only kept row has a checked price: no pill.
        rule.onNodeWithText(kitchen.name).performClick(); rule.waitForIdle()
        assertFalse(has(S("room.prices")), "no Prices pill when every price here is checked")
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle()
        // The living room has the Smart TV estimate, not checked: the pill shows and opens S10 for this room.
        rule.onNodeWithText(living.name).performClick(); rule.waitForIdle()
        rule.onNodeWithText(S("room.prices")).performClick(); rule.waitForIdle()
        assertTrue(has(S("prices.title")), "Prices opens S10")
        assertTrue(has("Smart TV"), "S10 lists this room's unchecked rows")
        assertFalse(has("Microwave"), "S10 shows only this room")
    }
}
