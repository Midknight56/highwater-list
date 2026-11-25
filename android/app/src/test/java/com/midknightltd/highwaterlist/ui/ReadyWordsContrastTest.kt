package com.midknightltd.highwaterlist.ui

import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import com.midknightltd.highwaterlist.data.makeItem
import com.midknightltd.highwaterlist.data.ready
import com.midknightltd.highwaterlist.data.saveItem
import com.midknightltd.highwaterlist.data.startClaim
import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.logic.TestShared
import com.midknightltd.hybridkit.a11y.Contrast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertTrue

/**
 * "Ready to send" reads on its light card: the words stand 4.5 to 1 or more on the card (they were drawn in the good
 * chip's fill colour, near white on white, and "File ready" the same way).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReadyWordsContrastTest {
    @get:Rule val rule = createComposeRule()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    @Before fun setUp() = TestShared.install()
    @After fun tearDown() = scope.cancel()

    private fun colour(words: String): Int {
        val node = rule.onNodeWithText(words, useUnmergedTree = true).fetchSemanticsNode()
        val layouts = mutableListOf<TextLayoutResult>()
        node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
        return layouts.first().layoutInput.style.color.toArgb()
    }

    @Test fun readyToSendReadsOnItsCard() {
        val w = DebugWorld(scope)
        runBlocking { w.core.start() }
        w.core.startClaim("2026-11-10", "hurricane", "USD", 2, "house")
        val tv = w.core.makeItem(w.core.workspace.value.orderedRooms.first().id, "55 inch tv", confirmed = false)
        w.core.saveItem(tv)
        w.core.saveItem(w.core.workspace.value.items.getValue(tv.id).copy(confirmed = true, damageState = "destroyed", qty = 1,
            unitPriceMinor = 40_000, priceState = "confirmed", priceChecked = true, ageYears = 3, condition = "good",
            photoIds = listOf("photo-1")))
        assertTrue(w.core.ready.ready, "the list is ready to send: ${w.core.ready}")
        rule.setContent { HighwaterListApp(core = w.core, initialScreen = Screen.Main(MainTab.Send)) }
        rule.waitForIdle()
        val ink = colour(S("send.ready"))
        // The ready card is a raised card.
        val ratio = Contrast.ratio(ink, Tokens.p.raised.toArgb())
        assertTrue(!Tokens.p.dark, "the light palette is under test")
        assertTrue(ratio >= 4.5, "Ready to send is ${"%.2f".format(ratio)} to 1 on its card")
    }

    @Test fun fileReadyReadsOnItsCard() {
        com.tom_roush.pdfbox.android.PDFBoxResourceLoader.init(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        val w = DebugWorld(scope)
        runBlocking { w.core.start() }
        Seed.populated(w.core)
        rule.setContent {
            androidx.compose.runtime.CompositionLocalProvider(
                LocalShareHook provides { },
                LocalShareUri provides { ctx, f -> android.net.Uri.parse("content://${ctx.packageName}.camera/export/${f.name}") },
            ) { HighwaterListApp(core = w.core, initialScreen = Screen.ExportScreen) }
        }
        rule.waitForIdle()
        rule.onNodeWithTag("export-make", useUnmergedTree = true).performClick()
        rule.waitUntil(10_000) { rule.onAllNodes(hasTestTag("export-done"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
        val ratio = Contrast.ratio(colour(S("export.ready")), Tokens.p.surface.toArgb())
        assertTrue(ratio >= 4.5, "File ready is ${"%.2f".format(ratio)} to 1 on its card")
    }
}
