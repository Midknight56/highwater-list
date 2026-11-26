package com.midknightltd.highwaterlist.ui

import com.midknightltd.highwaterlist.logic.TestShared
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/** The Ledger names each feature in words, as on web. It showed the inner feature codes ("F1 Photo", 25 Nov 2026). */
class LedgerNamesTest {
    @Before
    fun words() = TestShared.install()

    @Test
    fun theLedgerNamesItsFeaturesWithoutCodes() {
        assertEquals(
            listOf("Photo", "Typed line", "Damage note", "Booklet", "Your page", "Letter", "What else", "Prices"),
            ledgerRows().map { it.second },
        )
    }
}
