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
    @Test
    fun testRecordedInventedClaimsAreRejected() {
        val recorded = listOf(
            "The inspection has been completed, and I want to provide a more detailed list of affected items.",
            "It details the damage to various parts of the house, including the kitchen, bathroom, and living room.",
            "The estimated cost of repairs is {{TOTAL_ESTIMATED}}, based on the initial assessments.",
            "There are {{ITEM_COUNT}} items listed, and of those, {{TOTAL_CONFIRMED}} are currently confirmed as damaged.",
            "I’m thankful that I’m safe, though the damage to my home has been significant.",
            "Currently, {{TOTAL_CONFIRMED}} items are confirmed damaged, and we anticipate needing to assess {{ROOM_COUNT}} rooms.",
        )
        for (answer in recorded + recorded.joinToString(" ")) {
            assertEquals(answer, null, checkLetterOpening(answer, "flood").text)
        }
    }

    @Test
    fun testPlainOpeningIsAccepted() {
        for ((cause, word) in listOf("flood" to "flood", "other" to "loss", "a hurricane" to "hurricane")) {
            val opening = "Please help me with my claim after the $word."
            assertEquals(opening, checkLetterOpening(opening, cause).text)
        }
    }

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
    fun testOnlyAllowedWordsAndOneSentence() {
        val prefix = "Please help me with my claim"
        val allowed = "$prefix after this recent home contents damage loss flood."
        assertEquals(allowed, checkLetterOpening(allowed, "flood").text)
        val invalid = listOf(
            "after the flood", "after the fire.", "after the flood fire.", "after the flood. Please help.",
            "after the flood!", "after the flood 3.", "after the flood ٣.", "after the {{ITEM_COUNT}} flood.",
            "after the [flood].", "after the **flood**.", "after this recent home contents damage loss flood for me.",
            "after the flood\nhome.",
        )
        for (suffix in invalid) assertEquals(suffix, null, checkLetterOpening("$prefix $suffix", "flood").text)
        assertEquals(null, checkLetterOpening("Help me with my claim after the flood.", "flood").text)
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
