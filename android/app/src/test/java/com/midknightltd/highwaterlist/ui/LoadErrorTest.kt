package com.midknightltd.highwaterlist.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.midknightltd.highwaterlist.data.FileStore
import com.midknightltd.highwaterlist.data.StoreJson
import com.midknightltd.highwaterlist.data.Workspace
import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.logic.TestShared
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * A saved list that cannot be read: the app opens on the List with "Your saved work on this device could not be read. Nothing was changed."
 * and "Try again", never the tour or setup (which would make a new empty claim), and writes nothing (lane B's
 * Signed First fix, same sentence shape).
 */
@RunWith(RobolectricTestRunner::class)
class LoadErrorTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val tmp = TemporaryFolder()

    @Before fun setUp() { TestShared.install() }

    private fun has(text: String) = rule.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    @Test fun aDamagedListShowsTheErrorAndTryAgainReadsItAgain() {
        val f = File(tmp.root, "local/workspace.json").apply { parentFile.mkdirs(); writeText("{broken") }
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main), deviceStore = FileStore(tmp.root))
        rule.setContent { HighwaterListApp(core = w.core) }
        rule.waitForIdle()
        assertTrue(has(S("err.load")), "the load error shows")
        assertTrue(has(S("common.retry")))
        assertFalse(has(S("setup.start")), "no setup: it would start a new empty list")
        assertFalse(has(S("common.skip")), "no tour")
        assertEquals("{broken", f.readText(), "nothing was written")
        // Try again while the file is still damaged: still the error, still nothing written.
        rule.onNodeWithText(S("common.retry")).performClick(); rule.waitForIdle()
        assertTrue(has(S("err.load")))
        assertEquals("{broken", f.readText())
        // The file is readable again: Try again loads it and the error goes.
        f.writeText(StoreJson.encodeToString(Workspace.serializer(), Workspace(tourDone = true)))
        rule.onNodeWithText(S("common.retry")).performClick(); rule.waitForIdle()
        assertFalse(has(S("err.load")))
    }
}
