package com.midknightltd.highwaterlist.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.unit.dp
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
import kotlin.test.assertTrue

/**
 * The board's Item (24 Nov 2026): Quantity is a stepper of two square buttons with the remove and add icons (no "-" or
 * "+" letters), and Quantity and Room share a row at 390; at 320 with the text doubled, Room goes under Quantity.
 */
@RunWith(RobolectricTestRunner::class)
class ItemQtyRowTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    @Before fun setUp() { TestShared.install() }

    private fun open() {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main), device = FakeDeviceControl(DeviceStatus.AVAILABLE), world = FakeWorld(deviceAvailable = true))
        runBlocking { w.core.start() }
        Seed.populated(w.core)
        val item = w.core.workspace.value.items.values.first()
        rule.setContent { HighwaterListApp(w.core, initialScreen = Screen.ItemDetail(item.id)) }
        rule.waitForIdle()
    }

    @Test @Config(qualifiers = "w390dp-h844dp")
    fun theStepperIsSquareIconButtonsAndQuantityAndRoomShareARowAt390() {
        open()
        assertEquals(0, rule.onAllNodesWithText("-").fetchSemanticsNodes().size, "no minus letter")
        assertEquals(0, rule.onAllNodesWithText("+").fetchSemanticsNodes().size, "no plus letter")
        val minus = rule.onNodeWithTag("qty-minus").getUnclippedBoundsInRoot()
        assertEquals((minus.right - minus.left).value, (minus.bottom - minus.top).value, 0.5f, "the stepper buttons are square")
        assertTrue(minus.right - minus.left >= 48.dp, "and at the touch size")
        val qty = rule.onNodeWithTag("item-qty").getUnclippedBoundsInRoot()
        val room = rule.onNodeWithTag("item-room").getUnclippedBoundsInRoot()
        assertTrue(room.left >= qty.right, "Room is beside Quantity at 390 (room ${room.left} to ${room.top}, qty ends ${qty.right})")
        assertTrue(kotlin.math.abs((room.top - qty.top).value) < 2f, "on one row")
    }

    @Test @Config(qualifiers = "w320dp-h2300dp", fontScale = 2f)
    fun roomGoesUnderQuantityAt320WithDoubledText() {
        open()
        val qty = rule.onNodeWithTag("item-qty").getUnclippedBoundsInRoot()
        val room = rule.onNodeWithTag("item-room").getUnclippedBoundsInRoot()
        assertTrue(room.top >= qty.bottom, "Room is under Quantity at large text")
    }
}
