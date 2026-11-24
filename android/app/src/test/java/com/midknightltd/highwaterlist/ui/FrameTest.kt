package com.midknightltd.highwaterlist.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.unit.sp
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.midknightltd.highwaterlist.logic.TestShared
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

// The frame of the 24 Nov 2026 redesign: header row 1 is Back (or the app icon and name) with the two status chips,
// each an icon and a word; the screen's large title is first in the screen; tabs are an icon over a label, the active
// one with the filled icon; list rows.
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w393dp-h851dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FrameTest {
    @get:Rule val rule = createComposeRule()

    // The board draws one chip, the sync one; the signal chip shows only when there is no signal.
    @Test fun homeHeaderHasTheNameAndOneChipWithAnIconAndTheSignalChipOnlyOffline() {
        TestShared.install()
        var online by androidx.compose.runtime.mutableStateOf(true)
        rule.setContent { TopBar(title = "Highwater List", online = online, syncWords = "Saved here", syncIcon = "check_circle", onOpenLedger = {}) }
        rule.onNodeWithText("Highwater List").assertIsDisplayed()
        rule.onNodeWithTag("icon:check_circle", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("chip:signal", useUnmergedTree = true).assertDoesNotExist()
        online = false
        rule.waitForIdle()
        rule.onNodeWithTag("icon:wifi_off", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test fun aScreenWithBackPutsItInRowOneInPlaceOfTheName() {
        TestShared.install()
        var backs = 0
        rule.setContent {
            ProvideHead {
                Column {
                    TopBar(title = "Highwater List", onOpenLedger = {})
                    ScreenFrame(title = "Ledger", onBack = { backs++ }) { Text("body") }
                }
            }
        }
        rule.onNodeWithText("Highwater List").assertDoesNotExist()
        rule.onNodeWithTag("icon:arrow_back", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithText(S("common.back")).performClick()
        assertEquals(1, backs)
        rule.onNodeWithText("Ledger").assertIsDisplayed()
    }

    @Test fun closeUsesTheCloseIcon() {
        TestShared.install()
        rule.setContent {
            ProvideHead { Column { TopBar(title = "Highwater List"); ScreenFrame(title = "Model", onClose = {}) { Text("body") } } }
        }
        rule.onNodeWithTag("icon:close", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithText(S("common.close")).assertIsDisplayed()
    }

    @Test fun tabsHaveAnIconOverTheLabelTheActiveOneFilled() {
        TestShared.install()
        rule.setContent { BottomBar(current = MainTab.List, onSelect = {}) }
        val icon = rule.onNodeWithTag("icon:list_alt-fill", useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val label = rule.onNodeWithText(MainTab.List.title, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue(icon.bottom <= label.top + 1, "icon $icon should sit over label $label")
        rule.onNodeWithTag("icon:more_horiz", useUnmergedTree = true).assertIsDisplayed()
    }

    @Config(qualifiers = "w320dp-h640dp", fontScale = 2f)
    @Test fun wrappedChipsStartAtTheContentEdge() {
        TestShared.install()
        rule.setContent { TopBar(title = "Highwater List", online = false, syncWords = "Saved here", onOpenLedger = {}, onBack = {}) }
        val density = rule.density.density
        for (tag in listOf("chip:signal", "chip:sync")) {
            val left = rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.left / density
            assertTrue(kotlin.math.abs(left - 16f) <= 1f, "$tag starts at $left dp, not at the 16 dp content edge")
        }
    }

    @Test fun anIconDrawsInk() {
        TestShared.install()
        rule.setContent { AppIcon("wifi", tint = Palette.highWater.text, size = 48.sp) }
        val img = rule.onNodeWithTag("icon:wifi").captureToImage().asAndroidBitmap()
        // Ink is a pixel in the icon's own colour; the capture has the window's background behind the icon.
        val ink = Palette.highWater.text.toArgb()
        fun near(c: Int) = listOf(android.graphics.Color::red, android.graphics.Color::green, android.graphics.Color::blue)
            .all { kotlin.math.abs(it(c) - it(ink)) < 40 }
        val inked = (0 until img.width).sumOf { x -> (0 until img.height).count { y -> near(img.getPixel(x, y)) } }
        assertTrue(inked > img.width * img.height / 20, "only $inked of ${img.width * img.height} pixels have ink")
    }

    @Test fun aListRowShowsNameValueAndChevronAndTakesTheTap() {
        TestShared.install()
        var taps = 0
        rule.setContent { ListCard { ListRow(name = "Model", value = "Ready", lead = "check_circle", onClick = { taps++ }) } }
        rule.onNodeWithText("Ready").assertIsDisplayed()
        rule.onNodeWithTag("icon:chevron_right", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithText("Model").performClick()
        assertEquals(1, taps)
    }

    @Test fun aTaskScreenPinsItsActionAndTheTabBarHides() {
        TestShared.install()
        lateinit var head: HeadState
        rule.setContent {
            ProvideHead {
                head = LocalHead.current
                ScreenFrame(title = "Send", onBack = {}, bottom = { SandbagButton(text = "Send now", onClick = {}) }) { Text("body") }
            }
        }
        rule.onNodeWithText("Send now").assertIsDisplayed()
        rule.runOnIdle { assertTrue(head.hasBottom) }
    }

    @Test fun aClosedScreenTakesItsBackAway() {
        TestShared.install()
        lateinit var head: HeadState
        var shown by androidx.compose.runtime.mutableStateOf(true)
        rule.setContent {
            ProvideHead {
                head = LocalHead.current
                if (shown) ScreenFrame(title = "Ledger", onBack = {}) { Text("body") }
            }
        }
        rule.runOnIdle { shown = false }
        rule.runOnIdle { assertNull(head.back) }
    }
}
