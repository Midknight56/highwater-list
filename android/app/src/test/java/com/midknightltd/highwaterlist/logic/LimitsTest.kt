package com.midknightltd.highwaterlist.logic

import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.longOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.BeforeClass
import org.junit.Test

class LimitsTest {
    companion object {
        @BeforeClass
        @JvmStatic
        fun setUp() {
            TestShared.install()
        }
    }

    @Test
    fun testLimitStatusFixture() {
        val fx = TestShared.fixture("logic/limit_status.json")
        for (c in TestShared.cases(fx, "cases")) {
            val name = c.getValue("name").jsonPrimitive.content
            val input = c.getValue("input").jsonObject
            val listed = input.getValue("listed").jsonPrimitive.long
            val amount = input.getValue("amount").jsonPrimitive.long
            val covered = input.getValue("covered").jsonPrimitive.int
            val exp = c.getValue("expect").jsonObject
            val actual = limitStatus(listed, amount, covered)
            assertEquals("status: $name", exp.getValue("status").jsonPrimitive.content, actual.status)
            assertEquals("diff: $name", exp.getValue("diff").jsonPrimitive.long, actual.diff)
        }
    }

    @Test
    fun testLimitListedFixture() {
        val fx = TestShared.fixture("logic/limit_listed.json")
        for (c in TestShared.cases(fx, "cases")) {
            val name = c.getValue("name").jsonPrimitive.content
            val input = c.getValue("input").jsonObject
            val cardObj = input.getValue("card").jsonObject
            val card = LimitCard(
                scope = cardObj.getValue("scope").jsonPrimitive.content,
                item_ids = cardObj.getValue("item_ids").jsonArray.map { it.jsonPrimitive.content },
                amount_minor = cardObj["amount_minor"]?.jsonPrimitive?.longOrNull,
            )
            val items = input.getValue("items").jsonArray.map { elem ->
                val obj = elem.jsonObject
                SimpleIdentifiedPricedRow(
                    id = obj.getValue("id").jsonPrimitive.content,
                    qty = obj.getValue("qty").jsonPrimitive.long,
                    confirmed = obj.getValue("confirmed").jsonPrimitive.boolean,
                    price_state = obj.getValue("price_state").jsonPrimitive.content,
                    unit_price_minor = obj["unit_price_minor"]?.jsonPrimitive?.longOrNull,
                    est_low_minor = obj["est_low_minor"]?.jsonPrimitive?.longOrNull,
                    est_high_minor = obj["est_high_minor"]?.jsonPrimitive?.longOrNull,
                )
            }
            val expElem = c["expect"]
            val actual = limitListed(card, items)
            if (expElem == null || expElem.toString() == "null") {
                assertNull("expect null: $name", actual)
            } else {
                val exp = expElem.jsonObject
                assertEquals("listed: $name", exp.getValue("listed").jsonPrimitive.long, actual!!.listed)
                assertEquals("covered: $name", exp.getValue("covered").jsonPrimitive.int, actual.covered)
                assertEquals("missing: $name", exp.getValue("missing").jsonPrimitive.int, actual.missing)
                assertEquals("status: $name", exp.getValue("status").jsonPrimitive.content, actual.status)
                assertEquals("diff: $name", exp.getValue("diff").jsonPrimitive.long, actual.diff)
            }
        }
    }
}
