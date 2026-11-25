package com.midknightltd.highwaterlist.ui

import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.logic.TestShared
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * The receipt pictures: the five screens of the design board (List, Room, Item, Prices, Export), light and dark, at
 * 390 and at 320 with a true 200% text, named like the board frames (<n>-<screen>--<mode>.png) so a frame and the app
 * sit side by side. The 200% pictures are tall, so the whole screen shows. Pictures go to build/captures/board.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
class BoardPicturesTest(private val mode: String, private val w: Int, private val h: Int, private val font: Float, private val night: Boolean) {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun modes(): List<Array<Any>> = listOf(
            arrayOf("390-light", 390, 844, 1f, false),
            arrayOf("390-dark", 390, 844, 1f, true),
            arrayOf("320x200-light", 320, 2300, 2f, false),
            arrayOf("320x200-dark", 320, 2300, 2f, true),
        )
    }

    @get:Rule val rule = createComposeRule()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    @Before fun setUp() {
        TestShared.install()
        RuntimeEnvironment.setQualifiers("w${w}dp-h${h}dp-${if (night) "night" else "notnight"}-xxhdpi")
        RuntimeEnvironment.setFontScale(font)
        LinearFont.on(font)
    }

    @After fun tearDown() { LinearFont.off(); scope.cancel() }

    @Test fun boardScreens() {
        // As on a phone: touch mode, so no tab draws a focus mark (Robolectric starts in keyboard mode).
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(true)
        val world = DebugWorld(scope)
        Seed.populated(world.core)
        val ws = world.core.workspace.value
        val room = ws.orderedRooms.first().id
        val item = ws.itemsIn(room).first().id
        val screen = mutableStateOf<Screen?>(null)
        // No press ripple: Robolectric never ends one, so a tab would show a grey patch that is not in the app.
        rule.setContent {
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalRippleConfiguration provides null) {
                key(screen.value) { HighwaterListApp(world.core, initialScreen = screen.value) }
            }
        }
        rule.waitForIdle()
        fun shoot(name: String, to: Screen) {
            screen.value = to
            rule.waitForIdle()
            saveCropped("board/$name--$mode")
        }
        shoot("01-list", Screen.Main(MainTab.List))
        shoot("02-room", Screen.RoomDetail(room))
        shoot("03-item", Screen.ItemDetail(item))
        shoot("04-prices", Screen.RoomPrices(room))
        shoot("05-export", Screen.ExportScreen)
    }

    /** The screens the HW README does not draw: the app's own pictures, to judge them against the same rules. */
    @Test fun otherScreens() {
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(true)
        val world = DebugWorld(scope)
        Seed.populated(world.core)
        val ws = world.core.workspace.value
        val room = ws.orderedRooms.first().id
        val screen = mutableStateOf<Screen?>(null)
        rule.setContent {
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalRippleConfiguration provides null) {
                key(screen.value) { HighwaterListApp(world.core, initialScreen = screen.value) }
            }
        }
        rule.waitForIdle()
        fun shoot(name: String, to: Screen) {
            screen.value = to
            rule.waitForIdle()
            saveCropped("other/$name--$mode")
        }
        shoot("policy", Screen.Main(MainTab.Policy))
        shoot("send", Screen.Main(MainTab.Send))
        shoot("more", Screen.Main(MainTab.More))
        shoot("doubles", Screen.Doubles)
        shoot("page", Screen.PersonalPageScreen)
        shoot("booklet", Screen.Booklet)
        shoot("letter", Screen.LetterScreen)
        shoot("offer", Screen.OfferCheckScreen)
        shoot("whatgoesup", Screen.WhatGoesUpScreen())
        shoot("ledger", Screen.LedgerScreen)
        shoot("about", Screen.AboutScreen)
        shoot("whatelse", Screen.WhatElse(room))
    }

    /**
     * Saves the whole screen, but cuts the empty space between the content and the bar fixed at the bottom (the 200%
     * pictures are made on a tall screen so nothing scrolls out of view).
     */
    private fun saveCropped(name: String) {
        val bmp = rule.onRoot().captureToImage().asAndroidBitmap()
        val bars = rule.onAllNodes(androidx.compose.ui.test.SemanticsMatcher("a bar") {
            it.config.getOrNull(SemanticsProperties.Role) == Role.Tab || it.config.getOrNull(SemanticsProperties.TestTag) == "bottom-action"
        }).fetchSemanticsNodes()
        val barTop = bars.minOfOrNull { it.boundsInRoot.top.toInt() }?.let { it - 8 } ?: bmp.height
        val bg = bmp.getPixel(2, (barTop - 4).coerceAtLeast(0))
        var last = barTop - 1
        while (last > 0 && (0 until bmp.width).all { bmp.getPixel(it, last) == bg }) last--
        val keep = minOf(barTop, last + 1 + (16 * rule.density.density).toInt())
        val out = android.graphics.Bitmap.createBitmap(bmp.width, keep + (bmp.height - barTop), android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(out)
        c.drawBitmap(bmp, android.graphics.Rect(0, 0, bmp.width, keep), android.graphics.Rect(0, 0, bmp.width, keep), null)
        c.drawBitmap(bmp, android.graphics.Rect(0, barTop, bmp.width, bmp.height), android.graphics.Rect(0, keep, bmp.width, out.height), null)
        val f = java.io.File(CaptureKit.dir, "$name.png")
        f.parentFile?.mkdirs()
        f.outputStream().use { out.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }
}
