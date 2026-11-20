package com.midknightltd.highwaterlist.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.logic.TestShared
import com.midknightltd.hybridkit.base.GoogleToken
import kotlinx.coroutines.CompletableDeferred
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
 * Link Google survives the screen being made again (an activity restart while the Google picker is up): the app stays
 * on More with the account open, and the answer that comes back after the restart is still shown. Before, the call ran
 * in the screen's own scope and the More tab, the open card and the answer were plain remember: all lost.
 */
@RunWith(RobolectricTestRunner::class)
class LinkRestartTest {
    @get:Rule val rule = createComposeRule()

    @Before fun setUp() = TestShared.install()

    @Test fun theAnswerLandsAfterARestartOnTheSameScreen() {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main), signedIn = true)
        runBlocking { w.core.start() }
        Seed.populated(w.core)
        w.account.linkAnswer = com.midknightltd.highwaterlist.data.LinkOut.Linked
        val answer = CompletableDeferred<GoogleToken>()
        val restorer = StateRestorationTester(rule)
        restorer.setContent {
            CompositionLocalProvider(LocalGoogleToken provides { _ -> answer.await() }) { HighwaterListApp(core = w.core) }
        }
        rule.waitForIdle()
        rule.onAllNodesWithText(S("tab.more"), useUnmergedTree = true).onFirst().performClick()
        tap("more-account")
        tap("more-link-google")

        restorer.emulateSavedInstanceStateRestore()
        answer.complete(GoogleToken.Cancelled("TYPE_USER_CANCELED:16"))
        rule.waitForIdle()

        rule.onNodeWithTag("more-screen", useUnmergedTree = true).assertExists()
        rule.onNodeWithTag("more-link-cancelled", useUnmergedTree = true).performScrollTo().assertTextEquals(S("more.link_cancelled"))
    }

    private fun tap(tag: String) {
        rule.onNodeWithTag(tag, useUnmergedTree = true).performScrollTo().performClick()
        rule.waitForIdle()
    }
}
