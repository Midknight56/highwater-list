package com.midknightltd.highwaterlist.data

import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.debug.FakeDeviceControl
import com.midknightltd.highwaterlist.logic.SentPage
import com.midknightltd.highwaterlist.logic.TestShared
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
 * Spec A R05 (S13): a PDF page flagged "Looks personal" that is ticked back in anyway keeps Send off. The send step
 * scans every page again with the personal page values, not only the screen; a page with none of them still goes.
 */
@RunWith(RobolectricTestRunner::class)
class FlaggedPageTest {
    @BeforeTest fun setUp() = TestShared.install()

    private var asked = 0

    private suspend fun TestScope.world(block: suspend (DebugWorld) -> Unit) {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val w = DebugWorld(scope, device = FakeDeviceControl(DeviceStatus.UNAVAILABLE), world = FakeWorld(deviceAvailable = false))
        w.core.start()
        w.core.startClaim("2026-11-10", "hurricane", "USD", 2, "house")
        w.core.savePrivate { it.copy(consent = Consent(cloudHelpOn = true, adult = "yes", currentCountry = "US", updatedAt = "x")) }
        w.core.savePage(PersonalPage(policyNumber = "HX-4471-0092", updatedAt = "x"))
        w.core.whatGoesUp.presenter = PreviewPresenter { asked++; Decision.SEND }
        try { block(w) } finally { scope.cancel() }
    }

    @Test fun r05AFlaggedPageTickedBackInIsNotSent() = runTest {
        world { w ->
            val pages = listOf(SentPage(1, "Section 1. Jewelry is covered up to 1,500 dollars."), SentPage(2, "Policy number HX-4471-0092. Named insured."))
            assertEquals(SendOut.NotSent, w.core.sendBooklet(pages, 2, 0, 0, "abc"))
            assertEquals(0, asked, "the sheet is not even shown")
            assertEquals(emptyList(), w.env.jobStore.all())
        }
    }

    @Test fun r05ControlPagesWithNoPersonalValueAreSent() = runTest {
        world { w ->
            assertEquals(SendOut.Queued, w.core.sendBooklet(listOf(SentPage(1, "Section 1. Jewelry is covered up to 1,500 dollars.")), 1, 0, 0, "abc"))
            assertEquals(1, w.env.jobStore.all().size)
        }
    }
}
