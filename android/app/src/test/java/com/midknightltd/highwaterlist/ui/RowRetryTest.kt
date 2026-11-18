package com.midknightltd.highwaterlist.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.midknightltd.highwaterlist.data.MemoryStore
import com.midknightltd.highwaterlist.data.makeItem
import com.midknightltd.highwaterlist.data.saveItem
import com.midknightltd.highwaterlist.data.startClaim
import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.logic.TestShared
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
import kotlin.test.assertNull

/** S4, as web: a row action that did not save shows "Not saved, retry" on that row, and the retry saves it. */
@RunWith(RobolectricTestRunner::class)
class RowRetryTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Before fun setUp() { TestShared.install() }

    @Test fun aDropThatDidNotSaveShowsNotSavedRetryAndTheRetrySavesIt() {
        val store = MemoryStore()
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main), deviceStore = store)
        runBlocking { w.core.start() }
        kotlin.test.assertTrue(runBlocking { w.core.startClaim("2026-11-01", "flood", "USD", 2, "house") })
        val room = w.core.workspace.value.orderedRooms.first()
        val p = w.core.makeItem(room.id, "Retry lamp", confirmed = false)
        kotlin.test.assertTrue(w.core.saveItem(p))
        rule.setContent { HighwaterListApp(core = w.core, initialScreen = Screen.RoomDetail(room.id)) }
        rule.waitForIdle()

        store.failWrites = true
        rule.onNodeWithText("Retry lamp", useUnmergedTree = true).performScrollTo()
        val drops = rule.onAllNodesWithText(S("common.drop"), useUnmergedTree = true)
        drops[drops.fetchSemanticsNodes().size - 1].performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("room-retry-${p.id}").performScrollTo()
        assertEquals(1, rule.onAllNodesWithTag("room-retry-${p.id}").fetchSemanticsNodes().size)

        store.failWrites = false
        rule.onNodeWithTag("room-retry-${p.id}").performScrollTo().performClick()
        rule.waitForIdle()
        assertNull(w.core.workspace.value.items[p.id])
        assertEquals(0, rule.onAllNodesWithTag("room-retry-${p.id}").fetchSemanticsNodes().size)
    }
}
