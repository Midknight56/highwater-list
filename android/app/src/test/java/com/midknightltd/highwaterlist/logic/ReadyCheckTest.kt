package com.midknightltd.highwaterlist.logic

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.BeforeClass
import org.junit.Test

class ReadyCheckTest {
    companion object {
        @BeforeClass
        @JvmStatic
        fun setUp() {
            TestShared.install()
        }
    }

    @Test
    fun testReadyCheckFixture() {
        val fx = TestShared.fixture("logic/ready_check.json")
        for (c in TestShared.cases(fx, "cases")) {
            val name = c.getValue("name").jsonPrimitive.content
            val input = c.getValue("input").jsonObject
            val items = input.getValue("items").jsonArray.map { elem ->
                val obj = elem.jsonObject
                val condElem = obj["condition"]
                val condition = if (condElem == null || condElem is JsonNull) null else condElem.jsonPrimitive.content
                SimpleReadyItem(
                    confirmed = obj.getValue("confirmed").jsonPrimitive.boolean,
                    price_state = obj.getValue("price_state").jsonPrimitive.content,
                    price_checked = obj.getValue("price_checked").jsonPrimitive.boolean,
                    age_years = obj["age_years"]?.jsonPrimitive?.intOrNull,
                    condition = condition,
                    photo_ids = obj.getValue("photo_ids").jsonArray.map { it.jsonPrimitive.content },
                )
            }
            val pairs = input.getValue("pairs").jsonPrimitive.int
            val exp = c.getValue("expect").jsonObject

            val r = readyCheck(items, pairs)
            assertEquals("unconfirmed: $name", exp.getValue("unconfirmed").jsonPrimitive.int, r.unconfirmed)
            assertEquals("unchecked_price: $name", exp.getValue("unchecked_price").jsonPrimitive.int, r.unchecked_price)
            assertEquals("no_age: $name", exp.getValue("no_age").jsonPrimitive.int, r.no_age)
            assertEquals("pairs: $name", exp.getValue("pairs").jsonPrimitive.int, r.pairs)
            assertEquals("no_condition: $name", exp.getValue("no_condition").jsonPrimitive.int, r.no_condition)
            assertEquals("no_photo: $name", exp.getValue("no_photo").jsonPrimitive.int, r.no_photo)
            assertEquals("ready: $name", exp.getValue("ready").jsonPrimitive.boolean, r.ready)
            assertEquals("empty: $name", exp.getValue("empty").jsonPrimitive.boolean, r.empty)
        }
    }
}
