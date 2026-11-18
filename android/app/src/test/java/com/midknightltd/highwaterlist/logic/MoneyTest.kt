package com.midknightltd.highwaterlist.logic

import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.longOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test

class MoneyTest {
    companion object {
        @BeforeClass
        @JvmStatic
        fun setUp() {
            TestShared.install()
        }
    }

    @Test
    fun testMoneyParseFixture() {
        val fx = TestShared.fixture("logic/money_parse.json")
        for (c in TestShared.cases(fx, "cases")) {
            val name = c.getValue("name").jsonPrimitive.content
            val input = c.getValue("input").jsonObject
            val text = input.getValue("text").jsonPrimitive.content
            val places = input.getValue("places").jsonPrimitive.int
            val expectElem = c.getValue("expect").jsonPrimitive
            val expect = expectElem.longOrNull

            val r = parseMoney(text, places)
            val actual = if (r.ok) r.minor else null
            assertEquals("Case $name", expect, actual)
        }
    }

    @Test
    fun testCapsJourney() {
        val fx = TestShared.fixture("journeys/R17.json")
        val data = fx.getValue("data").jsonObject
        val unit = data.getValue("unit").jsonPrimitive.long
        val qty = data.getValue("qty").jsonPrimitive.long
        val rows = data.getValue("rows").jsonPrimitive.long
        val expect = data.getValue("expect").jsonPrimitive.long

        val total = rows * qty * unit
        assertEquals(expect, total)
        assertEquals(unit, UNIT_MAX)
        assertEquals(qty, QTY_MAX)
        assertEquals(rows, ROWS_MAX)
        assertEquals(expect, CLAIM_MAX)
        assertFalse(parseMoney((unit + 1).toString(), 0).ok)
    }

    @Test
    fun testMoneyJourneys() {
        val r18 = TestShared.fixture("journeys/R18.json").getValue("data").jsonObject
        for (item in r18.getValue("cases").jsonArray) {
            val arr = item.jsonArray
            val t = arr[0].jsonPrimitive.content
            val p = arr[1].jsonPrimitive.int
            val exp = arr[2].jsonPrimitive.longOrNull
            val r = parseMoney(t, p)
            assertEquals("R18: $t", exp, if (r.ok) r.minor else null)
        }

        val r19 = TestShared.fixture("journeys/R19.json").getValue("data").jsonObject
        for (item in r19.getValue("cases").jsonArray) {
            val arr = item.jsonArray
            val t = arr[0].jsonPrimitive.content
            val p = arr[1].jsonPrimitive.int
            val exp = arr[2].jsonPrimitive.longOrNull
            val r = parseMoney(t, p)
            assertEquals("R19: $t", exp, if (r.ok) r.minor else null)
        }
    }

    @Test
    fun testPlainAmount() {
        assertEquals("450.00", plainAmount(45000L, 2))
        assertEquals("0", plainAmount(0L, 0))
        assertEquals("0.00", plainAmount(0L, 2))
        assertEquals("-12.50", plainAmount(-1250L, 2))
    }

    @Test
    fun testMajorToMinor() {
        assertEquals(10000L, majorToMinor(100L, 2))
        assertNull(majorToMinor(0L, 2))
        assertNull(majorToMinor(1000000000L, 2))
    }
}
