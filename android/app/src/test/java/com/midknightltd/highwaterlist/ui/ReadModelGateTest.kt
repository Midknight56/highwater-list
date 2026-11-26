package com.midknightltd.highwaterlist.ui

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.midknightltd.highwaterlist.data.Core
import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.debug.FakeDeviceControl
import com.midknightltd.highwaterlist.logic.TestShared
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.gate.DeviceStatus
import com.midknightltd.hybridkit.gate.GateState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlin.test.assertIs
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w393dp-h851dp")
class ReadModelGateTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private lateinit var scope: CoroutineScope

    @Before fun setUp() {
        TestShared.install()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    }

    @After fun stop() = scope.cancel()

    private fun show(screen: (Core, String) -> Screen): Core {
        val world = DebugWorld(scope, device = FakeDeviceControl(DeviceStatus.DOWNLOADABLE), world = FakeWorld(deviceAvailable = false))
        runBlocking { world.core.start() }
        Seed.populated(world.core)
        val route = screen(world.core, world.core.workspace.value.orderedRooms.first().id)
        rule.setContent {
            CompositionLocalProvider(LocalPhotoSource provides { toPicked(Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888)) }) {
                HighwaterListApp(core = world.core, initialScreen = route)
            }
        }
        rule.waitForIdle()
        assertIs<GateState.CanDownload>(world.core.gate.state.value)
        return world.core
    }

    private fun assertFallback(typeTag: String = "model-type") {
        rule.onNodeWithTag("model-missing", useUnmergedTree = true).assertExists()
        rule.onNodeWithTag(typeTag, useUnmergedTree = true).assertExists()
        rule.onNodeWithText(S("gate.downloadable"), useUnmergedTree = true).assertExists()
        rule.onNodeWithText(S("gate.get"), useUnmergedTree = true).assertExists()
        rule.onNodeWithTag("model-cloud", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test fun itemPhoto() {
        val core = show { _, room -> Screen.PhotoReview(room) }
        assertFallback()
        rule.onNodeWithTag("photo-pick", useUnmergedTree = true).scrollToIfScrolls().performClick()
        rule.waitForIdle()
        assertFallback("photo-type")
        rule.onNodeWithTag("photo-note").assertDoesNotExist()
        assertIs<GateState.CanDownload>(core.gate.state.value)
    }

    @Test fun typedLine() {
        val core = show { _, room -> Screen.LineScreen(room) }
        assertFallback()
        rule.onNodeWithTag("model-get", useUnmergedTree = true).scrollToIfScrolls().performClick()
        // The download runs on the main thread, so the wait lets the screen run before it looks.
        rule.waitUntil(5_000) { rule.waitForIdle(); core.gate.state.value is GateState.Ready }
        rule.onNodeWithTag("model-missing", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test fun damageNote() {
        show { core, _ -> Screen.ItemDetail(core.workspace.value.items.values.first().id) }
        assertFallback()
    }

    @Test fun letter() {
        show { _, _ -> Screen.LetterScreen }
        assertFallback()
    }

    @Test fun policyPage() {
        show { _, _ -> Screen.PersonalPageScreen }
        assertFallback()
    }

    @Test fun roomSuggestions() {
        show { _, room -> Screen.WhatElse(room) }
        assertFallback()
    }
}
