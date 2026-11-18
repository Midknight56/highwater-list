package com.midknightltd.highwaterlist.logic

import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertEquals
import org.junit.BeforeClass
import org.junit.Test

class BytesTest {
    companion object {
        @BeforeClass
        @JvmStatic
        fun setUp() {
            TestShared.install()
        }
    }

    @Test
    fun testBytesTextFixture() {
        val fx = TestShared.fixture("logic/bytes_text.json")
        for (c in TestShared.cases(fx, "cases")) {
            val name = c.getValue("name").jsonPrimitive.content
            val input = c.getValue("input").jsonPrimitive.long
            val expect = c.getValue("expect").jsonPrimitive.content
            assertEquals("Case $name", expect, bytesText(input))
        }
    }
}
