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
import kotlin.test.assertTrue

// The mark beside the app name is the app icon as a tile: the icon's back colour fills the box and the art fills the tile,
// as on a home screen. Before, only the front layer was drawn: no tile, and the art used a third of the box.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AppMarkTest {
    @get:Rule val rule = createComposeRule()

    @Test fun theMarkIsAFilledTile() {
        TestShared.install()
        rule.setContent { AppMarkTile(size = 28.dp, modifier = Modifier.testTag("mark")) }
        val b = rule.onNodeWithTag("mark").captureToImage().asAndroidBitmap()
        // The corner is outside the rounded tile, so it shows what is behind; each edge middle is the tile's own colour.
        val corner = b.getPixel(0, 0)
        val edge = maxOf(2, b.width / 14)
        for ((x, y) in listOf(edge to b.height / 2, b.width - 1 - edge to b.height / 2, b.width / 2 to edge, b.width / 2 to b.height - 1 - edge)) {
            assertTrue(b.getPixel(x, y) != corner, "no tile at $x,$y of ${b.width}x${b.height}: it shows the colour behind")
        }
    }
}
