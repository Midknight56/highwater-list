package com.midknightltd.highwaterlist.data

import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.debug.FakeDeviceControl
import com.midknightltd.highwaterlist.logic.SentPage
import com.midknightltd.highwaterlist.logic.TestShared
import com.midknightltd.highwaterlist.ui.Seed
import com.midknightltd.hybridkit.core.Side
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
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Spec A rows that had a web test and no Android test (HW-ACCEPTANCE-2026-11-18). */
@RunWith(RobolectricTestRunner::class)
class AcceptanceRowsTest {
    @BeforeTest fun setUp() = TestShared.install()

    private suspend fun TestScope.world(answers: List<FakeAnswer> = emptyList(), block: suspend (DebugWorld) -> Unit) {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val w = DebugWorld(scope, device = FakeDeviceControl(DeviceStatus.UNAVAILABLE), world = FakeWorld(deviceAvailable = false), answers = answers)
        w.core.start()
        Seed.populated(w.core)
        w.core.whatGoesUp.presenter = PreviewPresenter { Decision.SEND }
        try { block(w) } finally { scope.cancel() }
    }

    /** R12: a price range arrives after the person confirmed a price: their price stays, the range is skipped. */
    @Test fun r12ALateRangeNeverReplacesAConfirmedPrice() = runTest {
        world { w ->
            val row = w.core.items.first().copy(priceState = "none", unitPriceMinor = null, estLowMinor = null, estHighMinor = null)
            assertTrue(w.core.saveItem(row))
            val asked = listOf(w.core.workspace.value.items.getValue(row.id))
            assertTrue(w.core.saveItem(asked[0].copy(priceState = "confirmed", unitPriceMinor = 12500)))
            val out = PricesOut(mapOf(row.id to PriceRangeOut(2000, 4000, Side.CLOUD)), emptyList())
            assertEquals(1, w.core.applyPrices(asked, out), "the late range is skipped")
            val now = w.core.workspace.value.items.getValue(row.id)
            assertEquals("confirmed" to 12500L, now.priceState to now.unitPriceMinor)
            assertNull(now.estLowMinor)
        }
    }

    /** T39: 3 rows asked; one renamed and one deleted before the answer: only the unchanged row gets its range. */
    @Test fun t39PriceRangesLandOnlyOnRowsThatDidNotChange() = runTest {
        world { w ->
            val three = w.core.items.take(3).map { it.copy(priceState = "none", unitPriceMinor = null, estLowMinor = null, estHighMinor = null) }
            three.forEach { assertTrue(w.core.saveItem(it)) }
            val asked = three.map { w.core.workspace.value.items.getValue(it.id) }
            assertTrue(w.core.saveItem(asked[0].copy(name = "Renamed lamp")))
            assertTrue(w.core.deleteItem(asked[1]))
            val out = PricesOut(asked.associate { it.id to PriceRangeOut(1000, 2000, Side.CLOUD) }, emptyList())

            assertEquals(2, w.core.applyPrices(asked, out), "two rows changed, so the note says Some items changed")
            val items = w.core.workspace.value.items
            assertEquals("Renamed lamp", items.getValue(asked[0].id).name, "the new name stays")
            assertEquals("none", items.getValue(asked[0].id).priceState, "the renamed row keeps No price")
            assertNull(items[asked[1].id], "the deleted row does not come back")
            assertEquals("estimate", items.getValue(asked[2].id).priceState)
            assertEquals(1000L, items.getValue(asked[2].id).estLowMinor)
        }
    }

    /** T33: cloud help off, online, no device model: F2 plain row, F4 makes no job, F6 the built in letter, no call. */
    @Test fun t33CloudHelpOffMakesNoCallForF2F4OrF6() = runTest {
        val cloud = listOf(FeatureIds.F2, FeatureIds.F4, FeatureIds.F6).map { FakeAnswer(feature = it, side = "IN_CLOUD", text = "{}", times = 0) }
        world(cloud) { w ->
            w.core.savePrivate { it.copy(consent = Consent(cloudHelpOn = false, adult = "yes", currentCountry = "US", updatedAt = "x")) }
            assertTrue(w.core.online)

            val line = w.core.readLine("chair")
            assertTrue(line.plain)
            assertEquals(SendOut.Closed, w.core.sendBooklet(listOf(SentPage(1, "Section 1. Jewelry is covered up to 1,500 dollars.")), 1, 0, 0, "abc"))
            assertTrue(w.env.jobStore.all().isEmpty(), "F4 makes no job")
            val letter = w.core.writeLetter(LetterIn("a hurricane", listOf("advance"), hasEstimates = false, hasOverLimit = false))
            assertTrue(letter.builtin, "F6 gives the built in letter")
            assertEquals(0, w.engine.calls.size, "zero calls to the AI endpoint")
        }
    }
}
