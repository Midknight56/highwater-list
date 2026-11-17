package com.midknightltd.highwaterlist.logic

import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.BeforeClass
import org.junit.Test

class OfferCheckTest {
    companion object {
        @BeforeClass
        @JvmStatic
        fun setUp() {
            TestShared.install()
        }
    }

    @Test
    fun testOfferRowFixture() {
        val fx = TestShared.fixture("logic/offer_row.json")
        for (c in TestShared.cases(fx, "cases")) {
            val name = c.getValue("name").jsonPrimitive.content
            val input = c.getValue("input").jsonObject
            val line = input.getValue("line").jsonPrimitive.long
            val paid = input.getValue("paid").jsonPrimitive.long

            val exp = c.getValue("expect").jsonObject
            val expCutPct = exp.getValue("cut_pct").jsonPrimitive.content
            val expNote = exp["note"]?.jsonPrimitive?.content

            val r = offerRow(line, paid)
            assertEquals("cut_pct: $name", expCutPct, r.cutPctText)
            val note = if (r.paidInFull) "paid_in_full" else null
            val expectedNote = if (expNote == null || expNote == "null") null else expNote
            assertEquals("note: $name", expectedNote, note)
        }
    }

    @Test
    fun testOfferFlatFixture() {
        val fx = TestShared.fixture("logic/offer_flat.json")
        for (c in TestShared.cases(fx, "cases")) {
            val name = c.getValue("name").jsonPrimitive.content
            val inputArr = c.getValue("input").jsonArray
            val rows = inputArr.map { elem ->
                val obj = elem.jsonObject
                SimpleEligibleOffer(
                    line = obj.getValue("line").jsonPrimitive.long,
                    paid = obj.getValue("paid").jsonPrimitive.long,
                )
            }
            val exp = c.getValue("expect").jsonPrimitive.boolean
            assertEquals("Case $name", exp, flatFlag(rows))
        }
    }
}
