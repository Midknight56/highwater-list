package com.midknightltd.highwaterlist.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class PhoneAmountsAndCountsTest {
    @Before fun setUp() = TestShared.install()

    @Test fun checksPhonePolicyFields() {
        val cases = listOf(
            ("contents are covered up to $25,000" to "$750 deductible") to (2_500_000L to 75_000L),
            ("Contenido: $30,000" to "Deducible: $500") to (3_000_000L to 50_000L),
            ("Contents up to $20,000" to null) to (2_000_000L to null),
            ("€20,000" to "500 £") to (2_000_000L to 50_000L),
            ("Contenu: 40 000 $" to "Franchise: 1 000") to (4_000_000L to 100_000L),
            ("Contents limit: $40,000\nContents limit: $45,000" to "$750 or 500") to (null to null),
            ("Coverage A Dwelling 400,000 Coverage C Contents 120,000" to
                "Earthquake deductible 10% Deductible 2,000") to (null to null),
            ("25,000" to "750") to (null to null),
            ("Contents: 40 00 $" to "All other perils: $1,000") to (null to null),
            ("Dwelling: $320,000" to "Wind/hail deductible: $1,000") to (null to null),
        )
        for ((fields, amounts) in cases) {
            val (contents, deductible) = fields
            val page = checkF5(PageAnswer(
                insured_name = "Jordan",
                address = "Unit 4, 22 King St",
                contents_limit_text = contents,
                deductible_text = deductible,
                period_start = "2026-05-01",
                period_end = "2027-05-01",
            ), 2, device = true)
            assertEquals(fields.toString(), amounts, page.form.contents_limit_minor to page.form.deductible_minor)
            assertEquals(fields.toString(), listOfNotNull(
                "insured_name", "address",
                "contents_limit_minor".takeIf { amounts.first != null },
                "deductible_minor".takeIf { amounts.second != null },
                "period_start", "period_end",
            ), page.marks)
        }
    }

    @Test fun amountsMustComeFromTheirOwnPhoneAnswerFields() {
        val page = checkF5(PageAnswer(address = "Unit 4, $25,000", contents_limit_text = "Contents"), 2, device = true)
        assertNull(page.form.contents_limit_minor)
        assertNull(page.form.deductible_minor)
        assertEquals(listOf("address"), page.marks)
    }

    @Test fun leavesUnreadCountsForReview() {
        for ((line, name) in listOf("tree boxes of dishs" to "dishs", "tree lamps" to "lamps", "one dozen plates" to "plates")) {
            val result = checkF2(line, listOf(LineRow(name, 1, "other")), emptyList(), device = true)
            assertEquals(line, F2Result(ok = true, dropped = 1, left = listOf(LeftRow(name, 1, null, "qty"))), result)
        }
    }

    @Test fun keepsReadableCountsAndItemWords() {
        val cases = listOf(
            Triple("two lamps", "lamps", 2L),
            Triple("five chairs", "chairs", 5L),
            Triple("3 rugs, actually 4 rugs", "rugs", 4L),
            Triple("large boxes of dishes", "dishes", 1L),
            Triple("tree lamp", "tree lamp", 1L),
        )
        for ((line, name, qty) in cases) {
            val result = checkF2(line, listOf(LineRow(name, qty, "other")), emptyList(), device = true)
            assertEquals(line, F2Result(ok = true, rows = listOf(F2Row(name, qty, "other"))), result)
        }
    }
}
