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
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Spec C R15 (context overflow). On the free tier one prompt over the 250,000 input tokens per minute quota gets HTTP 429
 * RESOURCE_EXHAUSTED, quotaId GenerateContentInputTokensPerModelPerMinute-FreeTier (receipt: kit InputTokensTest.kt). A
 * booklet that big fails after 1 call, as too big, onto the typed manual path, with no rule cards. A small booklet that
 * meets the same 429 is only rate limited and waits. Web: too-big.test.ts.
 */
@RunWith(RobolectricTestRunner::class)
class TooBigTest {
    @BeforeTest fun setUp() = TestShared.install()

    private val body = """Unexpected Response: {"error":{"code":429,"message":"Quota exceeded","status":"RESOURCE_EXHAUSTED","details":[""" +
        """{"@type":"type.googleapis.com/google.rpc.QuotaFailure","violations":[{"quotaMetric":"generativelanguage.googleapis.com/""" +
        """generate_content_free_tier_input_token_count","quotaId":"GenerateContentInputTokensPerModelPerMinute-FreeTier",""" +
        """"quotaDimensions":{"location":"global","model":"gemini-3.5-flash-lite"},"quotaValue":"250000"}]},""" +
        """{"@type":"type.googleapis.com/google.rpc.RetryInfo","retryDelay":"16s"}]}}"""

    private suspend fun TestScope.sendBooklet(chars: Int, block: suspend (DebugWorld, () -> Int) -> Unit) {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val w = DebugWorld(scope, device = FakeDeviceControl(DeviceStatus.UNAVAILABLE), world = FakeWorld(deviceAvailable = false),
            answers = listOf(FakeAnswer(FeatureIds.F4, side = "IN_CLOUD", error = "rate_limited", body = body)))
        try {
            w.core.start()
            w.core.startClaim("2026-11-10", "hurricane", "USD", 2, "house")
            w.core.savePrivate { it.copy(consent = Consent(cloudHelpOn = true, adult = "yes", currentCountry = "US", updatedAt = "x")) }
            w.core.whatGoesUp.presenter = PreviewPresenter { Decision.SEND }
            // Text that does not repeat, so the built PDF cannot squeeze it below the quota (repeated words shrank 800,000 characters to 116 KB).
            val rnd = java.util.Random(15)
            val text = "Section 1. Jewelry is covered up to 1,500 dollars. " + String(CharArray(chars) { "abcdefghijklmnopqrstuvwxyz0123456789 "[rnd.nextInt(37)] })
            assertEquals(SendOut.Queued, w.core.sendBooklet(listOf(SentPage(1, text)), 1, 0, 0, "abc"))
            block(w) { w.engine.calls.count { it.spec.feature == FeatureIds.F4 } }
        } finally { scope.cancel() }
    }

    private suspend fun DebugWorld.passes(n: Int) = repeat(n) {
        env.jobStore.all().forEach { j -> if (j.status == JobStatus.WAITING || j.status == JobStatus.WAITING_QUOTA) env.jobStore.put(j.copy(nextTryAt = 0)) }
        core.queue.runDue(true)
    }

    @Test fun r15ABookletOverTheQuotaFailsAfterOneCallOntoTheManualPath() = runTest {
        sendBooklet(1_200_000) { w, sends ->
            val cards = w.core.cards.size
            w.passes(5)
            val job = w.env.jobStore.all().single()
            assertEquals(1, sends(), "one call, never sent again")
            assertEquals(JobStatus.FAILED to "TOO_BIG", job.status to job.lastError?.uppercase())
            assertTrue(w.core.bookletStatus(w.env.jobStore.all(), true) is BookletStatus.Failed, "the manual path: add your limits by hand")
            assertEquals(cards, w.core.cards.size, "no rule cards")
        }
    }

    @Test fun r15ASmallBookletWithTheSame429IsOnlyRateLimited() = runTest {
        sendBooklet(5_000) { w, _ ->
            w.passes(1)
            val job = w.env.jobStore.all().single()
            assertEquals("RATE_LIMITED", job.lastError?.uppercase())
            assertTrue(job.status != JobStatus.FAILED)
        }
    }
}
