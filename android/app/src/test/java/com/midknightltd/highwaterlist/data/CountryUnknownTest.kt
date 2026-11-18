package com.midknightltd.highwaterlist.data

import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.debug.FakeDeviceControl
import com.midknightltd.highwaterlist.logic.TestShared
import com.midknightltd.hybridkit.fake.FakeAnswer
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.gate.DeviceStatus
import com.midknightltd.hybridkit.preview.Decision
import com.midknightltd.hybridkit.preview.PreviewPresenter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Spec A R02: remote config cached true (cloud_enabled, a fresh fetch, the right list) and the current country blocked
 * or unknown: zero cloud model sends. GB, DE and IN are in AcceptanceAndroidTest (T38); this is the unknown country.
 */
@RunWith(RobolectricTestRunner::class)
class CountryUnknownTest {
    @BeforeTest fun setUp() = TestShared.install()

    private suspend fun kotlinx.coroutines.test.TestScope.world(country: String?, block: suspend (DebugWorld) -> Unit) {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val w = DebugWorld(
            scope,
            device = FakeDeviceControl(DeviceStatus.UNAVAILABLE),
            world = FakeWorld(deviceAvailable = false),
            answers = listOf(FakeAnswer(FeatureIds.F2, side = "IN_CLOUD", text = """{"items":[{"name":"sofa","qty":1,"cat":"furniture","age_years":null,"room":null}]}""")),
            config = mutableMapOf("cloud_enabled" to "true"),
            online = true,
        )
        w.core.start()
        w.core.savePrivate { it.copy(consent = Consent(cloudHelpOn = true, adult = "yes", currentCountry = country, textFeatures = listOf(FeatureIds.F2), updatedAt = "x")) }
        w.core.whatGoesUp.presenter = PreviewPresenter { Decision.SEND }
        try { block(w) } finally { scope.cancel() }
    }

    @Test fun r02ControlAKnownAllowedCountrySends() = runTest {
        world("CA") { w ->
            assertEquals(false, w.core.readLine("sofa").plain, "the same set up with CA reaches the cloud")
            assertEquals(1, w.engine.calls.size)
        }
    }

    @Test fun r02AnUnknownCountryMakesZeroCloudSends() = runTest {
        world(null) { w ->
            assertTrue(!w.core.cloudOpen())
            val out = w.core.readLine("sofa")
            assertTrue(out.plain, "the plain row")
            assertEquals(Why.CLOSED, out.why)
            assertEquals(0, w.engine.calls.size, "zero cloud sends")
        }
    }
}
