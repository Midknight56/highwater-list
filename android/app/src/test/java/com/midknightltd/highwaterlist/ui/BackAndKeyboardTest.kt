package com.midknightltd.highwaterlist.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.midknightltd.highwaterlist.data.Consent
import com.midknightltd.highwaterlist.data.tryCloud
import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.debug.FakeDeviceControl
import com.midknightltd.highwaterlist.logic.TestShared
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.gate.DeviceStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The system Back goes back one screen, as the on screen back button does; only Back on the List closes the app.
 * The What goes up sheet closes the keyboard, so Send and Not now are never under it, and Back on the sheet is Not now.
 */
// A real phone size (Pixel 4a): Robolectric's default 320x470 is smaller than any phone in the table, and the
// two-row header of the 24 Nov 2026 redesign left no room there for the room's rows.
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w393dp-h851dp")
class BackAndKeyboardTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Before fun setUp() { TestShared.install() }

    private fun world(cloud: Boolean = false): DebugWorld {
        val w = DebugWorld(
            CoroutineScope(SupervisorJob() + Dispatchers.Main),
            device = FakeDeviceControl(DeviceStatus.AVAILABLE),
            world = FakeWorld(deviceAvailable = true),
        )
        runBlocking { w.core.start() }
        Seed.populated(w.core)
        if (cloud) w.core.savePrivate { it.copy(consent = Consent(cloudHelpOn = true, adult = "yes", currentCountry = "US", updatedAt = "x")) }
        return w
    }

    private fun systemBack() {
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    private fun tabs() = rule.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).fetchSemanticsNodes().size

    private fun sheetOpen() = rule.onAllNodes(hasTestTag("up-send"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() ||
        rule.onAllNodes(hasTestTag("up-sheet"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    @Test fun systemBackOnARoomGoesToTheListAndOnlyTheListCloses() {
        val w = world()
        val room = w.core.workspace.value.orderedRooms.first()
        rule.setContent { HighwaterListApp(core = w.core, initialScreen = Screen.Main(MainTab.List)) }
        rule.waitForIdle()
        assertEquals(4, tabs())
        // List, a room, its Type screen, Done, then the system Back: the steps of the emulator report.
        rule.onNodeWithText(room.name).performClick(); rule.waitForIdle()
        rule.onNodeWithText(S("room.type")).assertExists("the room screen is open")
        rule.onNodeWithText(S("room.type")).performClick(); rule.waitForIdle()
        rule.onNodeWithTag("line-text", useUnmergedTree = true)
        rule.onNodeWithText(S("common.done")).performClick(); rule.waitForIdle()
        rule.onNodeWithText(S("room.type")) // back on the room
        systemBack()
        assertFalse(rule.activity.isFinishing, "Back on a room must not close the app")
        assertEquals(4, tabs(), "Back on a room shows the List")
        // A screen opened from a tab goes back to that tab; Back on the List hands Back to the system (the app closes).
        systemBack()
        assertTrue(rule.activity.isFinishing, "Back on the List closes the app, as on any Android app")
    }

    @Test fun systemBackOnAnotherTabGoesToTheList() {
        val w = world()
        rule.setContent { HighwaterListApp(core = w.core, initialScreen = Screen.Main(MainTab.More)) }
        rule.waitForIdle()
        systemBack()
        assertFalse(rule.activity.isFinishing, "Back on More must go to the List first")
        assertEquals(4, tabs())
        rule.onNodeWithText(w.core.workspace.value.orderedRooms.first().name).assertExists("the List shows its rooms")
    }

    @Test fun theUpSheetClosesTheKeyboardAndBackOnItIsNotNow() {
        val w = world(cloud = true)
        val room = w.core.workspace.value.orderedRooms.first()
        rule.setContent { HighwaterListApp(core = w.core, initialScreen = Screen.LineScreen(room.id)) }
        rule.waitForIdle()
        val field = hasSetTextAction() and hasAnyAncestor(hasTestTag("line-text"))
        rule.onNode(field, useUnmergedTree = true).performClick(); rule.waitForIdle()
        rule.onNode(field, useUnmergedTree = true).assertIsFocused()
        rule.waitUntil(5_000) { w.core.config.freshThisSession }
        w.scope.launch { w.core.tryCloud("Name three things people keep in a kitchen.") }
        rule.waitUntil(5_000) { sheetOpen() }
        // Back on the sheet answers Not now: the sheet goes, the screen stays, the app stays open.
        systemBack()
        rule.waitUntil(5_000) { !sheetOpen() }
        assertFalse(rule.activity.isFinishing)
        // The sheet took the focus away, so the keyboard closed and stays closed.
        rule.onNode(field, useUnmergedTree = true).assertIsNotFocused()
    }
}
