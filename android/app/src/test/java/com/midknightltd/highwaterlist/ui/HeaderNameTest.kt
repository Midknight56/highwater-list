package com.midknightltd.highwaterlist.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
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

// The two-row header of the 24 Nov 2026 redesign: on the smallest phone (320 dp) at the largest text (200%), the app
// name stays on one line, and the two chips wrap to row 2 under it.
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w320dp-h640dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HeaderNameTest {
    @get:Rule val rule = createComposeRule()

    private fun lines(fontScale: Float): Int {
        TestShared.install()
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main))
        runBlocking { w.core.start() }
        Seed.populated(w.core)
        rule.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, fontScale)) {
                HighwaterListApp(core = w.core, initialScreen = Screen.Main(MainTab.List))
            }
        }
        rule.waitForIdle()
        val node = rule.onNodeWithText("Highwater List", useUnmergedTree = true).fetchSemanticsNode()
        val out = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(out)
        CaptureKit.save(rule, "header-320-font${(fontScale * 100).toInt()}")
        // The header and the tabs fit. Room names that break in the List rows at 320 dp and 200% belong to the
        // List screen's own pass (the phone table's smallest phone is 360 dp), so they are left out here.
        assertEquals(emptyList<String>(), problemsFree().filterNot { it.startsWith("word split") }, "the 320 dp header and tabs fit")
        return out.single().lineCount
    }

    private fun problemsFree() = CaptureKit.layoutProblems(rule, 320, rule.density.density)

    @Test fun theNameIsOneLineAt320AtTheLargestText() = assertEquals(1, lines(2.0f), "Highwater List on one line at 200%")

    @Test fun theNameIsOneLineAt320AtNormalText() = assertEquals(1, lines(1.0f), "Highwater List on one line at 100%")
}
