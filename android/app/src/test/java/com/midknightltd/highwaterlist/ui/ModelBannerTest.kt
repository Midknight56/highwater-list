package com.midknightltd.highwaterlist.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.midknightltd.highwaterlist.data.answerEligibility
import com.midknightltd.highwaterlist.data.setCloudHelp
import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.debug.FakeDeviceControl
import com.midknightltd.highwaterlist.logic.TestShared
import com.midknightltd.hybridkit.core.DeviceOption
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.gate.DeviceStatus
import com.midknightltd.hybridkit.gate.GateState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Spec A 3a, lines 128 and 129, as web App.tsx ModelBar and iPhone Chrome.swift ModelBanner: the download bar under the
 * top bar, and the "No on device model here." card on the room screen with "Type it in" (and "Use the cloud" only
 * when online and allowed).
 */
// A real phone size (Pixel 4a): Robolectric's default 320x470 is smaller than any phone in the table, and the
// two-row header of the 24 Nov 2026 redesign left no room there for the room's rows.
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w393dp-h851dp")
class ModelBannerTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Before fun setUp() { TestShared.install() }

    private fun has(tag: String) = rule.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun hasWords(text: String) = rule.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    @Test fun theBarShowsThePercentOnlyWhileDownloading() {
        val gate = androidx.compose.runtime.mutableStateOf<GateState>(GateState.Downloading(DeviceOption.PREVIEW, 42, 100))
        rule.setContent { ModelBar(gate.value) }
        rule.waitForIdle()
        assertTrue(hasWords(S("gate.bar", "pct" to 42L)), "Getting the on device model 42%")
        gate.value = GateState.Ready(DeviceOption.PREVIEW, null)
        rule.waitForIdle()
        assertFalse(has("model-bar"))
    }

    @Test fun theRoomShowsTheCardWithNoModelAndTypeItInOpensTheForm() {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main), device = FakeDeviceControl(DeviceStatus.UNAVAILABLE), world = FakeWorld(deviceAvailable = false), online = false)
        runBlocking { w.core.start() }
        Seed.populated(w.core)
        val room = w.core.workspace.value.orderedRooms[0]
        rule.setContent { HighwaterListApp(core = w.core, initialScreen = Screen.Main(MainTab.List)) }
        rule.waitForIdle()
        rule.onNodeWithText(room.name).performClick(); rule.waitForIdle()
        assertTrue(has("model-missing"), "the card is on the room screen")
        assertTrue(hasWords(S("gate.missing")) && hasWords(S("gate.phone_none")), "the card and its reason")
        assertFalse(has("model-cloud"), "no Use the cloud while offline")
        rule.onNodeWithTag("model-type", useUnmergedTree = true).performClick(); rule.waitForIdle()
        assertFalse(has("model-missing"), "Type it in opens the by hand form")
    }

    /** Both buttons fit: Type it in once filled the row, and Use the cloud got no width (one letter per line). */
    @Test fun withCloudBothButtonsFitTheCard() {
        org.robolectric.RuntimeEnvironment.setQualifiers("w360dp-h640dp-xxhdpi")
        rule.setContent {
            androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.padding(horizontal = Tokens.edge)) {
                ModelMissingCard(GateState.Missing, cloud = true, onType = {}, onCloud = {})
            }
        }
        rule.waitForIdle()
        val cloud = rule.onNodeWithTag("model-cloud", useUnmergedTree = true).fetchSemanticsNode()
        val density = cloud.layoutInfo.density.density
        assertTrue(cloud.size.width / density >= 120, "Use the cloud is ${cloud.size.width / density} dp wide")
        assertTrue(cloud.size.height / density <= 80, "Use the cloud is ${cloud.size.height / density} dp tall")
        val bad = CaptureKit.layoutProblems(rule, 360, density)
        assertTrue(bad.isEmpty(), bad.joinToString("; "))
    }

    /** The card follows the cloud setting while the room is open (it read the setting once before). */
    @Test fun useTheCloudAppearsWhenCloudHelpTurnsOnWithTheRoomOpen() {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main), device = FakeDeviceControl(DeviceStatus.UNAVAILABLE), world = FakeWorld(deviceAvailable = false))
        runBlocking { w.core.start() }
        Seed.populated(w.core)
        val room = w.core.workspace.value.orderedRooms[0]
        rule.setContent { HighwaterListApp(core = w.core, initialScreen = Screen.RoomDetail(room.id)) }
        rule.waitForIdle()
        assertFalse(has("model-cloud"), "cloud help is off")
        w.core.answerEligibility(true, "US")
        w.core.setCloudHelp(true)
        rule.waitForIdle()
        assertTrue(has("model-cloud"), "Use the cloud shows once cloud help is on")
    }

    @Test fun failedCheckShowsOneLineAndKeepsBothButtons() {
        rule.setContent { ModelMissingCard(GateState.CheckFailed(), cloud = true, onType = {}, onCloud = {}) }
        val line = "Could not check the on device model. Try again."
        rule.onNodeWithText(line, useUnmergedTree = true).assertExists()
        rule.onNodeWithText(S("gate.missing"), useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithTag("model-type", useUnmergedTree = true).assertIsEnabled()
        rule.onNodeWithTag("model-cloud", useUnmergedTree = true).assertIsEnabled()
    }

    @Test fun noCardWhenTheModelIsReady() {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main), device = FakeDeviceControl(DeviceStatus.AVAILABLE), world = FakeWorld(deviceAvailable = true))
        runBlocking { w.core.start() }
        Seed.populated(w.core)
        val room = w.core.workspace.value.orderedRooms[0]
        rule.setContent { HighwaterListApp(core = w.core, initialScreen = Screen.Main(MainTab.List)) }
        rule.waitForIdle()
        rule.onNodeWithText(room.name).performClick(); rule.waitForIdle()
        assertFalse(has("model-missing"))
    }
}
