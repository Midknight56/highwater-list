package com.midknightltd.highwaterlist.data

import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.logic.TestShared
import com.midknightltd.hybridkit.preview.Decision
import com.midknightltd.hybridkit.preview.Payload
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Two cloud asks at once (a typed line and a damage note): the What goes up sheet shows one at a time, the second
 * waits its turn, and both get their answer. Before, the second overwrote the first, and the first waited forever.
 */
@RunWith(RobolectricTestRunner::class)
class TwoSheetsTest {
    @BeforeTest fun setUp() = TestShared.install()

    @Test fun twoAsksAtOnceShowOneSheetAtATimeAndBothEnd() = runTest {
        val w = DebugWorld(backgroundScope)
        val presenter = w.core.whatGoesUp.presenter!!
        val line = async { presenter.present(Payload(FeatureIds.F2, "a lamp")) }
        val note = async { presenter.present(Payload(FeatureIds.F3, "water to the knee")) }
        runCurrent()

        val first = w.core.sheetFlow.value!!
        assertEquals(FeatureIds.F2, first.payload.feature, "the first ask shows first")
        first.answer.complete(Decision.SEND)
        runCurrent()

        val second = w.core.sheetFlow.value
        assertEquals(FeatureIds.F3, second?.payload?.feature, "the second ask shows after the first ends")
        second!!.answer.complete(Decision.NOT_NOW)

        assertEquals(Decision.SEND, withTimeoutOrNull(5_000) { line.await() }, "the line gets its answer")
        assertEquals(Decision.NOT_NOW, withTimeoutOrNull(5_000) { note.await() }, "the note gets its answer")
        runCurrent()
        assertEquals(null, w.core.sheetFlow.value, "no sheet is left open")
    }
}
