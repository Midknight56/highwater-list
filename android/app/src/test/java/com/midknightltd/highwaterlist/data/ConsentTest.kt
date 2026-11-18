package com.midknightltd.highwaterlist.data

import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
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
 * Every cloud side call asks first. With the cloud open, no model on the device and no standing yes, each feature
 * shows the What goes up sheet; Not now sends nothing (no model call, no queued job). F5 never goes to the cloud.
 */
@RunWith(RobolectricTestRunner::class)
class ConsentTest {
    @BeforeTest fun setUp() {
        TestShared.install()
        com.tom_roush.pdfbox.android.PDFBoxResourceLoader.init(ApplicationProvider.getApplicationContext())
    }

    private val asked = mutableListOf<String>()

    /** Every feature has a cloud answer ready, so a call that skipped the sheet would succeed and be counted. */
    private fun cloudAnswers() = listOf(FeatureIds.F1, FeatureIds.F2, FeatureIds.F3, FeatureIds.F4, FeatureIds.F6, FeatureIds.F7, FeatureIds.F8)
        .map { FakeAnswer(feature = it, side = "IN_CLOUD", text = "{}", times = 5) }

    private suspend fun TestScope.world(block: suspend (DebugWorld) -> Unit) {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val w = DebugWorld(scope, device = FakeDeviceControl(DeviceStatus.UNAVAILABLE), world = FakeWorld(deviceAvailable = false), answers = cloudAnswers())
        w.core.start()
        Seed.populated(w.core)
        w.core.savePrivate { it.copy(consent = Consent(cloudHelpOn = true, adult = "yes", currentCountry = "US", textFeatures = emptyList(), updatedAt = "x")) }
        w.core.whatGoesUp.presenter = PreviewPresenter { p -> asked += p.feature; Decision.NOT_NOW }
        assertTrue(w.core.cloudOpen(), "the cloud is open, so only the sheet stands between the call and the cloud")
        try { block(w) } finally { scope.cancel() }
    }

    private fun DebugWorld.noCalls() = assertEquals(emptyList(), engine.calls.map { it.spec.feature }, "nothing is sent after Not now")

    private fun DebugWorld.item() = core.workspace.value.confirmedItems.first()

    @Test fun f1PhotoAsksFirst() = runTest {
        world { w ->
            val out = w.core.readPhoto(Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888), 1000, "kitchen", cloud = true)
            assertEquals(Why.DECLINED, out.why)
            assertEquals(listOf(FeatureIds.F1), asked)
            w.noCalls()
        }
    }

    @Test fun f2LineAsksFirst() = runTest {
        world { w ->
            assertEquals(Why.DECLINED, w.core.readLine("2 bar stools").why)
            assertEquals(listOf(FeatureIds.F2), asked)
            w.noCalls()
        }
    }

    @Test fun f3NoteAsksFirst() = runTest {
        world { w ->
            w.core.writeNote(w.item(), "water to the seat")
            assertEquals(listOf(FeatureIds.F3), asked)
            w.noCalls()
        }
    }

    @Test fun f4BookletAsksFirstAndQueuesNothing() = runTest {
        world { w ->
            val out = w.core.sendBooklet(listOf(SentPage(1, "Section 1. Jewelry is covered up to 1,500 dollars.")), 1, 0, 0, "abc")
            assertEquals(SendOut.NotSent, out)
            assertEquals(listOf(FeatureIds.F4), asked)
            assertEquals(0, w.core.env.jobStore.all().size, "no booklet job waits to go up")
            w.noCalls()
        }
    }

    @Test fun f5PageNeverGoesToTheCloud() = runTest {
        world { w ->
            w.core.readPage(Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888), 1000)
            assertEquals(emptyList(), asked)
            assertTrue(w.engine.calls.none { it.spec.feature == FeatureIds.F5 }, "with no model here, F5 reaches no model at all")
        }
    }

    @Test fun f6LetterAsksFirst() = runTest {
        world { w ->
            val out = w.core.writeLetter(LetterIn("a hurricane", listOf("advance"), hasEstimates = false, hasOverLimit = false))
            assertTrue(out.builtin)
            assertEquals(listOf(FeatureIds.F6), asked)
            w.noCalls()
        }
    }

    @Test fun f7WhatElseAsksFirst() = runTest {
        world { w ->
            w.core.whatElse(w.core.rooms.first(), emptyList(), emptyList())
            assertEquals(listOf(FeatureIds.F7), asked)
            w.noCalls()
        }
    }

    @Test fun f8PricesAskFirst() = runTest {
        world { w ->
            val out = w.core.suggestPrices(listOf(w.item()))
            assertEquals(emptyMap(), out.ranges)
            assertEquals(listOf(FeatureIds.F8), asked)
            w.noCalls()
        }
    }
}
