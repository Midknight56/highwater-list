package com.midknightltd.highwaterlist.data

import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.debug.FakeDeviceControl
import com.midknightltd.highwaterlist.logic.TestShared
import com.midknightltd.highwaterlist.logic.Shared
import com.midknightltd.highwaterlist.logic.builtinBody
import com.midknightltd.highwaterlist.ui.Seed
import com.midknightltd.hybridkit.fake.FakeAnswer
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.gate.DeviceStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Spec C R33: the model's letter holds a slot the app does not know, or bare digits; or the person presses Stop before
 * the letter is checked. No invalid letter is ever final, and no stopped answer is saved.
 */
@RunWith(RobolectricTestRunner::class)
class LetterRejectTest {
    @BeforeTest fun setUp() = TestShared.install()

    private fun letter(extra: String) = "I am writing about the loss at my home. With this letter I am sending an itemized list of " +
        "{{ITEM_COUNT}} items that were damaged or lost.\n\nThe confirmed total is {{TOTAL_CONFIRMED}}. $extra Please tell me " +
        "the next steps for this claim and when an adjuster can visit.\n\nThank you for your help with this."

    private val input = LetterIn("flood", listOf("adjuster_visit"), hasEstimates = false, hasOverLimit = false)

    private suspend fun TestScope.world(answers: List<FakeAnswer>, block: suspend (DebugWorld) -> Unit) {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val w = DebugWorld(scope, device = FakeDeviceControl(DeviceStatus.AVAILABLE), world = FakeWorld(deviceAvailable = true), answers = answers)
        try {
            w.core.start()
            Seed.populated(w.core)
            block(w)
        } finally { scope.cancel() }
    }

    @Test fun r33AnUnknownSlotNeverBecomesTheLetter() = runTest {
        val bad = letter("My claim number is {{CLAIM_NUMBER}}.")
        world(listOf(FakeAnswer(FeatureIds.F6, text = bad))) { w ->
            val out = w.core.writeLetter(input)
            assertTrue(out.builtin, "the standard letter, not the model's")
            assertEquals(Why.CHECKS, out.why)
            assertFalse("CLAIM_NUMBER" in out.body)
            assertTrue(w.engine.calls.count { it.spec.feature == FeatureIds.F6 } >= 1)
        }
    }

    @Test fun r33LiteralDigitsNeverBecomeTheLetter() = runTest {
        val bad = letter("I lost 14 items worth 2300 dollars.")
        world(listOf(FakeAnswer(FeatureIds.F6, text = bad))) { w ->
            val out = w.core.writeLetter(input)
            assertTrue(out.builtin, "the standard letter, not the model's")
            assertFalse("2300" in out.body || "14 items" in out.body)
        }
    }

    @Test fun r33AGoodOpeningIsKeptAboveTheStandardLetter() = runTest {
        val good = "Please help me with my claim after the flood."
        world(listOf(FakeAnswer(FeatureIds.F6, text = good))) { w ->
            val out = w.core.writeLetter(input)
            assertFalse(out.builtin)
            assertEquals("$good\n\n" + builtinBody(Shared.text("tables/letter_builtin.txt"), input.hasEstimates, input.asks), out.body)
        }
    }

    @Test fun r33StopBeforeTheCheckSavesNothing() = runTest {
        val good = "Please help me with my claim after the flood."
        world(listOf(FakeAnswer(FeatureIds.F6, text = good, delayMs = 60_000))) { w ->
            var out: LetterOut? = null
            val run = launch { out = w.core.writeLetter(input); w.core.saveLetter(out!!.body, input.asks, origin = "model", model = out!!.model) }
            advanceTimeBy(1_000)
            assertTrue(w.engine.calls.any { it.spec.feature == FeatureIds.F6 }, "the model was asked")
            run.cancel() // Stop
            advanceUntilIdle()
            assertNull(out, "no answer came back")
            assertNull(w.core.privateData.value.letter, "no letter saved")
        }
    }
}
