package com.midknightltd.highwaterlist.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.midknightltd.highwaterlist.data.Consent
import com.midknightltd.highwaterlist.data.FeatureIds
import com.midknightltd.highwaterlist.data.readLine
import com.midknightltd.highwaterlist.data.cloudOpen
import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.debug.FakeDeviceControl
import com.midknightltd.highwaterlist.logic.TestShared
import com.midknightltd.hybridkit.core.Side
import com.midknightltd.hybridkit.fake.FakeAnswer
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.gate.DeviceStatus
import com.midknightltd.hybridkit.preview.Decision
import com.midknightltd.hybridkit.preview.PreviewPresenter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Spec A 11 (Android gate and device errors) and E-A: the device's own words. UNAVAILABLE says "This device has no on
 * device model."; ErrorCode.BUSY is tried at 1, 2 and 4 s, then "The device's model is busy."; the battery quota says
 * "The device's model has done its share for now." and then the cloud or the plain path answers.
 */
@RunWith(RobolectricTestRunner::class)
class DeviceWordsTest {
    @get:Rule val rule = createComposeRule()

    @Before fun setUp() { TestShared.install() }

    @Test fun s20UnavailableSaysThisPhoneHasNoOnDeviceModel() {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main), device = FakeDeviceControl(DeviceStatus.UNAVAILABLE), world = FakeWorld(deviceAvailable = false))
        runBlocking { w.core.start() }
        rule.setContent { HighwaterListApp(core = w.core, initialScreen = Screen.GateScreen) }
        rule.waitForIdle()
        assertEquals("This device has no on device model.", S("gate.phone_none"))
        rule.onNodeWithText(S("gate.phone_none"), useUnmergedTree = true).assertIsDisplayed()
    }

    private suspend fun TestScope.ready(answers: List<FakeAnswer>, online: Boolean, block: suspend (DebugWorld) -> Unit) {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val w = DebugWorld(scope, device = FakeDeviceControl(DeviceStatus.AVAILABLE), world = FakeWorld(deviceAvailable = true), answers = answers,
            config = mutableMapOf("cloud_enabled" to "true"), online = online)
        w.core.start()
        w.core.savePrivate { it.copy(consent = Consent(cloudHelpOn = true, adult = "yes", currentCountry = "CA", textFeatures = listOf(FeatureIds.F2), updatedAt = "x")) }
        w.core.whatGoesUp.presenter = PreviewPresenter { Decision.SEND }
        try { block(w) } finally { scope.cancel() }
    }

    @Test fun busyFourTimesSaysThePhonesModelIsBusy() = runTest {
        ready(listOf(FakeAnswer(FeatureIds.F2, side = "ON_DEVICE", onSide = "ON_DEVICE", error = "device_busy")), online = false) { w ->
            val out = w.core.readLine("sofa")
            assertTrue(out.plain, "no signal: the plain row")
            assertEquals(4, w.engine.calls.size, "the first try, then 1, 2 and 4 s")
            assertEquals("The device's model is busy.", S("device.busy"))
            assertEquals(S("device.busy"), w.core.deviceNote.value)
        }
    }

    @Test fun batteryQuotaSaysItsShareThenTheCloudAnswers() = runTest {
        val answers = listOf(
            FakeAnswer(FeatureIds.F2, side = "ON_DEVICE", onSide = "ON_DEVICE", error = "device_quota"),
            FakeAnswer(FeatureIds.F2, side = "IN_CLOUD", onSide = "IN_CLOUD", text = """{"items":[{"name":"sofa","qty":1,"cat":"furniture","age_years":null,"room":null}]}"""),
        )
        ready(answers, online = true) { w ->
            val out = w.core.readLine("sofa")
            assertEquals(false, out.plain, "the cloud answers")
            assertEquals(Side.CLOUD, out.side)
            assertEquals("The device's model has done its share for now.", S("device.quota"))
            assertEquals(S("device.quota"), w.core.deviceNote.value)
        }
    }

    @Test fun aDeviceAnswerClearsTheNote() = runTest {
        val answers = listOf(
            FakeAnswer(FeatureIds.F2, side = "ON_DEVICE", onSide = "ON_DEVICE", error = "device_quota", times = 1),
            FakeAnswer(FeatureIds.F2, side = "IN_CLOUD", onSide = "IN_CLOUD", text = """{"items":[{"name":"sofa","qty":1,"cat":"furniture","age_years":null,"room":null}]}"""),
            FakeAnswer(FeatureIds.F2, side = "ON_DEVICE", onSide = "ON_DEVICE", text = """{"items":[{"name":"lamp","qty":1,"cat":"other","age_years":null,"room":null}]}"""),
        )
        ready(answers, online = true) { w ->
            w.core.readLine("sofa")
            assertEquals(S("device.quota"), w.core.deviceNote.value)
            assertEquals(Side.DEVICE, w.core.readLine("lamp").side)
            assertEquals(null, w.core.deviceNote.value)
        }
    }
}
