package com.midknightltd.highwaterlist

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.midknightltd.highwaterlist.data.Consent
import com.midknightltd.highwaterlist.data.FeatureIds
import com.midknightltd.highwaterlist.data.makeItem
import com.midknightltd.highwaterlist.data.saveItem
import com.midknightltd.highwaterlist.data.startClaim
import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.debug.FakeDeviceControl
import com.midknightltd.highwaterlist.ui.HighwaterListApp
import com.midknightltd.highwaterlist.ui.Screen
import com.midknightltd.hybridkit.fake.FakeAnswer
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.gate.DeviceStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Spec A E-A, Android instrumented, on an emulator made for this app, the cloud path: the real screens on a real
 * Android runtime with the app's fake world (no Firebase, no paid call). Covered here: the model gate words, a typed
 * line that goes to the cloud after the S21 sheet, no signal giving a plain row, BUSY three times, and the battery
 * quota falling to the cloud. Run: gradlew :app:connectedDebugAndroidTest with ANDROID_SERIAL set to the emulator.
 */
@RunWith(AndroidJUnit4::class)
class EaCloudPathTest {
    @get:Rule val rule = createComposeRule()

    private val sofa = """{"items":[{"name":"sofa","qty":1,"cat":"furniture","age_years":null,"room":null}]}"""

    private fun world(device: Boolean, online: Boolean, answers: List<FakeAnswer>, saidYes: Boolean = false): DebugWorld {
        val w = DebugWorld(
            CoroutineScope(SupervisorJob() + Dispatchers.Main),
            device = FakeDeviceControl(if (device) DeviceStatus.AVAILABLE else DeviceStatus.UNAVAILABLE),
            world = FakeWorld(deviceAvailable = device),
            answers = answers,
            config = mutableMapOf("cloud_enabled" to "true"),
            online = online,
        )
        runBlocking { w.core.start() }
        w.core.startClaim("2026-11-10", "hurricane", "USD", 2, "house")
        w.core.savePrivate { it.copy(consent = Consent(cloudHelpOn = true, adult = "yes", currentCountry = "CA", textFeatures = if (saidYes) listOf(FeatureIds.F2) else emptyList(), updatedAt = "x")) }
        return w
    }

    private fun show(w: DebugWorld, screen: Screen) {
        rule.setContent { HighwaterListApp(core = w.core, initialScreen = screen) }
        rule.waitForIdle()
    }

    private fun typeLine(text: String) {
        rule.onNode(hasSetTextAction() and (hasTestTag("line-text") or hasAnyAncestor(hasTestTag("line-text"))), useUnmergedTree = true).performScrollTo().performTextInput(text)
        rule.onNodeWithTag("line-add", useUnmergedTree = true).performScrollTo().performClick()
    }

    private fun count(text: String) = rule.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes().size
    private fun DebugWorld.firstRoom() = core.workspace.value.orderedRooms.first().id

    @Test fun theModelGateSaysThisPhoneHasNoOnDeviceModel() {
        val w = world(device = false, online = true, answers = emptyList())
        show(w, Screen.GateScreen)
        rule.onNodeWithText("This device has no on device model.", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test fun aTypedLineGoesToTheCloudAfterTheS21Sheet() {
        val w = world(device = false, online = true, answers = listOf(FakeAnswer(FeatureIds.F2, side = "IN_CLOUD", onSide = "IN_CLOUD", text = sofa)))
        show(w, Screen.LineScreen(w.firstRoom()))
        typeLine("sofa")
        rule.waitUntil(10_000) { rule.onAllNodes(hasTestTag("up-sheet"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        assertEquals("nothing goes up before Send", 0, w.engine.calls.size)
        rule.onNodeWithTag("up-send", useUnmergedTree = true).performScrollTo().performClick()
        rule.waitUntil(10_000) { w.core.workspace.value.items.values.any { it.name == "sofa" && it.source == "cloud" } }
        assertEquals(1, w.engine.calls.size)
    }

    @Test fun noSignalGivesAPlainRowAndNoSheet() {
        val w = world(device = false, online = false, answers = emptyList())
        show(w, Screen.LineScreen(w.firstRoom()))
        typeLine("2 bar stools")
        rule.waitUntil(10_000) { w.core.workspace.value.items.values.any { it.name.contains("bar stools") } }
        assertEquals(0, rule.onAllNodes(hasTestTag("up-sheet"), useUnmergedTree = true).fetchSemanticsNodes().size)
        assertEquals(0, w.engine.calls.size)
    }

    @Test fun busyThreeTimesSaysThePhonesModelIsBusy() {
        val w = world(device = true, online = false, answers = listOf(FakeAnswer(FeatureIds.F2, side = "ON_DEVICE", onSide = "ON_DEVICE", error = "device_busy")), saidYes = true)
        show(w, Screen.LineScreen(w.firstRoom()))
        typeLine("sofa")
        // The kit waits 1, 2 and 4 s between tries: 7 s on a real clock.
        rule.waitUntil(20_000) { count("The device's model is busy.") > 0 }
        assertEquals("the first try and 3 more", 4, w.engine.calls.size)
    }

    @Test fun theBatteryQuotaSaysItsShareAndTheCloudAnswers() {
        val w = world(device = true, online = true, answers = listOf(
            FakeAnswer(FeatureIds.F2, side = "ON_DEVICE", onSide = "ON_DEVICE", error = "device_quota"),
            FakeAnswer(FeatureIds.F2, side = "IN_CLOUD", onSide = "IN_CLOUD", text = sofa),
        ), saidYes = true)
        show(w, Screen.LineScreen(w.firstRoom()))
        typeLine("sofa")
        rule.waitUntil(10_000) { w.core.workspace.value.items.values.any { it.name == "sofa" && it.source == "cloud" } }
        rule.waitUntil(5_000) { count("The device's model has done its share for now.") > 0 }
        assertTrue(w.engine.calls.size >= 2)
    }

    @Test fun noSignalPricesSayWhenConnectedThenTheJobRunsWhenTheSignalReturns() {
        val w = world(device = false, online = true, answers = listOf(FakeAnswer(FeatureIds.F8, side = "IN_CLOUD", onSide = "IN_CLOUD", text = """{"estimates":[{"n":1,"low":300,"high":600}]}""")))
        val id = runBlocking {
            val sofa = w.core.makeItem(w.firstRoom(), "Sofa", confirmed = false).copy(category = "furniture", qty = 1)
            w.core.saveItem(sofa)
            w.core.saveItem(w.core.workspace.value.items.getValue(sofa.id).copy(confirmed = true, damageState = "destroyed"))
            sofa.id
        }
        w.setOnline(false)
        show(w, Screen.Prices)
        rule.onNodeWithText("Send when connected", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("prices-later", useUnmergedTree = true).performClick()
        rule.waitUntil(10_000) { rule.onAllNodes(hasTestTag("up-sheet"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("up-send", useUnmergedTree = true).performScrollTo().performClick()
        rule.waitUntil(10_000) { count("Waiting for signal") > 0 }
        assertEquals("nothing goes up with no signal", 0, w.engine.calls.size)
        w.setOnline(true)
        rule.waitUntil(15_000) { w.core.workspace.value.items[id]?.priceState == "estimate" }
        assertEquals(1, w.engine.calls.size)
    }
}
