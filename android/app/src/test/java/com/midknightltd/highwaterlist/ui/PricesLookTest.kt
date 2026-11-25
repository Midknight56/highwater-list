package com.midknightltd.highwaterlist.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.midknightltd.highwaterlist.debug.DebugWorld
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertNotEquals

/**
 * The board draws "Suggest prices" as an outlined, dashed action (work that is offered, not required), not as the
 * amber main button: the main colour stays for the one step the screen needs. A pixel inside the button, left of its
 * words, is not the main colour.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w393dp-h851dp-notnight-xxhdpi")
class PricesLookTest {
    @get:Rule val rule = createComposeRule()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    @After fun tearDown() { scope.cancel() }

    @Test fun suggestPricesIsOutlinedNotTheMainFill() {
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(true)
        val world = DebugWorld(scope)
        Seed.populated(world.core)
        val room = world.core.workspace.value.orderedRooms.first().id
        val screen = mutableStateOf<Screen?>(Screen.RoomPrices(room))
        rule.setContent {
            CompositionLocalProvider(androidx.compose.material3.LocalRippleConfiguration provides null) {
                HighwaterListApp(world.core, initialScreen = screen.value)
            }
        }
        rule.waitForIdle()
        val bmp = rule.onNodeWithTag("prices-suggest").captureToImage().asAndroidBitmap()
        val inside = bmp.getPixel(bmp.width / 10, bmp.height / 2)
        assertNotEquals(Tokens.p.main.toArgb(), inside, "Suggest prices is not filled with the main colour")
    }

    // The board draws "Suggested range" in the normal secondary colour; the warning colour stays for real warnings.
    @Test fun suggestedRangeIsSecondTextNotTheWarningColour() {
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(true)
        val world = DebugWorld(scope)
        Seed.populated(world.core)
        val room = world.core.workspace.value.orderedRooms.first().id
        rule.setContent {
            CompositionLocalProvider(androidx.compose.material3.LocalRippleConfiguration provides null) {
                HighwaterListApp(world.core, initialScreen = Screen.RoomPrices(room))
            }
        }
        rule.waitForIdle()
        val node = rule.onAllNodes(androidx.compose.ui.test.hasText("Suggested range", substring = true))
        val bmp = node[0].captureToImage().asAndroidBitmap()
        val px = IntArray(bmp.width * bmp.height).also { bmp.getPixels(it, 0, bmp.width, 0, 0, bmp.width, bmp.height) }
        val second = Tokens.p.secondText.toArgb()
        val warning = Tokens.p.warningText.toArgb()
        kotlin.test.assertTrue(px.any { it == second }, "the range words use the secondary text colour")
        kotlin.test.assertTrue(px.none { it == warning }, "and not the warning colour")
    }
}
