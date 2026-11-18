package com.midknightltd.highwaterlist.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
import org.robolectric.shadows.ShadowLooper
import kotlin.test.assertEquals

/** One press loads the walkthrough booklet from the app itself, with no file to fetch, as on web. */
@RunWith(RobolectricTestRunner::class)
class WalkthroughBookletTest {
    @get:Rule val rule = createComposeRule()

    @Before fun setUp() = TestShared.install()

    @Test fun oneTapLoadsTheWalkthroughBookletPages() {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main))
        runBlocking { w.core.start() }
        Seed.populated(w.core)
        rule.setContent { HighwaterListApp(core = w.core, initialScreen = Screen.Booklet) }
        rule.waitForIdle()
        rule.onNodeWithTag("booklet-walkthrough", useUnmergedTree = true).performScrollTo().performClick()
        rule.waitUntil(10_000) {
            ShadowLooper.idleMainLooper()
            rule.onAllNodesWithTag("booklet-build", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(3, (1..6).count { rule.onAllNodesWithTag("page-$it", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() })
    }
}
