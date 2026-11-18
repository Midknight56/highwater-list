package com.midknightltd.highwaterlist.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.midknightltd.highwaterlist.data.deleteAllData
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

/**
 * After Delete my data the app starts over at the tour, as web does (account.ts reloads the page). The 18 Nov emulator
 * walk: Android stayed on More with an empty list.
 */
@RunWith(RobolectricTestRunner::class)
class AfterDeleteTest {
    @get:Rule val rule = createComposeRule()

    @Before fun setUp() { TestShared.install() }

    @Test fun afterTheDeleteTheTourShows() {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main))
        runBlocking { w.core.start() }
        Seed.populated(w.core)
        rule.setContent { HighwaterListApp(core = w.core, initialScreen = Screen.Main(MainTab.More)) }
        rule.waitForIdle()
        rule.runOnIdle { w.core.deleteAllData() }
        rule.waitForIdle()
        rule.onNodeWithText(S("tour.1.title")).assertExists("the tour shows after the delete, as on web")
    }
}
