package com.midknightltd.highwaterlist.data

import android.graphics.Bitmap
import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.debug.FakeDeviceControl
import com.midknightltd.highwaterlist.logic.TestShared
import com.midknightltd.hybridkit.core.Mode
import com.midknightltd.hybridkit.core.Side
import com.midknightltd.hybridkit.fake.FakeAnswer
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.gate.DeviceStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@RunWith(RobolectricTestRunner::class)
class PhoneBankTest {
    @BeforeTest fun setUp() = TestShared.install()

    @Test fun damageNotes() = runTest {
        for (case in cases("note")) {
            val input = case.getValue("input").jsonObject
            val expected = case.getValue("expect").jsonObject
            replay(case, FeatureIds.F3) { w, label ->
                val item = Item(id = "sweep-item", roomId = "sweep-room", name = input.text("item"),
                    createdAt = "2026-11-26T12:00:00Z", updatedAt = "2026-11-26T12:00:00Z")
                assertEquals(
                    NoteOut(expected.text("text"), expected.side(), expected.why()),
                    w.core.writeNote(item, input.text("words")),
                    label,
                )
            }
        }
    }

    @Test fun letters() = runTest {
        for (case in cases("letter")) {
            val input = case.getValue("input").jsonObject
            val expected = case.getValue("expect").jsonObject
            replay(case, FeatureIds.F6) { w, label ->
                val out = w.core.writeLetter(LetterIn(input.text("cause"),
                    input.getValue("asks").jsonArray.map { it.jsonPrimitive.content },
                    input.flag("has_estimates"), input.flag("has_over_limit")))
                assertEquals(expected.text("body"), out.body, label)
                assertEquals(expected.side(), out.side, label)
                assertEquals(expected.flag("builtin"), out.builtin, label)
                assertEquals(expected.why(), out.why, label)
            }
        }
    }

    @Test fun policyPageRefusals() = runTest {
        for (case in cases("page")) {
            assertEquals(JsonNull, case.getValue("expect"))
            replay(case, FeatureIds.F5) { w, label ->
                val image = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
                assertNull(w.core.readPage(image, 64), label)
            }
        }
    }

    private fun cases(read: String) = TestShared.cases(TestShared.fixture("phone-bank/$read.json"), "cases")
    private fun JsonObject.text(key: String) = getValue(key).jsonPrimitive.content
    private fun JsonObject.flag(key: String) = getValue(key).jsonPrimitive.boolean
    private fun JsonObject.side() = getValue("side").jsonPrimitive.contentOrNull?.let { Side.valueOf(it.uppercase()) }
    private fun JsonObject.why() = get("why")?.jsonPrimitive?.content?.let { Why.valueOf(it.uppercase()) }

    private suspend fun TestScope.replay(case: JsonObject, feature: String, check: suspend (DebugWorld, String) -> Unit) {
        val raw = case.getValue("raw").jsonArray.map { it.jsonPrimitive.content }
        val answers = when (case["error"]?.jsonPrimitive?.content) {
            null -> raw.map { FakeAnswer(feature, text = it, times = 1) }
            "policy_refusal" -> listOf(FakeAnswer(feature, error = "guardrail", times = 1))
            else -> error("Unknown phone error in ${case.text("id")}")
        }
        val count = case["calls"]?.jsonPrimitive?.int ?: answers.size
        val label = "${case.text("id")}: $raw"
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        try {
            val w = DebugWorld(scope, device = FakeDeviceControl(DeviceStatus.AVAILABLE),
                world = FakeWorld(deviceAvailable = true, online = false), answers = answers, online = false)
            w.core.start()
            check(w, label)
            assertEquals(List(count) { feature to Mode.ONLY_ON_DEVICE },
                w.engine.calls.map { it.spec.feature to it.spec.mode }, label)
        } finally {
            scope.cancel()
        }
    }
}
