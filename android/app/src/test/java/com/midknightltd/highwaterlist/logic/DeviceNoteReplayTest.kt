package com.midknightltd.highwaterlist.logic

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

@RunWith(Parameterized::class)
class DeviceNoteReplayTest(private val id: String, private val case: JsonObject) {
    @Before fun setUp() = TestShared.install()

    @Test fun checksDeviceNote() {
        val words = case.getValue("words").jsonPrimitive.content
        val raw = case.getValue("raw").jsonPrimitive.contentOrNull
        if (raw == null) {
            assertEquals(id, true, keepOriginalNote(words))
            return
        }
        val item = case["item"]?.jsonPrimitive?.content ?: "Item"
        val refused = case["refused"]?.jsonPrimitive?.booleanOrNull == true
        val check = checkF3(raw, words, item)
        assertEquals(id, !refused, check.ok)
        if (!refused) assertEquals(id, raw, check.text)
    }

    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun cases(): List<Array<Any>> {
            val fixture = TestShared.fixture("sweep/highwater-raw.json")
            return (TestShared.cases(fixture, "notes") + TestShared.cases(fixture, "noteRules")).map { case ->
                arrayOf(case.getValue("id").jsonPrimitive.content, case)
            }
        }
    }
}
