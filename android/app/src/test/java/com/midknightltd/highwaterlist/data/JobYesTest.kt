package com.midknightltd.highwaterlist.data

import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.debug.FakeDeviceControl
import com.midknightltd.highwaterlist.logic.SentPage
import com.midknightltd.highwaterlist.logic.TestShared
import com.midknightltd.highwaterlist.ui.Seed
import com.midknightltd.hybridkit.fake.FakeAnswer
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.gate.DeviceStatus
import com.midknightltd.hybridkit.preview.Decision
import com.midknightltd.hybridkit.preview.PreviewPresenter
import com.midknightltd.hybridkit.queue.JobStatus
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
 * 16.A2, the Signed First queue bug: every send checks consent again, right before it goes. A queued booklet job
 * sends only with its own Send (a grant for its exact content) while the cloud is open. Cloud help off takes the
 * grants back and cancels unsent work; a later yes revives none. A job with no grant never sends.
 */
@RunWith(RobolectricTestRunner::class)
class JobYesTest {
    @BeforeTest fun setUp() = TestShared.install()

    private suspend fun TestScope.world(block: suspend (DebugWorld) -> Unit) {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val w = DebugWorld(scope, device = FakeDeviceControl(DeviceStatus.UNAVAILABLE), world = FakeWorld(deviceAvailable = false),
            answers = listOf(FakeAnswer(feature = FeatureIds.F4, side = "IN_CLOUD", text = """{"cards":[],"more_possible":false}""", times = 5)))
        w.core.start()
        Seed.populated(w.core)
        w.core.savePrivate { it.copy(consent = Consent(cloudHelpOn = true, adult = "yes", currentCountry = "US", updatedAt = "x")) }
        w.core.whatGoesUp.presenter = PreviewPresenter { Decision.SEND }
        assertTrue(w.core.cloudOpen())
        try { block(w) } finally { scope.cancel() }
    }

    private fun DebugWorld.sends() = engine.calls.count { it.spec.feature == FeatureIds.F4 }
    private suspend fun DebugWorld.send() =
        assertEquals(SendOut.Queued, core.sendBooklet(listOf(SentPage(1, "Section 1. Jewelry is covered up to 1,500 dollars.")), 1, 0, 0, "abc"))

    @Test fun withItsOwnSendTheJobSends() = runTest {
        world { w ->
            w.send()
            w.core.runJobsNow()
            assertEquals(1, w.sends())
        }
    }

    @Test fun aJobWhoseYesIsGoneNeverSendsAndFails() = runTest {
        world { w ->
            w.send()
            w.core.savePrivate { it.copy(consent = it.consent!!.copy(fileGrants = emptyList())) }
            w.core.runJobsNow()
            assertEquals(0, w.sends())
            // It fails (the app then clears it); nothing is left waiting to go up.
            assertTrue(w.env.jobStore.all().none { it.status == JobStatus.WAITING || it.status == JobStatus.RUNNING || it.status == JobStatus.WAITING_QUOTA })
        }
    }

    @Test fun cloudHelpOffCancelsUnsentWorkAndALaterYesRevivesNone() = runTest {
        world { w ->
            w.send()
            val job = w.env.jobStore.all().single()
            w.core.setCloudHelp(false)
            testScheduler.advanceUntilIdle()
            assertEquals(emptyList(), w.core.consent.fileGrants)
            assertEquals(emptyList(), w.env.jobStore.all(), "work not yet sent is cancelled")
            // A job that outlived the off (the Signed First case), put back as it was; then a new yes.
            w.env.jobStore.put(job)
            w.core.setCloudHelp(true)
            w.core.onSignal()
            w.core.runJobsNow()
            assertEquals(0, w.sends())
        }
    }

    @Test fun aSignalWithTheCloudClosedSendsNothing() = runTest {
        world { w ->
            w.send()
            w.core.savePrivate { it.copy(consent = it.consent!!.copy(cloudHelpOn = false)) }
            w.core.onSignal()
            w.core.runJobsNow()
            assertEquals(0, w.sends())
        }
    }

    @Test fun anApprovedJobIsStillApprovedAfterARestart() = runTest {
        val f = java.io.File(kotlin.io.path.createTempDirectory().toFile(), "local/jobs.json")
        FileJobStore(f).put(com.midknightltd.hybridkit.queue.CloudJob(id = "j1", kind = BOOKLET_JOB, status = JobStatus.WAITING, payloadRef = "work/j1/payload.json",
            deviceId = "d", createdAt = 1, updatedAt = 1, approved = true))
        FileJobStore(f).put(com.midknightltd.hybridkit.queue.CloudJob(id = "j2", kind = BOOKLET_JOB, status = JobStatus.WAITING, deviceId = "d", createdAt = 2, updatedAt = 2))
        val back = FileJobStore(f).all().associate { it.id to it.approved }
        assertEquals(mapOf("j1" to true, "j2" to false), back)
    }
}
