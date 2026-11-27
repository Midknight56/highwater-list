package com.midknightltd.highwaterlist.logic

import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class PolicyMoneyAndNoteNumbersTest {
    @Before fun setUp() = TestShared.install()

    @Test fun readsGroupedAmountsAndMarksFromFrenchCanadianPolicy() {
        val result = checkF5(PageAnswer(
            insured_name = "Marc Roy",
            contents_limit_text = "Contenu: 40 000 $",
            deductible_text = "Franchise: 1 000 $",
        ), 2, device = true)

        assertEquals(4_000_000L, result.form.contents_limit_minor)
        assertEquals(100_000L, result.form.deductible_minor)
        assertEquals(listOf("insured_name", "contents_limit_minor", "deductible_minor"), result.marks)
    }

    @Test fun checksPolicyAmountGrouping() {
        val cases = listOf(
            "Contents: $20,000" to 2_000_000L,
            "Contents: 40 000" to 4_000_000L,
            "Contents: 40\u202f000 €" to 4_000_000L,
            "Contents: 40 000 £" to 4_000_000L,
            "Contents: 40 00 $" to null,
            "Contents: 40 0000 $" to null,
            "40 000" to null,
            "Unit 4 22 King St" to null,
        )
        for ((text, minor) in cases) {
            assertEquals(text, minor, checkF5(PageAnswer(contents_limit_text = text), 2).form.contents_limit_minor)
        }
    }

    @Test fun refusesRewritesThatDropNumbers() {
        val cases = listOf(
            Triple("damaged $400 to fix", "The fridge is damaged.", "Fridge"),
            Triple("3 of 4 legs broken", "Three legs of the table are broken.", "Table"),
            Triple("42cm crack", "The cabinet has a crack.", "Cabinet"),
        )
        for ((notes, answer, item) in cases) {
            assertEquals(notes, NoteCheck(ok = false, reason = "digits"), checkF3(answer, notes, item))
        }
    }

    @Test fun acceptsRewritesThatKeepNumbers() {
        val cases = listOf(
            Triple("damaged $400 to fix", "The fridge is damaged and costs $400 to fix.", "Fridge"),
            Triple("3 of 4 legs broken", "Three of the four legs of the table are broken.", "Table"),
            Triple("bottom 2 inches soaked", "The bottom two inches of the sofa were soaked.", "Sofa"),
        )
        for ((notes, answer, item) in cases) {
            assertEquals(notes, NoteCheck(ok = true, text = answer), checkF3(answer, notes, item))
        }
    }

    @Test fun refusesCurrencyAddedToNumberThatWasNotAPrice() {
        assertEquals(
            NoteCheck(ok = false, reason = "currency"),
            checkF3("The fridge is damaged and costs $400 to fix.", "model 400 damaged", "Fridge"),
        )
    }
}
