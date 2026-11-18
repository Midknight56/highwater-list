package com.midknightltd.highwaterlist.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.midknightltd.highwaterlist.data.makeItem
import com.midknightltd.highwaterlist.data.saveItem
import com.midknightltd.highwaterlist.data.startClaim
import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.logic.TestShared
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals

/** R27 on screen: a conflict opens the sheet with the web words; "Use account version" takes the account copy. */
@RunWith(RobolectricTestRunner::class)
class ConflictSheetTest {
    @get:Rule val rule = createComposeRule()

    @Before fun setUp() { TestShared.install() }

    @Test fun r27TheConflictSheetShowsAndUseAccountVersionTakesTheAccountCopy() {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main), online = true, signedIn = true)
        val id = runBlocking {
            w.core.start()
            w.core.startClaim("2026-11-10", "hurricane", "USD", 2, "house")
            val kettle = w.core.makeItem(w.core.rooms.first().id, "Kettle", confirmed = false)
            w.core.saveItem(kettle)
            w.core.syncNow()
            val path = w.account.written.keys.single { it.endsWith("/items/${kettle.id}") }
            val synced = w.account.written.getValue(path)
            val rev = synced.getValue("revision").jsonPrimitive.int
            w.account.written[path] = JsonObject(synced + mapOf("name" to JsonPrimitive("Kettle (other phone)"), "revision" to JsonPrimitive(rev + 1), "updated_at" to JsonPrimitive("2026-11-18T10:00:00.000Z")))
            w.core.saveItem(w.core.workspace.value.items.getValue(kettle.id).copy(name = "Kettle (this phone)"))
            w.core.syncNow()
            kettle.id
        }
        rule.setContent { HighwaterListApp(core = w.core) }
        rule.waitForIdle()
        rule.onNodeWithTag("conflict-sheet", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithText(S("conflict.line").uppercase(), useUnmergedTree = true) // SectionTitle shows its words in capitals.assertIsDisplayed()
        rule.onNodeWithText("Kettle (this phone)", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("conflict-theirs", useUnmergedTree = true).performClick()
        rule.waitUntil(10_000) { w.core.conflicts.value.isEmpty() }
        rule.waitForIdle()
        assertEquals("Kettle (other phone)", w.core.workspace.value.items.getValue(id).name)
        assertEquals(0, rule.onAllNodes(androidx.compose.ui.test.hasTestTag("conflict-sheet"), useUnmergedTree = true).fetchSemanticsNodes().size)
    }
}
