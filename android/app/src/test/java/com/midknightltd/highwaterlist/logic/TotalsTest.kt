package com.midknightltd.highwaterlist.logic

import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.longOrNull
import org.junit.Assert.assertEquals
import org.junit.BeforeClass
import org.junit.Test

class TotalsTest {
    companion object {
        @BeforeClass
        @JvmStatic
        fun setUp() {
            TestShared.install()
        }
    }

    @Test
    fun testTotalsFixture() {
        val fx = TestShared.fixture("logic/totals.json")
        for (c in TestShared.cases(fx, "cases")) {
            val name = c.getValue("name").jsonPrimitive.content
            val input = c.getValue("input").jsonObject
            val rows = input.getValue("rows").jsonArray.map { elem ->
                val obj = elem.jsonObject
                SimplePricedRow(
                    qty = obj.getValue("qty").jsonPrimitive.long,
                    confirmed = obj.getValue("confirmed").jsonPrimitive.boolean,
                    price_state = obj.getValue("price_state").jsonPrimitive.content,
                    unit_price_minor = obj["unit_price_minor"]?.jsonPrimitive?.longOrNull,
                    est_low_minor = obj["est_low_minor"]?.jsonPrimitive?.longOrNull,
                    est_high_minor = obj["est_high_minor"]?.jsonPrimitive?.longOrNull,
                    price_checked = obj["price_checked"]?.jsonPrimitive?.boolean ?: false,
                )
            }
            val exp = c.getValue("expect").jsonObject
            val t = totals(rows)
            assertEquals("items: $name", exp.getValue("items").jsonPrimitive.int, t.items)
            assertEquals("documented: $name", exp.getValue("documented").jsonPrimitive.long, t.documented)
            assertEquals("estimated: $name", exp.getValue("estimated").jsonPrimitive.long, t.estimated)
            assertEquals("checked: $name", exp.getValue("checked").jsonPrimitive.int, t.checked)
        }
    }
}
