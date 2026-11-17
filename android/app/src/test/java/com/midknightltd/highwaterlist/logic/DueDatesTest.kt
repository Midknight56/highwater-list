package com.midknightltd.highwaterlist.logic

import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.longOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.BeforeClass
import org.junit.Test

class DueDatesTest {
    companion object {
        @BeforeClass
        @JvmStatic
        fun setUp() {
            TestShared.install()
        }
    }

    @Test
    fun testDueDatesFixture() {
        val fx = TestShared.fixture("logic/due_dates.json")
        for (c in TestShared.cases(fx, "cases")) {
            val name = c.getValue("name").jsonPrimitive.content
            val input = c.getValue("input").jsonObject
            val dateMode = input["date_mode"]?.jsonPrimitive?.content
            val start = input["start"]?.jsonPrimitive?.content
            val days = input["days"]?.jsonPrimitive?.longOrNull
            val exactDueDate = input["exact_due_date"]?.jsonPrimitive?.content
            val today = input.getValue("today").jsonPrimitive.content

            val dueInput = DueInput(
                date_mode = if (dateMode == "null") null else dateMode,
                start = if (start == "null") null else start,
                days = days,
                exact_due_date = if (exactDueDate == "null") null else exactDueDate,
            )
            val exp = c.getValue("expect").jsonObject
            val expDue = exp["due"]?.jsonPrimitive?.content
            val expWords = exp.getValue("words").jsonPrimitive.content

            val r = dueFor(dueInput, today)
            val expectedDue = if (expDue == "null" || expDue == null) null else expDue
            assertEquals("due: $name", expectedDue, r.due)
            assertEquals("words: $name", expWords, r.words)
        }
    }

    @Test
    fun testDueToneFixture() {
        val fx = TestShared.fixture("logic/due_tone.json")
        for (c in TestShared.cases(fx, "cases")) {
            val name = c.getValue("name").jsonPrimitive.content
            val input = c.getValue("input").jsonObject
            val left = input.getValue("left").jsonPrimitive.long
            val exp = c.getValue("expect").jsonPrimitive.content
            assertEquals("Case $name", exp, dueTone(left))
        }
    }
}
