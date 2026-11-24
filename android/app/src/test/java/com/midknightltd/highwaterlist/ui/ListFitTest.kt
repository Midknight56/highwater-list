package com.midknightltd.highwaterlist.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.logic.TestShared
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals

// The List on the smallest phone (320 dp) at the largest text (200%): the summary card grows with its text (nothing
// cut under its bottom edge), and the room rows keep each name whole.
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w320dp-h640dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ListFitTest {
    @get:Rule val rule = createComposeRule()

    private fun open() {
        TestShared.install()
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main))
        runBlocking { w.core.start() }
        Seed.populated(w.core)
        rule.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, 2f)) {
                HighwaterListApp(core = w.core, initialScreen = Screen.Main(MainTab.List))
            }
        }
        rule.waitForIdle()
    }

    private fun whole(n: SemanticsNode) = Rect(n.positionInRoot, Size(n.size.width.toFloat(), n.size.height.toFloat()))

    @Test fun theSummaryCardShowsAllItsText() {
        open()
        val card = rule.onNodeWithTag("list-hero", useUnmergedTree = true).fetchSemanticsNode()
        val box = whole(card)
        fun texts(n: SemanticsNode): List<SemanticsNode> =
            (if (n.config.getOrNull(SemanticsProperties.Text) != null) listOf(n) else emptyList()) + n.children.flatMap { texts(it) }
        // A line is cut when it lies past the card's edge, or when its box is shorter than its laid out text (a fixed
        // height squeezes the last lines to nothing).
        fun squeezed(n: SemanticsNode): Boolean {
            val out = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            n.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult)?.action?.invoke(out)
            return out.any { it.multiParagraph.height > n.size.height + 0.5f || it.multiParagraph.height > it.size.height + 0.5f }
        }
        val cut = texts(card).filter { val r = whole(it); r.top < box.top - 0.5f || r.bottom > box.bottom + 0.5f || squeezed(it) }
            .map { it.config[SemanticsProperties.Text].joinToString() }
        // Two lines drawn over each other hide both.
        val all = texts(card)
        val covered = all.indices.flatMap { i -> (i + 1 until all.size).filter { j -> whole(all[i]).intersect(whole(all[j])).let { it.width > 0.5f && it.height > 0.5f } }
            .map { j -> "${all[i].config[SemanticsProperties.Text].joinToString()} over ${all[j].config[SemanticsProperties.Text].joinToString()}" } }
        CaptureKit.save(rule, "list-320-font200")
        assertEquals(emptyList<String>(), cut + covered, "every line of the summary card is inside the card, none over another")
    }

    @Test fun theListFits320AtTheLargestText() {
        open()
        assertEquals(emptyList<String>(), CaptureKit.layoutProblems(rule, 320, rule.density.density), "the List fits 320 dp at 200%")
    }
}
