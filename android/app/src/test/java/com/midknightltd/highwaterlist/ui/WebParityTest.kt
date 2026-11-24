package com.midknightltd.highwaterlist.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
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
 * Two places where Android must do what web does (docs/JUDGES.md steps 5 and 7):
 * the tab bar shows on every screen web shows it on (web App.tsx FULL set: only tour, setup, photo capture, item and
 * photo hide it), and Keep on the Type screen asks "What happened to these items?" first (web S06Line.tsx keep()).
 */
@RunWith(RobolectricTestRunner::class)
class WebParityTest {
    @get:Rule val rule = createComposeRule()

    @Before fun setUp() { TestShared.install() }

    private fun world(model: Boolean = true): DebugWorld {
        val w = DebugWorld(
            CoroutineScope(SupervisorJob() + Dispatchers.Main),
            device = FakeDeviceControl(if (model) DeviceStatus.AVAILABLE else DeviceStatus.UNAVAILABLE),
            world = FakeWorld(deviceAvailable = model),
        )
        runBlocking { w.core.start() }
        Seed.populated(w.core)
        return w
    }

    private fun tabs() = rule.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).fetchSemanticsNodes().size

    @Test fun theTabBarShowsWhereWebShowsIt() {
        val w = world()
        val room = w.core.workspace.value.orderedRooms.first()
        val item = w.core.workspace.value.items.values.first { it.confirmed }
        val wanted = mapOf(
            Screen.RoomDetail(room.id) to 4, Screen.LineScreen(room.id) to 4, Screen.WhatElse(room.id) to 4,
            Screen.Prices to 4, Screen.Booklet to 4, Screen.ExportScreen to 0, Screen.LedgerScreen to 4, Screen.AboutScreen to 4,
            Screen.ItemDetail(item.id) to 0, Screen.PhotoReview(room.id) to 0,
        )
        var screen by androidx.compose.runtime.mutableStateOf<Screen>(Screen.Main(MainTab.List))
        rule.setContent { androidx.compose.runtime.key(screen) { HighwaterListApp(core = w.core, initialScreen = screen) } }
        val wrong = mutableListOf<String>()
        for ((s, n) in wanted) {
            screen = s
            rule.waitForIdle()
            if (tabs() != n) wrong += "$s: ${tabs()} tabs, web has $n"
        }
        assertTrue(wrong.isEmpty(), wrong.joinToString("\n"))
    }

    @Test fun policyIsOneTapFromARoom() {
        val w = world()
        val room = w.core.workspace.value.orderedRooms.first()
        rule.setContent { HighwaterListApp(core = w.core, initialScreen = Screen.RoomDetail(room.id)) }
        rule.waitForIdle()
        rule.onNode(hasText(MainTab.Policy.title) and hasAnyAncestor(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)), useUnmergedTree = true)
            .performClick()
        rule.waitForIdle()
        rule.onNodeWithText(S("policy.stays")).assertExists("the Policy tab opened from the room screen")
    }

    @Test fun keepOnTheTypeScreenAsksWhatHappenedFirst() {
        val w = world(model = false)
        val room = w.core.workspace.value.orderedRooms.first()
        rule.setContent { HighwaterListApp(core = w.core, initialScreen = Screen.LineScreen(room.id)) }
        rule.waitForIdle()
        rule.onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag("line-text")), useUnmergedTree = true).performTextInput("55 inch tv")
        rule.onNodeWithTag("line-add", useUnmergedTree = true).performScrollTo().performClick()
        rule.waitUntil(5_000) { rule.onAllNodes(hasText(S("common.keep"))).fetchSemanticsNodes().isNotEmpty() }
        val before = w.core.workspace.value.items.values.filter { it.confirmed }.map { it.id }.toSet()

        rule.onAllNodes(hasText(S("common.keep")))[0].performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText(S("photo.what_happened"), ignoreCase = true).assertExists("Keep asks what happened, as web does")
        assertEquals(before, w.core.workspace.value.items.values.filter { it.confirmed }.map { it.id }.toSet(), "nothing is kept before the answer")

        rule.onNodeWithText(S("damage_state.destroyed")).performScrollTo().performClick()
        rule.waitForIdle()
        val kept = w.core.workspace.value.items.values.filter { it.confirmed && it.id !in before }
        assertEquals(1, kept.size)
        assertEquals("destroyed", kept.single().damageState, "the answer is the kept row's damage")
    }
}
