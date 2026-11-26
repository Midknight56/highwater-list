package com.midknightltd.highwaterlist.data

import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.debug.FakeDeviceControl
import com.midknightltd.highwaterlist.logic.Shared
import com.midknightltd.highwaterlist.logic.TestShared
import com.midknightltd.highwaterlist.logic.builtinBody
import com.midknightltd.hybridkit.core.Side
import com.midknightltd.hybridkit.fake.FakeAnswer
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.gate.DeviceStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

@RunWith(RobolectricTestRunner::class)
class SweepReplayTest {
    @BeforeTest fun setUp() = TestShared.install()

    @Test fun recordedNotes() = runTest {
        for (case in cases("notes")) {
            val id = case.text("id")
            val item = Item(id = "i", roomId = "r", name = case.text("item"), createdAt = "x", updatedAt = "x")
            val words = case.text("words")
            val raw = case.getValue("raw").jsonPrimitive.contentOrNull
            replay(FeatureIds.F3, raw.orEmpty()) { w ->
                val refused = case["refused"]?.jsonPrimitive?.content == "true"
                val expected = when {
                    raw == null -> NoteOut(words, null)
                    refused -> NoteOut(words, null, Why.CHECKS)
                    else -> NoteOut(raw, Side.DEVICE)
                }
                val out = w.core.writeNote(item, words)
                assertEquals(expected, out, id)
                assertEquals(if (raw == null) 0 else 1, w.engine.calls.count { it.spec.feature == FeatureIds.F3 }, id)
            }
        }
    }

    @Test fun recordedLetterOpenings() = runTest {
        val body = builtinBody(Shared.text("tables/letter_builtin.txt"), false, emptyList())
        for (case in cases("letters")) {
            val id = case.text("id")
            val raw = case.text("raw")
            val input = LetterIn(case.text("cause"), emptyList(), hasEstimates = false, hasOverLimit = false)
            replay(FeatureIds.F6, raw) { w ->
                val out = w.core.writeLetter(input)
                assertEquals("$raw\n\n$body", out.body, id)
                assertEquals(Side.DEVICE, out.side, id)
                assertFalse(out.builtin, id)
            }
        }
    }

    private fun cases(group: String) = TestShared.cases(TestShared.fixture("sweep/highwater-raw.json"), group)

    private fun JsonObject.text(key: String) = getValue(key).jsonPrimitive.content

    private suspend fun TestScope.replay(feature: String, raw: String, check: suspend (DebugWorld) -> Unit) {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        try {
            val w = DebugWorld(
                scope,
                device = FakeDeviceControl(DeviceStatus.AVAILABLE),
                world = FakeWorld(deviceAvailable = true),
                answers = listOf(FakeAnswer(feature, side = "ON_DEVICE", text = raw)),
            )
            w.core.start()
            check(w)
        } finally {
            scope.cancel()
        }
    }
}
