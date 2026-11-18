package com.midknightltd.highwaterlist.data

import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.debug.FakeDeviceControl
import com.midknightltd.highwaterlist.logic.TestShared
import com.midknightltd.highwaterlist.ui.Seed
import com.midknightltd.hybridkit.fake.FakeAnswer
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.gate.DeviceStatus
import com.midknightltd.hybridkit.core.Mode
import com.midknightltd.hybridkit.preview.Decision
import com.midknightltd.hybridkit.preview.PreviewPresenter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Spec A ("Consent before the instance", and 16.A2): until the text yes, F2, F3, F6 and F7 run ONLY_ON_DEVICE, and no
 * cloud capable instance (PREFER_* or ONLY_IN_CLOUD) is built for them. PREFER_ON_DEVICE falls back to the cloud inside
 * the SDK, so it may exist only after the yes.
 */
@RunWith(RobolectricTestRunner::class)
class ConsentModeTest {
    @BeforeTest fun setUp() = TestShared.install()

    private val text = listOf(FeatureIds.F2, FeatureIds.F3, FeatureIds.F6, FeatureIds.F7)

    private suspend fun TestScope.world(device: Boolean, decision: Decision, block: suspend (DebugWorld) -> Unit) {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val answers = listOf(FakeAnswer(FeatureIds.F2, side = if (device) "ON_DEVICE" else "IN_CLOUD", text = """{"items":[{"name":"Lamp","qty":1,"cat":"other","age_years":null,"room":null}]}""", times = 5))
        val w = DebugWorld(scope, device = FakeDeviceControl(if (device) DeviceStatus.AVAILABLE else DeviceStatus.UNAVAILABLE),
            world = FakeWorld(deviceAvailable = device), answers = answers)
        w.core.start()
        Seed.populated(w.core)
        w.core.savePrivate { it.copy(consent = Consent(cloudHelpOn = true, adult = "yes", currentCountry = "US", textFeatures = emptyList(), updatedAt = "x")) }
        w.core.whatGoesUp.presenter = PreviewPresenter { decision }
        try { block(w) } finally { scope.cancel() }
    }

    private fun DebugWorld.cloudCapable() = core.router.builtSpecs().filter { it.feature in text && it.mode != Mode.ONLY_ON_DEVICE }

    @Test fun beforeTheYesTheTextFeaturesAreRegisteredDeviceOnly() = runTest {
        world(device = true, decision = Decision.NOT_NOW) { w ->
            for (f in text) assertEquals(Mode.ONLY_ON_DEVICE, w.core.router.feature(f).mode, "$f before the yes")
        }
    }

    @Test fun noCloudCapableInstanceIsBuiltBeforeTheYes() = runTest {
        world(device = true, decision = Decision.NOT_NOW) { w ->
            w.core.readLine("a lamp")
            w.core.whatElse(w.core.workspace.value.orderedRooms.first(), emptyList(), emptyList())
            assertEquals(emptyList(), w.cloudCapable(), "device ready, no yes")
        }
        world(device = false, decision = Decision.NOT_NOW) { w ->
            w.core.readLine("a lamp")
            w.core.whatElse(w.core.workspace.value.orderedRooms.first(), emptyList(), emptyList())
            assertEquals(emptyList(), w.cloudCapable(), "no device, Not now")
        }
    }

    @Test fun afterTheYesTheFeatureMayFallBackToTheCloud() = runTest {
        world(device = false, decision = Decision.SEND) { w ->
            // A one time Send: the cloud capable instance is built only after the yes, then the feature is device only again.
            val out = w.core.readLine("a lamp")
            assertTrue(out.rows.isNotEmpty(), "the yes lets the line go up: ${out.why}")
            assertTrue(w.core.router.builtSpecs().any { it.feature == FeatureIds.F2 && it.mode != Mode.ONLY_ON_DEVICE })
            assertEquals(Mode.ONLY_ON_DEVICE, w.core.router.feature(FeatureIds.F2).mode, "a one time yes does not stay")
            // "Do not ask again" keeps the yes for that feature only.
            w.core.grantText(FeatureIds.F2)
            w.core.readLine("a chair")
            assertEquals(Mode.PREFER_ON_DEVICE, w.core.router.feature(FeatureIds.F2).mode)
            assertEquals(Mode.ONLY_ON_DEVICE, w.core.router.feature(FeatureIds.F3).mode, "the yes is per feature")
        }
    }
}
