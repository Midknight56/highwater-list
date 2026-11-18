package com.midknightltd.highwaterlist.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** A row that shows a tick box or a switch tells TalkBack what it is and whether it is on (found on the release APK). */
@RunWith(RobolectricTestRunner::class)
class ToggleRowsTest {
    @get:Rule val rule = createComposeRule()

    private fun isA(role: Role, state: ToggleableState) =
        SemanticsMatcher.expectValue(SemanticsProperties.Role, role) and SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, state)

    @Test fun exportRowsAndSwitchRowsSayTheirState() {
        rule.setContent {
            Column {
                ExportOption("Contents list (PDF)", checked = true) {}
                ExportOption("Photos (ZIP)", checked = false) {}
                PalSwitch("Cloud help", on = false, onToggle = {})
                PalSwitch("Sync", on = true, onToggle = {})
            }
        }
        rule.onNodeWithText("Contents list (PDF)").assert(isA(Role.Checkbox, ToggleableState.On))
        rule.onNodeWithText("Photos (ZIP)").assert(isA(Role.Checkbox, ToggleableState.Off))
        rule.onNodeWithText("Cloud help").assert(isA(Role.Switch, ToggleableState.Off))
        rule.onNodeWithText("Sync").assert(isA(Role.Switch, ToggleableState.On))
    }
}
