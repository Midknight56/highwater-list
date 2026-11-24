package com.midknightltd.highwaterlist.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.midknightltd.highwaterlist.logic.TestShared
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

// The board: an icon is 11 + 11 x the text size, so 22 at normal text and 33 at 200% (not 44, which wraps chips at 320).
@RunWith(RobolectricTestRunner::class)
class IconSizeTest {
    @get:Rule val rule = createComposeRule()

    private fun side(): Float {
        TestShared.install()
        rule.setContent { AppIcon("check", tint = Color.Black) }
        return rule.onNodeWithTag("icon:check", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.width / rule.density.density
    }

    @Test fun anIconIs22AtNormalText() = assertEquals(22f, side(), 0.5f)

    @Config(fontScale = 2f)
    @Test fun anIconIs33AtTheLargestText() = assertEquals(33f, side(), 0.5f)
}
