package com.midknightltd.highwaterlist.ui

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithText
import com.midknightltd.highwaterlist.logic.TestShared
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals

// The chosen chip shows a check icon before its words, not a letter typed into them; screen readers still hear "selected".
@RunWith(RobolectricTestRunner::class)
class ChipCheckTest {
    @get:Rule val rule = createComposeRule()

    @Test fun theChosenChipHasACheckIconAndItsOwnWords() {
        TestShared.install()
        rule.setContent { ChoiceRow("Size", listOf("a" to "Large", "b" to "Small"), selected = "a", onSelect = {}) }
        val chosen = rule.onNodeWithText("Large", useUnmergedTree = true).fetchSemanticsNode()
        assertEquals("Large", chosen.config[SemanticsProperties.Text].joinToString())
        rule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Selected, true)).assertIsSelected()
        rule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Selected, false)).assertIsNotSelected()
        rule.onAllNodesWithTag("chip-check", useUnmergedTree = true).assertCountEquals(1)
    }
}
