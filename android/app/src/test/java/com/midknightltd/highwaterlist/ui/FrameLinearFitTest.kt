package com.midknightltd.highwaterlist.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.midknightltd.highwaterlist.logic.TestShared
import kotlin.test.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

// Real text measuring: without it Robolectric reports word splits no phone shows.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w320dp-h640dp", fontScale = 2f)
class FrameLinearFitTest {
    @get:Rule val rule = createComposeRule()

    @Before fun setUp() {
        TestShared.install()
        LinearFont.on(2f)
    }

    @After fun tearDown() { LinearFont.off() }

    @Test fun appNameAndListRowDoNotCutOrSplitAt320Dp() {
        // At 320 dp, TopBar has 288 dp inside its edge padding. AppMark (28 dp) and its 8 dp gap leave 252 dp for
        // the title; status chips share that row and wrap when the combined items do not fit. Type.bodyBold is 17 sp,
        // or 34 sp at 2x: this title is about 345 dp wide there, but about 242 dp at TopBar's 0.7 floor.
        // ListCard's border is drawn inside its 320 dp bounds; ListRow's 32 dp edge padding leaves 288 dp. Its 18 sp
        // override becomes 36 sp at 2x: this word is about 420 dp wide (so old code splits it), but about 210 dp at the 0.5 floor.
        val title = "Shift Pay Notes Today"
        val rowName = "Counterrevolutionaries"
        rule.setContent {
            Column(Modifier.width(320.dp)) {
                TopBar(title = title, syncWords = "Saved here", onOpenLedger = {})
                ListCard { ListRow(name = rowName) }
            }
        }

        val titleLayout = layout(title)
        val rowLayout = layout(rowName)
        val text = rowLayout.layoutInput.text.text
        val splitWord = (0 until rowLayout.lineCount - 1).any { line ->
            val end = rowLayout.getLineEnd(line, visibleEnd = false)
            end in 1 until text.length && !text[end - 1].isWhitespace() && !text[end].isWhitespace()
        }
        val errors = buildList {
            if (titleLayout.isLineEllipsized(0)) add("TopBar title ends in an ellipsis")
            if (splitWord) add("ListRow name splits a word across lines")
        }
        assertTrue(errors.isEmpty(), errors.joinToString())
    }

    private fun layout(text: String): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        rule.onNodeWithText(text, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(results)) }
        return results.single()
    }
}
