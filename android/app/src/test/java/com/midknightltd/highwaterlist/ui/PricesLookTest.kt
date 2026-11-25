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
}
