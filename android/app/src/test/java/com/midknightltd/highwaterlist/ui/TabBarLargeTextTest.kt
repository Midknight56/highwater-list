package com.midknightltd.highwaterlist.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import com.midknightltd.highwaterlist.logic.TestShared
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w320dp-h640dp-xxhdpi")
class TabBarLargeTextTest {
    @get:Rule val rule = createComposeRule()

    @Test
    @Config(fontScale = 2f)
    fun fourTabsSitInTwoRowsOfTwoWithFullSizeUnbrokenLabels() {
        // At 320 dp, two 16 dp edges and a 12 dp gap leave 138 dp per tab, two tabs in a row.
        // The 14 sp label draws at 28 dp with linear 2x text. The old cap draws it at 15.4 dp.
        TestShared.install()
        LinearFont.on(2f)
        try {
            rule.setContent { BottomBar(current = MainTab.List, onSelect = {}) }
            assertRows(listOf(listOf(MainTab.List, MainTab.Policy), listOf(MainTab.Send, MainTab.More)))
            for (tab in MainTab.entries) {
                val results = mutableListOf<TextLayoutResult>()
                rule.onNodeWithText(tab.title, useUnmergedTree = true)
                    .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(results)) }
                val layout = results.single()
                val density = layout.layoutInput.density
                val drawnDp = with(density) { layout.layoutInput.style.fontSize.toPx() } / density.density
                assertEquals(2f, density.fontScale, tab.title)
                assertEquals(28f, drawnDp, 0.1f, "${tab.title} font size in dp")
                assertEquals(1, layout.lineCount, "${tab.title} should fit on one line")
                assertFalse(layout.hasVisualOverflow, "${tab.title} should fit without clipping")
                assertEquals(tab.title.length, layout.getLineEnd(0, visibleEnd = true), tab.title)
            }
        } finally {
            LinearFont.off()
        }
    }

    @Test
    fun shellTabsStaySideBySideAtNormalTextSize() {
        TestShared.install()
        rule.setContent { BottomBar(current = MainTab.List, onSelect = {}) }
        assertRows(listOf(MainTab.entries.toList()))
    }

    private fun assertRows(rows: List<List<MainTab>>) {
        val placed = rows.map { row -> row.map { rule.onNode(hasText(it.title) and hasClickAction()).fetchSemanticsNode().boundsInRoot } }
        for ((index, row) in placed.withIndex()) {
            for (tab in row) assertEquals(row.first().top, tab.top, "row ${index + 1}: its tabs share the row")
            for ((left, right) in row.zipWithNext()) assertTrue(left.right < right.left, "row ${index + 1}: tabs in reading order")
        }
        for ((above, below) in placed.zipWithNext()) assertTrue(below.first().top >= above.first().bottom, "the second row sits under the first")
    }
}
