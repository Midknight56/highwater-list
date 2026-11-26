package com.midknightltd.highwaterlist.data

import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.debug.FakeDeviceControl
import com.midknightltd.highwaterlist.logic.SentPage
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

/**
 * A queued job starts at the model the queue picked for that try: after a model's 429s the queue moves down the list,
 * and Android started at the first model again on every try (web jobs.ts hands the queue's modelIndex to the call). The
 * rest of the list is still tried in the same call, as Android has no queue timer to come back by itself. Prices use the
 * light list, the booklet the heavy one.
 */
@RunWith(RobolectricTestRunner::class)
class QueueModelTest {
    @BeforeTest fun setUp() = TestShared.install()

    private val light = listOf("gemini-3.5-flash-lite", "gemini-3.8-flash")
    private val heavy = listOf("gemini-3.5-flash-lite", "gemini-4-hydrogen", "gemini-3.8-flash")

    private suspend fun TestScope.world(answers: List<FakeAnswer>, block: suspend (DebugWorld) -> Unit) {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val w = DebugWorld(scope, device = FakeDeviceControl(DeviceStatus.UNAVAILABLE), world = FakeWorld(deviceAvailable = false),
            answers = answers, config = mutableMapOf("cloud_enabled" to "true"), online = true)
        try {
            w.core.start()
            w.core.startClaim("2026-11-10", "hurricane", "USD", 2, "house")
            w.core.savePrivate { it.copy(consent = Consent(cloudHelpOn = true, adult = "yes", currentCountry = "US", updatedAt = "x")) }
            w.core.whatGoesUp.presenter = PreviewPresenter { Decision.SEND }
            block(w)
        } finally { scope.cancel() }
    }

    private fun DebugWorld.asked(feature: String) = engine.calls.filter { it.spec.feature == feature }.map { it.spec.cloudModel }

    /** The queue stands at the second model of its list, as after the first model's 429s. */
    private suspend fun DebugWorld.atSecondModel() {
        val job = env.jobStore.all().single()
        env.jobStore.put(job.copy(modelIndex = 1))
    }

    @Test fun theBookletStartsAtTheModelTheQueuePickedAndStillStepsDown() = runTest {
        world(listOf(
            FakeAnswer(FeatureIds.F4, model = heavy[1], error = "rate_limited"),
            FakeAnswer(FeatureIds.F4, model = heavy[2], text = """{"cards":[],"more_possible":false}"""),
        )) { w ->
            val pages = listOf(SentPage(1, "Section 1. Jewelry is covered up to 1,500 dollars."))
            assertEquals(SendOut.Queued, w.core.sendBooklet(pages, 1, 0, 0, "sha-a"))
            w.atSecondModel()
            w.core.runJobsNow()
            assertEquals(listOf(heavy[1], heavy[2]), w.asked(FeatureIds.F4))
            assertEquals(heavy, w.core.router.feature(FeatureIds.F4).cloudModels(), "the feature is as it was")
        }
    }

    @Test fun queuedPricesStartAtTheQueuesPlaceInTheLightListAndLeaveTheFeatureAsItWas() = runTest {
        world(listOf(FakeAnswer(FeatureIds.F8, text = """{"estimates":[{"n":1,"low":300,"high":600}]}"""))) { w ->
            val sofa = w.core.makeItem(w.core.rooms.first().id, "Sofa", confirmed = false).copy(category = "furniture")
            w.core.saveItem(sofa)
            w.core.saveItem(w.core.workspace.value.items.getValue(sofa.id).copy(confirmed = true, qty = 1, damageState = "destroyed"))
            assertEquals(SendOut.Queued, w.core.sendPricesLater(listOf(w.core.workspace.value.items.getValue(sofa.id))))
            w.atSecondModel()
            w.core.runJobsNow()
            assertEquals(listOf(light[1]), w.asked(FeatureIds.F8))
            assertEquals("estimate", w.core.workspace.value.items.getValue(sofa.id).priceState)
            assertEquals(light, w.core.router.feature(FeatureIds.F8).cloudModels(), "a later price call has the whole list again")
        }
    }
}
