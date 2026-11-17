package com.midknightltd.highwaterlist.logic

import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.BeforeClass
import org.junit.Test

class PersonalScanTest {
    companion object {
        @BeforeClass
        @JvmStatic
        fun setUp() {
            TestShared.install()
        }
    }

    @Test
    fun testPersonalScanFixture() {
        val fx = TestShared.fixture("logic/personal_scan.json")
        for (c in TestShared.cases(fx, "cases")) {
            val name = c.getValue("name").jsonPrimitive.content
            val input = c.getValue("input").jsonObject
            val text = input.getValue("text").jsonPrimitive.content
            val kind = input.getValue("kind").jsonPrimitive.content
            val valObj = input.getValue("values").jsonObject
            val values = PersonalValues(
                insured_name = valObj["insured_name"]?.jsonPrimitive?.content,
                address = valObj["address"]?.jsonPrimitive?.content,
                policy_number = valObj["policy_number"]?.jsonPrimitive?.content,
                claim_number = valObj["claim_number"]?.jsonPrimitive?.content,
            )
            val exp = c.getValue("expect").jsonPrimitive.boolean
            assertEquals("Case $name", exp, personalHit(text, values, kind))
        }
    }
}
