package com.midknightltd.highwaterlist.logic

import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.BeforeClass
import org.junit.Test

class NamesTest {
    companion object {
        @BeforeClass
        @JvmStatic
        fun setUp() {
            TestShared.install()
        }
    }

    @Test
    fun testNormalNameFixture() {
        val fx = TestShared.fixture("logic/normal_name.json")
        for (c in TestShared.cases(fx, "cases")) {
            val name = c.getValue("name").jsonPrimitive.content
            val input = c.getValue("input").jsonPrimitive.content
            val exp = c.getValue("expect").jsonPrimitive.content
            assertEquals("Case $name", exp, normal(input))
        }
    }

    @Test
    fun testDoublesFixture() {
        val fx = TestShared.fixture("logic/doubles.json")
        for (c in TestShared.cases(fx, "cases")) {
            val name = c.getValue("name").jsonPrimitive.content
            val input = c.getValue("input").jsonObject
            val a = input.getValue("a").jsonPrimitive.content
            val b = input.getValue("b").jsonPrimitive.content
            val sameRoom = input.getValue("same_room").jsonPrimitive.boolean
            val exp = c.getValue("expect").jsonPrimitive.boolean
            assertEquals("Case $name", exp, isDoublePair(a, b, sameRoom))
        }
    }

    @Test
    fun testFindPairs() {
        val rows = listOf(
            SimpleDoubleRow(id = "1", room_id = "r1", name = "Sofa", confirmed = true),
            SimpleDoubleRow(id = "2", room_id = "r1", name = "sofas", confirmed = true),
            SimpleDoubleRow(id = "3", room_id = "r2", name = "sofa", confirmed = true),
        )
        val pairs = findPairs(rows)
        assertEquals(1, pairs.size)
        assertEquals("1", pairs[0].first.id)
        assertEquals("2", pairs[0].second.id)
    }
}
