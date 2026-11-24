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
 * Spec A R39: a queued cloud job that keeps failing is tried 20 times; attempt 21 runs only after a new explicit action
 * (Try now). Web sets maxAttempts 20; Android's backoff never stopped.
 */
@RunWith(RobolectricTestRunner::class)
class AttemptCapTest {
    @BeforeTest fun setUp() = TestShared.install()

    @Test fun r39TwentyAttemptsThenOnlyAnExplicitRetry() = runTest {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val w = DebugWorld(scope, device = FakeDeviceControl(DeviceStatus.UNAVAILABLE), world = FakeWorld(deviceAvailable = false),
            answers = listOf(FakeAnswer(FeatureIds.F4, side = "IN_CLOUD", error = "timeout")))
        try {
            w.core.start()
            w.core.startClaim("2026-11-10", "hurricane", "USD", 2, "house")
            w.core.savePrivate { it.copy(consent = Consent(cloudHelpOn = true, adult = "yes", currentCountry = "US", updatedAt = "x")) }
            w.core.whatGoesUp.presenter = PreviewPresenter { Decision.SEND }
            assertEquals(SendOut.Queued, w.core.sendBooklet(listOf(SentPage(1, "Section 1. Jewelry is covered up to 1,500 dollars.")), 1, 0, 0, "abc"))
            fun sends() = w.engine.calls.count { it.spec.feature == FeatureIds.F4 }
            repeat(30) {
                val j = w.env.jobStore.all().single()
                if (j.status == JobStatus.WAITING) w.env.jobStore.put(j.copy(nextTryAt = 0))
                w.core.queue.runDue(true)
            }
            // Each attempt tries every model on the list once (a slow model steps down inside the attempt, kit 7847fa1),
            // so the cap is counted in attempts.
            val job = w.env.jobStore.all().single()
            assertEquals(20, job.tries, "attempt 20 is allowed, then it stops")
            assertEquals(JobStatus.FAILED, job.status)
            val capped = sends()
            repeat(3) { w.core.queue.runDue(true) }
            assertEquals(capped, sends(), "nothing more is sent after the cap without Try now")
            w.core.queue.runNow(job.id)
            w.core.queue.runDue(true)
            assertEquals(true, sends() > capped, "attempt 21 needs the explicit Try now")
        } finally { scope.cancel() }
    }
}
