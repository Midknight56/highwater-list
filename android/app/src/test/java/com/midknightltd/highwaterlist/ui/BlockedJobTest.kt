package com.midknightltd.highwaterlist.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.midknightltd.highwaterlist.data.BOOKLET_JOB
import com.midknightltd.highwaterlist.data.BookletStatus
import com.midknightltd.highwaterlist.data.Consent
import com.midknightltd.highwaterlist.data.FeatureIds
import com.midknightltd.highwaterlist.data.SendOut
import com.midknightltd.highwaterlist.data.bookletStatus
import com.midknightltd.highwaterlist.data.runJobsNow
import com.midknightltd.highwaterlist.data.sendBooklet
import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.debug.FakeDeviceControl
import com.midknightltd.highwaterlist.logic.SentPage
import com.midknightltd.highwaterlist.logic.TestShared
import com.midknightltd.hybridkit.fake.FakeAnswer
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.gate.DeviceStatus
import com.midknightltd.hybridkit.preview.Decision
import com.midknightltd.hybridkit.preview.PreviewPresenter
import com.midknightltd.hybridkit.queue.CloudJob
import com.midknightltd.hybridkit.queue.JobStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Kit ac38d71 (V48): a booklet job still refused by sign in or App Check after one refresh ends BLOCKED, with no try
 * counted. The app asks the person to sign in again, with Try now, on S11 and S22; Try now runs it again.
 */
@RunWith(RobolectricTestRunner::class)
class BlockedJobTest {
    @get:Rule val rule = createComposeRule()

    @Before fun setUp() { TestShared.install() }

    private var refreshes = 0

    private fun world(answers: List<FakeAnswer> = emptyList()): DebugWorld {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main), device = FakeDeviceControl(DeviceStatus.UNAVAILABLE),
            world = FakeWorld(deviceAvailable = false), answers = answers, refreshAppCheck = { refreshes++ })
        runBlocking { w.core.start() }
        Seed.populated(w.core)
        w.core.savePrivate { it.copy(consent = Consent(cloudHelpOn = true, adult = "yes", currentCountry = "US", updatedAt = "x")) }
        w.core.whatGoesUp.presenter = PreviewPresenter { Decision.SEND }
        return w
    }

    private fun blocked(w: DebugWorld): CloudJob {
        val j = CloudJob(id = "b1", kind = BOOKLET_JOB, status = JobStatus.BLOCKED, payloadRef = "work/b1/payload.json", deviceId = "debug-device",
            createdAt = 1, updatedAt = 1, approved = true, lastError = "unauthenticated")
        runBlocking { w.env.jobStore.put(j) }
        return j
    }

    @Test fun aJobStillRefusedAfterOneRefreshEndsBlocked() {
        val w = world(listOf(FakeAnswer(feature = FeatureIds.F4, side = "IN_CLOUD", error = "unauthenticated", http = 401, times = 0)))
        runBlocking {
            assertEquals(SendOut.Queued, w.core.sendBooklet(listOf(SentPage(1, "Section 1. Jewelry is covered up to 1,500 dollars.")), 1, 0, 0, "abc"))
            w.core.runJobsNow()
        }
        val job = runBlocking { w.env.jobStore.all() }.single()
        assertEquals(JobStatus.BLOCKED, job.status)
        assertEquals(1, refreshes, "App Check is refreshed once before the job is tried again")
        assertEquals(2, w.engine.calls.count { it.spec.feature == FeatureIds.F4 }, "the first try and the one after the refresh")
        assertTrue(w.core.bookletStatus(runBlocking { w.env.jobStore.all() }, true) is BookletStatus.Blocked)
    }

    @Test fun theLedgerAsksToSignInAgainWithTryNow() {
        val w = world()
        blocked(w)
        rule.setContent { HighwaterListApp(core = w.core, initialScreen = Screen.LedgerScreen) }
        rule.waitForIdle()
        rule.onNodeWithText(S("ledger.blocked"), useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText(S("ledger.try_now"), useUnmergedTree = true).performScrollTo().performClick()
        rule.waitForIdle()
        assertTrue(runBlocking { w.env.jobStore.all() }.none { it.status == JobStatus.BLOCKED }, "Try now runs it again")
    }

    @Test fun theBookletLineAsksToSignInAgainWithTryNow() {
        val w = world()
        blocked(w)
        rule.setContent { HighwaterListApp(core = w.core, initialScreen = Screen.Main(MainTab.Policy)) }
        rule.waitForIdle()
        rule.onNodeWithText(S("ledger.blocked"), useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        rule.onNodeWithTag("booklet-try-now", useUnmergedTree = true).performScrollTo().performClick()
        rule.waitForIdle()
        assertTrue(runBlocking { w.env.jobStore.all() }.none { it.status == JobStatus.BLOCKED })
    }
}
