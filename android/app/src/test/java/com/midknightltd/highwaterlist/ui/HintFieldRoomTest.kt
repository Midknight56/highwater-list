package com.midknightltd.highwaterlist.ui

import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.midknightltd.highwaterlist.logic.TestShared
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w320dp-h640dp", fontScale = 2f)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HintFieldRoomTest {
    @get:Rule val rule = createComposeRule()

    // At 320 dp, the box's 12 dp side insets leave 296 dp; the 8 dp text insets leave 280 dp.
    // Type.body's 24 sp line height becomes 48 dp at 2x, so three lines need 144 dp. The old
    // 48 dp minimum lets the field grow to the text height but adds no room above or below it.
    @Test fun wrappedTextHasTwelveDpAboveAndBelowInsideTheBorder() {
        TestShared.install()
        val value = "A long value that wraps across several lines in a narrow field at the largest text size"
        rule.setContent {
            androidx.compose.foundation.layout.Box(Modifier.width(320.dp)) {
                HintField(
                    label = "Long value",
                    value = value,
                    onValueChange = {},
                    placeholder = "",
                    modifier = Modifier,
                )
            }
        }

        val textNode = rule.onNodeWithText(value, useUnmergedTree = true).fetchSemanticsNode()
        val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        textNode.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
        assertTrue(layouts.single().lineCount >= 3, "Test value should wrap to at least three lines")

        // The text field's own node covers its padding too, so compare the box with the laid out text: the box must be
        // at least the text's height plus 12 dp above and 12 dp below (the text sits centred in it).
        val border = rule.onNodeWithTag("hint-field-border", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val room = (border.height - layouts.single().size.height) / rule.density.density
        assertTrue(room >= 24f, "The box has only $room dp of room around the text (needs 12 above and 12 below)")
    }
}
