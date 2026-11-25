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
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Spec A "No signal" (cloud only actions turn into "Send when connected" and add a job, only after the person said yes
 * to that send) and E-A, as web S10 sendLater: with no signal and no phone model, prices are queued after the S21 Send,
 * nothing goes up, and the job runs when the signal returns. Not now makes no job.
 */
@RunWith(RobolectricTestRunner::class)
class PricesLaterTest {
    @BeforeTest fun setUp() = TestShared.install()

    private var decision = Decision.SEND

    private suspend fun TestScope.world(block: suspend (DebugWorld, Item) -> Unit) {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val w = DebugWorld(scope, device = FakeDeviceControl(DeviceStatus.UNAVAILABLE), world = FakeWorld(deviceAvailable = false),
            answers = listOf(FakeAnswer(FeatureIds.F8, side = "IN_CLOUD", onSide = "IN_CLOUD", text = """{"estimates":[{"n":1,"low":300,"high":600}]}""")),
            config = mutableMapOf("cloud_enabled" to "true"), online = true)
        w.core.start()
        w.core.startClaim("2026-11-10", "hurricane", "USD", 2, "house")
        val sofa = w.core.makeItem(w.core.rooms.first().id, "Sofa", confirmed = false).copy(category = "furniture")
        w.core.saveItem(sofa)
        w.core.saveItem(w.core.workspace.value.items.getValue(sofa.id).copy(confirmed = true, qty = 1, damageState = "destroyed"))
        w.core.savePrivate { it.copy(consent = Consent(cloudHelpOn = true, adult = "yes", currentCountry = "CA", updatedAt = "x")) }
        w.core.whatGoesUp.presenter = PreviewPresenter { decision }
        assertTrue(w.core.cloudOpen(), "the config was fetched while the signal was there")
        w.setOnline(false)
        assertTrue(w.core.workspace.value.items.getValue(sofa.id).confirmed)
        try { block(w, w.core.workspace.value.items.getValue(sofa.id)) } finally { scope.cancel() }
    }

    private fun DebugWorld.sends() = engine.calls.count { it.spec.feature == FeatureIds.F8 }

    @Test fun offlineThePricesWaitAndRunWhenTheSignalReturns() = runTest {
        world { w, sofa ->
            assertTrue(w.core.pricesLater(), "no signal and no phone model: the button is Send when connected")
            assertEquals(SendOut.Queued, w.core.sendPricesLater(listOf(sofa)))
            w.core.runJobsNow()
            assertEquals(0, w.sends(), "nothing goes up with no signal")
            w.setOnline(true)
            w.core.runJobsNow()
            assertEquals(1, w.sends())
            val after = w.core.workspace.value.items.getValue(sofa.id)
            assertEquals("estimate", after.priceState)
            assertEquals(30000L, after.estLowMinor)
            assertEquals("cloud_estimate", after.priceOrigin)
            assertEquals(emptyList(), w.env.jobStore.all(), "a finished prices job is cleared")
        }
    }

    @Test fun notNowMakesNoJob() = runTest {
        decision = Decision.NOT_NOW
        world { w, sofa ->
            assertEquals(SendOut.NotSent, w.core.sendPricesLater(listOf(sofa)))
            assertEquals(emptyList(), w.env.jobStore.all())
        }
    }

    /** The press must never do nothing: with the cloud closed (Cloud help off) it opens S21, which says why. */
    @Test fun withTheCloudClosedThePressOpensTheSheetThatSaysWhy() = runTest {
        var asked = 0
        world { w, sofa ->
            w.core.savePrivate { it.copy(consent = it.consent!!.copy(cloudHelpOn = false)) }
            assertTrue(!w.core.cloudOpen(), "Cloud help is off")
            w.core.whatGoesUp.presenter = PreviewPresenter { asked++; Decision.NOT_NOW }
            assertEquals(SendOut.NotSent, w.core.sendPricesLater(listOf(sofa)))
            assertEquals(1, asked, "the sheet was shown")
            assertEquals(emptyList(), w.env.jobStore.all())
        }
    }

    @Test fun aRowChangedBeforeTheJobRanKeepsWhatThePersonDid() = runTest {
        world { w, sofa ->
            w.core.sendPricesLater(listOf(sofa))
            w.core.saveItem(w.core.workspace.value.items.getValue(sofa.id).copy(name = "Leather sofa"))
            w.setOnline(true)
            w.core.runJobsNow()
            assertEquals("none", w.core.workspace.value.items.getValue(sofa.id).priceState)
        }
    }
}
