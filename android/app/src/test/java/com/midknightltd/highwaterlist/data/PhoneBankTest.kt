package com.midknightltd.highwaterlist.data

import android.graphics.Bitmap
import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.debug.FakeDeviceControl
import com.midknightltd.highwaterlist.logic.F2Row
import com.midknightltd.highwaterlist.logic.F5Result
import com.midknightltd.highwaterlist.logic.LeftRow
import com.midknightltd.highwaterlist.logic.PageForm
import com.midknightltd.highwaterlist.logic.Pill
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
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.long
import kotlinx.serialization.json.longOrNull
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

    @Test fun lines() = runTest {
        for (case in cases("line")) {
            val input = case.getValue("input").jsonObject
            val expected = case.getValue("expect").jsonObject
            val rows = expected.objects("rows").map {
                F2Row(it.text("name"), it.getValue("qty").jsonPrimitive.long, it.text("cat"),
                    it.getValue("age_years").jsonPrimitive.intOrNull, it.optional("room"), it.optional("room_id"))
            }
            val left = expected.objects("left").map {
                LeftRow(it.text("name"), it.getValue("qty").jsonPrimitive.long,
                    it.getValue("age_years").jsonPrimitive.intOrNull, it.text("why"))
            }
            replay(case, FeatureIds.F2) { w, label ->
                assertEquals(LineOut(rows, expected.side(), expected.flag("plain"), expected.why(), left = left),
                    w.core.readLine(input.text("line")), label)
            }
        }
    }

    @Test fun roomReminders() = runTest {
        for (case in cases("room")) {
            val input = case.getValue("input").jsonObject
            val expected = case.getValue("expect").jsonObject
            val pills = expected.objects("pills").map { Pill(it.text("name"), it.text("source"), it.text("category")) }
            replay(case, FeatureIds.F7) { w, label ->
                val kind = input.text("room")
                val stamp = "2026-11-26T12:00:00Z"
                val room = Room(id = "sweep-room", name = kind, kind = kind, createdAt = stamp, updatedAt = stamp)
                assertEquals(PillsOut(pills, expected.side(), expected.why()),
                    w.core.whatElse(room, input.strings("listed"), emptyList()), label)
            }
        }
    }

    @Test fun policyPages() = runTest {
        for (case in cases("page")) {
            val expected = case.getValue("expect")
            replay(case, FeatureIds.F5) { w, label ->
                val image = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
                val out = w.core.readPage(image, 64)
                if (expected == JsonNull) {
                    assertNull(out, label)
                } else {
                    val fields = expected.jsonObject
                    val form = fields.getValue("form").jsonObject
                    val page = PageForm(form.text("insured_name"), form.text("address"), form.text("policy_number"),
                        form.getValue("contents_limit_minor").jsonPrimitive.longOrNull,
                        form.getValue("deductible_minor").jsonPrimitive.longOrNull,
                        form.optional("period_start"), form.optional("period_end"))
                    assertEquals(F5Result(page, fields.strings("marks")), out, label)
                }
            }
        }
    }

    private fun cases(read: String) = TestShared.cases(TestShared.fixture("phone-bank/$read.json"), "cases")
    private fun JsonObject.text(key: String) = getValue(key).jsonPrimitive.content
    private fun JsonObject.optional(key: String) = getValue(key).jsonPrimitive.contentOrNull
    private fun JsonObject.strings(key: String) = getValue(key).jsonArray.map { it.jsonPrimitive.content }
    private fun JsonObject.objects(key: String) = getValue(key).jsonArray.map { it.jsonObject }
    private fun JsonObject.flag(key: String) = getValue(key).jsonPrimitive.boolean
    private fun JsonObject.side() = getValue("side").jsonPrimitive.contentOrNull?.let { Side.valueOf(it.uppercase()) }
    private fun JsonObject.why() = get("why")?.jsonPrimitive?.content?.let { Why.valueOf(it.uppercase()) }

    private suspend fun TestScope.replay(case: JsonObject, feature: String, check: suspend (DebugWorld, String) -> Unit) {
        val raw = case.strings("raw")
        val typed = feature in setOf(FeatureIds.F2, FeatureIds.F5, FeatureIds.F7)
        val answers = when (case["error"]?.jsonPrimitive?.content) {
            null -> raw.map {
                if (typed) FakeAnswer(feature, obj = Json.parseToJsonElement(it), times = 1)
                else FakeAnswer(feature, text = it, times = 1)
            }
            "policy_refusal" -> listOf(FakeAnswer(feature, error = "guardrail", times = 1))
            else -> error("Unknown phone error in ${case.text("id")}")
        }
        val count = case["calls"]?.jsonPrimitive?.int ?: answers.size
        val label = "${case.text("id")}: $raw"
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        try {
            val w = DebugWorld(scope, device = FakeDeviceControl(DeviceStatus.AVAILABLE),
                world = FakeWorld(deviceAvailable = true, online = false), answers = answers, online = false,
                wrapEngine = { PhoneObjectAnswerTest.PhoneEngine(it) })
            w.core.start()
            check(w, label)
            assertEquals(List(count) { feature to Mode.ONLY_ON_DEVICE },
                w.engine.calls.map { it.spec.feature to it.spec.mode }, label)
        } finally {
            scope.cancel()
        }
    }
}
