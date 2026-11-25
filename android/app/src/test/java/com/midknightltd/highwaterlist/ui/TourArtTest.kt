package com.midknightltd.highwaterlist.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.logic.TestShared
import java.io.File
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Each tour card draws the whole picture the web tour draws, filled parts and all. The Android cards drew a bare outline
 * in a white disc (25 Nov 2026). Counted on the pixels above the title.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w390dp-h844dp-xhdpi")
class TourArtTest {
    @get:Rule val rule = createComposeRule()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    @Before fun setUp() = TestShared.install()
    @After fun tearDown() = scope.cancel()

    /** The picture of card [card] (0, 1 or 2): pixels of each colour above its title. */
    private fun counts(card: Int, name: String): (Color) -> Int {
        val w = DebugWorld(scope)
        runBlocking { w.core.start() }
        rule.setContent { HighwaterListApp(core = w.core, initialScreen = Screen.Tour) }
        rule.waitForIdle()
        repeat(card) {
            rule.onNodeWithText(S("common.next")).performClick()
            rule.waitForIdle()
        }
        val top = rule.onNodeWithText(S("tour.${card + 1}.title"), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.top.toInt()
        val skip = rule.onNodeWithText(S("common.skip"), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.bottom.toInt() + 32
        val picture = rule.onRoot().captureToImage().asAndroidBitmap()
        File(CaptureKit.dir, "tour-art-$name.png").also { it.parentFile?.mkdirs() }.outputStream()
            .use { picture.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        val seen = HashMap<Int, Int>()
        var left = picture.width
        var right = 0
        val ground = Tokens.p.background.toArgb()
        for (y in skip until top) for (x in 0 until picture.width) picture.getPixel(x, y).let {
            seen[it] = (seen[it] ?: 0) + 1
            if (it != ground) { left = minOf(left, x); right = maxOf(right, x) }
        }
        // The picture sits in the middle of the screen, as its words do.
        val title = rule.onNodeWithText(S("tour.${card + 1}.title"), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val middle = picture.width / 2f
        off = listOf("picture" to (left + right) / 2f, "title" to title.center.x)
            .filter { kotlin.math.abs(it.second - middle) > picture.width * 0.03f }
            .map { "${it.first} centred at ${it.second.toInt()} on a screen centred at ${middle.toInt()}" }
        return { colour -> seen[colour.toArgb()] ?: 0 }
    }

    private var off = emptyList<String>()

    private fun drawn(count: (Color) -> Int, vararg parts: Triple<String, Color, Int>) {
        val missing = parts.filter { count(it.second) < it.third }.map { "${it.first}: ${count(it.second)} pixels, needs ${it.third}" }
        assertTrue(missing.isEmpty(), "parts of the picture are not drawn: $missing")
        assertTrue(off.isEmpty(), "not in the middle: $off")
    }

    @Test fun cardOneIsTheWetRoomWithThePhone() = drawn(counts(0, "1"),
        Triple("floor under water", Tokens.p.raised, 20_000), Triple("furniture and phone lines", Tokens.p.text, 1_500),
        Triple("water line and phone edge", Tokens.p.main, 2_000))

    @Test fun cardTwoIsThePhotoWithItsRows() = drawn(counts(1, "2"),
        Triple("photo", Tokens.p.raised, 20_000), Triple("what the photo shows", Tokens.p.text, 800),
        Triple("where it was read", Tokens.p.cloudChip, 1_000))

    @Test fun cardThreeIsTheTwoBoxes() = drawn(counts(2, "3"),
        Triple("pictures kept", Tokens.p.raised, 15_000), Triple("list lines", Tokens.p.text, 600),
        Triple("cloud box edge", Tokens.p.cloudChip, 800), Triple("device box edge", Tokens.p.deviceChip, 1_500))
}
