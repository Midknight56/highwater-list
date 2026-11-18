package com.midknightltd.highwaterlist.logic

import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test

class QuoteCheckTest {
    companion object {
        @BeforeClass
        @JvmStatic
        fun setUp() {
            TestShared.install()
        }
    }

    @Test
    fun testQuoteCheckFixture() {
        val fx = TestShared.fixture("logic/quote_check.json")
        for (c in TestShared.cases(fx, "cases")) {
            val name = c.getValue("name").jsonPrimitive.content
            val input = c.getValue("input").jsonObject
            val pages = input.getValue("pages").jsonArray.map { elem ->
                val obj = elem.jsonObject
                SentPage(
                    page = obj.getValue("page").jsonPrimitive.int,
                    text = obj.getValue("text").jsonPrimitive.content,
                )
            }
            val quote = input.getValue("quote").jsonPrimitive.content
            val amountText = input["amount_text"]?.jsonPrimitive?.content
            val timingText = input["timing_text"]?.jsonPrimitive?.content

            val r = findQuote(
                pages = pages,
                quote = quote,
                amountText = if (amountText == "null") null else amountText,
                timingText = if (timingText == "null") null else timingText,
            )

            val exp = c.getValue("expect").jsonObject
            val expFound = exp.getValue("found").jsonPrimitive.boolean
            assertEquals("found: $name", expFound, r.found)
            if (expFound) {
                assertEquals("page: $name", exp.getValue("page").jsonPrimitive.int, r.page)
                assertEquals("end_page: $name", exp.getValue("end_page").jsonPrimitive.int, r.endPage)
                assertEquals("places: $name", exp.getValue("places").jsonPrimitive.int, r.places)
            }
        }
    }

    @Test
    fun testNumberWordsFixture() {
        val fx = TestShared.fixture("logic/number_words.json")
        for (c in TestShared.cases(fx, "cases")) {
            val name = c.getValue("name").jsonPrimitive.content
            val input = c.getValue("input").jsonPrimitive.content
            val exp = c["expect"]?.jsonPrimitive?.intOrNull
            assertEquals("Case $name", exp, numberFromWords(input))
        }
    }

    @Test
    fun testTimingDaysFixture() {
        val fx = TestShared.fixture("logic/timing_days.json")
        for (c in TestShared.cases(fx, "cases")) {
            val name = c.getValue("name").jsonPrimitive.content
            val input = c.getValue("input").jsonPrimitive.content
            val exp = c.getValue("expect").jsonObject
            val expDays = exp["days"]?.jsonPrimitive?.intOrNull
            val expMode = exp.getValue("date_mode").jsonPrimitive.content

            val r = timingDays(input)
            assertEquals("days: $name", expDays, r.days)
            assertEquals("mode: $name", expMode, r.date_mode)
        }
    }

    @Test
    fun testNumbersIn() {
        assertEquals(listOf(2, 2, 99), numbersIn("microwave 2 years, two bar stools, ninety nine cups"))
        assertEquals(listOf(55, 3), numbersIn("55 inch tv, 3 years old"))
        assertEquals(emptyList<Int>(), numbersIn("sofa"))
    }

    @Test
    fun testBookletCards() {
        val b = TestShared.fixture("review/booklet.json")
        val pages = b.getValue("pages").jsonArray.map { elem ->
            val obj = elem.jsonObject
            SentPage(
                page = obj.getValue("page").jsonPrimitive.int,
                text = obj.getValue("text").jsonPrimitive.content,
            )
        }
        for (elem in b.getValue("cards").jsonArray) {
            val c = elem.jsonObject
            val quote = c.getValue("quote").jsonPrimitive.content
            val amountText = c["amount_text"]?.jsonPrimitive?.content?.takeIf { it != "null" }
            val timingText = c["timing_text"]?.jsonPrimitive?.content?.takeIf { it != "null" }
            val exp = c.getValue("expect").jsonObject
            val expFound = exp.getValue("found").jsonPrimitive.boolean

            val r = findQuote(pages, quote, amountText, timingText)
            assertEquals("booklet found: $quote", expFound, r.found)
            if (expFound) {
                assertEquals("booklet page: $quote", exp.getValue("page").jsonPrimitive.int, r.page)
                if (amountText != null) {
                    val pr = parseMoney(amountText, 2)
                    assertTrue(pr.ok)
                    assertEquals(exp.getValue("amount_minor").jsonPrimitive.long, pr.minor)
                }
                if (timingText != null) {
                    val td = timingDays(timingText)
                    assertEquals(exp["days"]?.jsonPrimitive?.intOrNull, td.days)
                    assertEquals(exp.getValue("date_mode").jsonPrimitive.content, td.date_mode)
                }
            }
        }
    }
}
