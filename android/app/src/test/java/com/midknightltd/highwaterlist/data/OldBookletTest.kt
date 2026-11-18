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

/** Spec A R25: a new booklet is in use before the old job ends. The old result adds no cards and keeps the new line. */
@RunWith(RobolectricTestRunner::class)
class OldBookletTest {
    @BeforeTest fun setUp() = TestShared.install()

    private val card = """{"cards":[{"kind":"sub_limit","title":"Jewelry limit","quote":"Jewelry is covered up to 1,500 dollars.","page":1,"amount_text":"1,500 dollars","timing_text":null}],"more_possible":false}"""

    private fun run(answer: FakeAnswer, status: JobStatus) = runTest {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val w = DebugWorld(scope, device = FakeDeviceControl(DeviceStatus.UNAVAILABLE), world = FakeWorld(deviceAvailable = false), answers = listOf(answer))
        try {
            w.core.start()
            w.core.startClaim("2026-11-10", "hurricane", "USD", 2, "house")
            w.core.savePrivate { it.copy(consent = Consent(cloudHelpOn = true, adult = "yes", currentCountry = "US", updatedAt = "x")) }
            w.core.whatGoesUp.presenter = PreviewPresenter { Decision.SEND }
            assertEquals(SendOut.Queued, w.core.sendBooklet(listOf(SentPage(1, "Section 1. Jewelry is covered up to 1,500 dollars.")), 1, 0, 0, "abc"))
            repeat(25) {
                val j = w.env.jobStore.all().single()
                if (j.status == JobStatus.WAITING) w.env.jobStore.put(j.copy(nextTryAt = 0))
                if (j.status == JobStatus.WAITING || j.status == JobStatus.RUNNING) w.core.queue.runDue(true)
            }
            assertEquals(status, w.env.jobStore.all().single().status)
            // A newer booklet went in and finished first.
            val newLine = BookletResult("src-new", 2, 0, pagesSent = 1, at = "x")
            w.core.savePrivate { it.copy(policySource = BookletSource("src-new", 0, 0, 1), bookletResult = newLine) }
            val before = w.core.workspace.value.ruleCards.size
            w.core.applyFinishedBooklets()
            assertEquals(before, w.core.workspace.value.ruleCards.size, "no cards from the old booklet")
            assertEquals(newLine, w.core.privateData.value.bookletResult)
        } finally { scope.cancel() }
    }

    @Test fun r25AnOldResultAddsNothing() = run(FakeAnswer(FeatureIds.F4, side = "IN_CLOUD", text = card), JobStatus.DONE)

    @Test fun r25AnOldFailureDoesNotMarkTheNewBooklet() = run(FakeAnswer(FeatureIds.F4, side = "IN_CLOUD", error = "timeout"), JobStatus.FAILED)
}
