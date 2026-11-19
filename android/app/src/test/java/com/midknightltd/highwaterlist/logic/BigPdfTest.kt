package com.midknightltd.highwaterlist.logic

import androidx.test.core.app.ApplicationProvider
import com.midknightltd.highwaterlist.ui.S
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Spec C R48 (and spec A 3545 "Embed the licensed app fonts. Wrap long text."): a 2,000 row list PDF with long names
 * and text outside plain English. No row is lost, no amount is cut short, no letter is lost or turned into "?", a
 * letter no font has shows as a visible box, and the page count in the footer is the real one. The amounts are R17's:
 * unit 99999999 minor units, quantity 999, 2,000 rows, total exactly 199799998002000 minor units.
 */
@RunWith(RobolectricTestRunner::class)
class BigPdfTest {
    @Before fun setUp() {
        TestShared.install()
        PDFBoxResourceLoader.init(ApplicationProvider.getApplicationContext())
    }

    private val rooms = listOf(
        CsvRoom("r1", "Łazienka", 0), CsvRoom("r2", "Кухня", 1), CsvRoom("r3", "Σαλόνι", 2),
    )

    @Test fun r48TwoThousandRowsWithLongNamesAndOtherAlphabetsLoseNothing() {
        val items = (1..2000).map { n ->
            val tag = "Lamp%04d".format(n)
            CsvItem(
                id = "i$n", room_id = rooms[n % 3].id, name = "$tag Café łóżko Ελληνικά Кухня 中 a very long name that does not fit its column",
                brand_model = "Żółć Ёлка", qty = 999, category = "furniture", unit_price_minor = 99_999_999L, price_state = "confirmed",
                price_checked = true, confirmed = true, damage_note = "Wasser über alles, ñandú", created_at = "2026-11-17T00:00:00.%03dZ".format(n % 1000),
            )
        }
        val bytes = buildListPdf(ListPdfIn(
            appName = "Highwater List", lossDate = "2026-11-10", currencyPlaces = 2, rooms = rooms, items = items, paper = "letter",
            labels = exportLabels(), exportDate = "Nov 18, 2026", money = { "$" + plainAmount(it, 2) },
        ))
        val doc = PDDocument.load(bytes)
        val pages = doc.numberOfPages
        val text = PDFTextStripper().getText(doc)
        val last = PDFTextStripper().apply { startPage = pages; endPage = pages }.getText(doc)
        doc.close()

        val lost = (1..2000).map { "Lamp%04d".format(it) }.filter { it !in text }
        assertTrue(lost.isEmpty(), "rows lost: ${lost.take(5)} of ${lost.size}")
        for (word in listOf("Café", "łóżko", "Ελληνικά", "Кухня", "Łazienka", "Σαλόνι", "Żółć", "Ёлка", "über", "ñandú"))
            assertTrue(word in text, "the PDF holds $word")
        assertFalse('?' in text, "no letter became ?")
        assertTrue('□' in text, "a letter no font has is a visible box")
        val rowTotal = plainAmount(999L * 99_999_999L, 2)
        assertEquals(2000, Regex(Regex.escape(rowTotal)).findAll(text).count(), "every row's total is whole ($rowTotal)")
        assertTrue(plainAmount(99_999_999L, 2) in text, "the unit amount is whole")
        val total = S("pdf.total_documented", "amount" to "$" + plainAmount(199_799_998_002_000L, 2))
        assertTrue(total in text, "the total is whole: $total")
        assertTrue(S("pdf.page", "n" to pages, "total" to pages) in last, "the last page says page $pages of $pages")
    }
}
