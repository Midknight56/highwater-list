package com.midknightltd.highwaterlist.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.midknightltd.highwaterlist.logic.TestShared
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// The app icon is Highwater List's own (the house with the amber water line on storm navy); the header mark draws it as a
// tile, so a large mark shows the navy tile, the cream house outline and the amber water line.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AppIconTest {
    @get:Rule val rule = createComposeRule()

    private fun near(c: Int, hex: Int, tol: Int = 24) = listOf(16, 8, 0).all { kotlin.math.abs(((c shr it) and 0xFF) - ((hex shr it) and 0xFF)) <= tol }

    @Test fun theMarkIsTheHighwaterListIcon() {
        TestShared.install()
        rule.setContent { AppMarkTile(size = 200.dp, modifier = Modifier.testTag("mark")) }
        val b = rule.onNodeWithTag("mark").captureToImage().asAndroidBitmap()
        val w = b.width
        fun at(x: Int, y: Int) = b.getPixel(w * x / 64, w * y / 64)
        // Art coordinates are on a 64 box; the tile shows all of it.
        assertTrue(near(at(32, 60), 0x0B2233), "the tile is storm navy")
        val amber = (4..60).any { x -> (36..46).any { y -> near(at(x, y), 0xFFB020, 40) } }
        val cream = (12..52).any { x -> (10..30).any { y -> near(at(x, y), 0xF3FAFF, 40) } }
        assertTrue(amber, "the amber water line is there")
        assertTrue(cream, "the cream house outline is there")
        assertEquals(w, b.height)
    }
}
