package com.midknightltd.highwaterlist.ui

import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.midknightltd.highwaterlist.logic.TestShared
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * A task screen whose pinned bar is tall (200 dp, as two big buttons at a large text size) on a 320 x 568 dp phone with
 * its bars and a 260 dp keyboard: 284 dp stay, so a pinned bar would leave the page 84 dp. The bar then scrolls with the
 * page, and the page keeps a quarter of the screen (142 dp).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w320dp-h568dp-xxhdpi")
class PinnedBarKeyboardTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Before fun setUp() { TestShared.install() }

    @Test fun aTallPinnedBarScrollsWithThePageWhileTheKeyboardIsUp() {
        rule.setContent {
            Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                ScreenFrame(title = "Form", bottom = { Box(Modifier.fillMaxWidth().height(200.dp)) }) {
                    Column { repeat(6) { Box(Modifier.fillMaxWidth().height(80.dp)) } }
                }
            }
        }
        rule.waitForIdle()
        val d = rule.density.density
        rule.runOnUiThread {
            val insets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, (24 * d).toInt(), 0, 0))
                .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, (48 * d).toInt()))
                .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, (260 * d).toInt()))
                .setVisible(WindowInsetsCompat.Type.ime(), true)
                .build()
            ViewCompat.dispatchApplyWindowInsets(rule.activity.findViewById<ViewGroup>(android.R.id.content), insets)
        }
        rule.waitForIdle()
        val pages = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange), useUnmergedTree = true)
            .fetchSemanticsNodes().map { it.boundsInRoot.height / d }
        assertTrue("pages $pages", pages.isNotEmpty() && pages.all { it >= 568f / 4f })
    }
}
