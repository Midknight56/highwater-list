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
import com.midknightltd.hybridkit.queue.JobStatus
import com.midknightltd.hybridkit.queue.MemoryJobStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Spec A R09: the app dies after the job's result is saved, before it is applied. The restart applies it once, from
 * the stored result, with no signal and no new call; a second pass adds nothing.
 */
@RunWith(RobolectricTestRunner::class)
class RestartApplyTest {
    @BeforeTest fun setUp() = TestShared.install()

    @Test fun r09TheRestartAppliesTheSavedResultOnce() = runTest {
        val store = MemoryStore()
        val jobs = MemoryJobStore()
        val card = """{"cards":[{"kind":"sub_limit","title":"Jewelry limit","quote":"Jewelry is covered up to 1,500 dollars.","page":1,"amount_text":"1,500 dollars","timing_text":null}],"more_possible":false}"""
        val s1 = CoroutineScope(coroutineContext + SupervisorJob())
        val first = DebugWorld(s1, device = FakeDeviceControl(DeviceStatus.UNAVAILABLE), world = FakeWorld(deviceAvailable = false),
            answers = listOf(FakeAnswer(FeatureIds.F4, side = "IN_CLOUD", text = card)), deviceStore = store, jobStore = jobs)
        try {
            first.core.start()
            first.core.startClaim("2026-11-10", "hurricane", "USD", 2, "house")
            first.core.savePrivate { it.copy(consent = Consent(cloudHelpOn = true, adult = "yes", currentCountry = "US", updatedAt = "x")) }
            first.core.whatGoesUp.presenter = PreviewPresenter { Decision.SEND }
            assertEquals(SendOut.Queued, first.core.sendBooklet(listOf(SentPage(1, "Section 1. Jewelry is covered up to 1,500 dollars.")), 1, 0, 0, "abc"))
            // The job runs and its result is saved; the app dies before the apply step.
            first.core.queue.runDue(true)
            assertEquals(JobStatus.DONE, jobs.all().single().status)
            assertEquals(0, first.core.workspace.value.ruleCards.size)
        } finally { s1.cancel() }

        val s2 = CoroutineScope(coroutineContext + SupervisorJob())
        val again = DebugWorld(s2, device = FakeDeviceControl(DeviceStatus.UNAVAILABLE), world = FakeWorld(deviceAvailable = false),
            online = false, deviceStore = store, jobStore = jobs)
        try {
            again.core.start()
            assertEquals(1, again.core.workspace.value.ruleCards.size, "the restart applies the saved result, with no signal")
            assertEquals(0, again.engine.calls.size, "no new call")
            assertEquals(emptyList(), jobs.all(), "the job is cleared once applied")
            again.core.runJobsNow()
            assertEquals(1, again.core.workspace.value.ruleCards.size, "once")
        } finally { s2.cancel() }
    }
}
