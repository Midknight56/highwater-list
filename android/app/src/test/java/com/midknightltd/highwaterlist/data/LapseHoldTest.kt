package com.midknightltd.highwaterlist.data

import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.debug.FakeDeviceControl
import com.midknightltd.highwaterlist.logic.TestShared
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.gate.DeviceStatus
import com.midknightltd.hybridkit.queue.CloudJob
import com.midknightltd.hybridkit.queue.JobStatus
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
 * Spec A R10: the app dies after dispatch with no saved response. The job is held as an uncertain prior attempt: no
 * automatic resend, kept (not cleared as a failed job) and shown, and it keeps its mark across a restart.
 */
@RunWith(RobolectricTestRunner::class)
class LapseHoldTest {
    @BeforeTest fun setUp() = TestShared.install()

    @Test fun r10ALapsedRunIsHeldAsUncertain() = runTest {
        val f = java.io.File(kotlin.io.path.createTempDirectory().toFile(), "local/jobs.json")
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val w = DebugWorld(scope, device = FakeDeviceControl(DeviceStatus.UNAVAILABLE), world = FakeWorld(deviceAvailable = false), jobStore = FileJobStore(f))
        try {
            w.core.start()
            w.core.startClaim("2026-11-10", "hurricane", "USD", 2, "house")
            w.core.savePrivate { it.copy(consent = Consent(cloudHelpOn = true, adult = "yes", currentCountry = "US", updatedAt = "x")) }
            // What the crash leaves: a booklet job still running, its lease run out, no answer saved.
            w.env.jobStore.put(CloudJob(id = "j-r10", kind = BOOKLET_JOB, status = JobStatus.RUNNING, payloadRef = "work/j-r10/payload.json",
                deviceId = "debug-device", createdAt = 1, updatedAt = 1, leaseUntil = 1, tries = 1, approved = true))
            w.core.runJobsNow()
            w.core.applyFinishedBooklets()
            val held = w.env.jobStore.all().single()
            assertEquals(0, w.engine.calls.size, "no automatic resend")
            assertEquals(JobStatus.FAILED to true, held.status to held.uncertain)
            assertEquals(BookletStatus.Uncertain("j-r10"), w.core.bookletStatus(w.env.jobStore.all(), true))
            assertTrue(FileJobStore(f).all().single().uncertain, "the mark survives a restart")
        } finally { scope.cancel() }
    }

    @Test fun r10HeldWhileOfflineToo() = runTest {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val w = DebugWorld(scope, device = FakeDeviceControl(DeviceStatus.UNAVAILABLE), world = FakeWorld(deviceAvailable = false))
        try {
            w.core.start()
            w.env.jobStore.put(CloudJob(id = "j-off", kind = BOOKLET_JOB, status = JobStatus.RUNNING, payloadRef = "work/j-off/payload.json",
                deviceId = "debug-device", createdAt = 1, updatedAt = 1, leaseUntil = 1, tries = 1, approved = true))
            w.setOnline(false)
            w.core.queue.runDue(false)
            val held = w.env.jobStore.all().single()
            assertEquals(JobStatus.FAILED to true, held.status to held.uncertain)
            assertEquals(0, w.engine.calls.size)
        } finally { scope.cancel() }
    }
}
