package com.midknightltd.highwaterlist.logic

import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test

class LetterTest {
    companion object {
        @BeforeClass
        @JvmStatic
        fun setUp() {
            TestShared.install()
        }
    }

    @Test
    fun testLetterBuiltinFixture() {
        val tpl = Shared.text("tables/letter_builtin.txt")
        val fx = TestShared.fixture("logic/letter_builtin.json")
        for (c in TestShared.cases(fx, "cases")) {
            val name = c.getValue("name").jsonPrimitive.content
            val input = c.getValue("input").jsonObject
            val estimates = input.getValue("estimates").jsonPrimitive.boolean
            val asks = input.getValue("asks").jsonArray.map { it.jsonPrimitive.content }

            val exp = c.getValue("expect").jsonObject
            val has = exp.getValue("has").jsonArray.map { it.jsonPrimitive.content }
            val not = exp.getValue("not").jsonArray.map { it.jsonPrimitive.content }
            val paragraphCount = exp.getValue("paragraphs").jsonPrimitive.int

            val body = builtinBody(tpl, estimates, asks)
            for (s in has) assertTrue("Case $name should have '$s'", body.contains(s))
            for (s in not) assertFalse("Case $name should not have '$s'", body.contains(s))
            assertEquals("Case $name paragraphs", paragraphCount, body.split("\n\n").size)
        }
    }

    @Test
    fun testLetterCheckFixture() {
        val fx = TestShared.fixture("logic/letter_check.json")
        for (c in TestShared.cases(fx, "cases")) {
            val name = c.getValue("name").jsonPrimitive.content
            val input = c.getValue("input").jsonObject
            val text = input.getValue("text").jsonPrimitive.content
            val estimates = input.getValue("estimates").jsonPrimitive.boolean
            val exp = c.getValue("expect").jsonPrimitive.content

            val r = checkLetterDraft(text, estimates)
            val actual = if (r.ok) "ok" else r.reason
            assertEquals("Case $name", exp, actual)
        }
    }

    @Test
    fun testFillSlots() {
        val tpl = Shared.text("tables/letter_builtin.txt")
        val body = builtinBody(tpl, false, emptyList())
        val filled = fillSlots(body, mapOf(
            "LOSS_DATE" to "October 28, 2026",
            "ITEM_COUNT" to "24",
            "ROOM_COUNT" to "5",
            "TOTAL_CONFIRMED" to "$4,678.00",
        ))
        assertFalse(filled.contains("{{"))
        assertTrue(filled.contains("The list has 24 items from 5 rooms."))
        assertEquals("Policy [policy number]", fillSlots("Policy {{POLICY_NUMBER}}", emptyMap()))
    }

    @Test
    fun testComposeLetter() {
        val head = LetterHead(
            insured_name = "",
            address = "",
            policy_number = "",
            claim_number = "",
            today = "November 17, 2026",
        )
        val l = composeLetter(head, "Body.")
        assertEquals("November 17, 2026\n\nDear Claims Team,\n\nBody.\n\nSincerely,", l)
    }

    @Test
    fun testProofDueText() {
        val dues = listOf("2026-12-31", "2026-10-28")
        val formatted = proofDueText(dues) { it }
        assertEquals("2026-10-28", formatted)
        assertEquals("the date my policy sets", proofDueText(emptyList()) { it })
    }
}
