package com.midknightltd.highwaterlist.logic

import androidx.test.core.app.ApplicationProvider
import com.midknightltd.highwaterlist.data.BookletPage
import com.midknightltd.highwaterlist.data.BookletPayload
import com.midknightltd.highwaterlist.data.PartDone
import com.midknightltd.highwaterlist.data.RawCard
import com.midknightltd.highwaterlist.data.checkCards
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The booklet steps match web: the same part size as shared/logic/freeTier.ts, the same split, a text only send file. */
@RunWith(RobolectricTestRunner::class)
class BookletTest {
    @Before fun setUp() {
        TestShared.install()
        com.tom_roush.pdfbox.android.PDFBoxResourceLoader.init(ApplicationProvider.getApplicationContext())
    }

    @Test fun thePartSizeIsTheSharedFreeTierNumber() {
        val ts = File(TestShared.dir, "logic/freeTier.ts").readText()
        val n = Regex("""BOOKLET_PART_PAGES\s*=\s*(\d+)""").find(ts)!!.groupValues[1].toInt()
        assertEquals(n, BOOKLET_PART_PAGES)
    }

    @Test fun partsShareOnePageAndTheCountMatchesRequestsPerBooklet() {
        // freeTier.ts: 3 pages take 1 request, 60 pages take 4 (20 + 20 + 20 + 3).
        fun requests(pages: Int) = if (pages <= 0) 0 else 1 + Math.ceil(maxOf(0, pages - BOOKLET_PART_PAGES).toDouble() / (BOOKLET_PART_PAGES - 1)).toInt()
        assertEquals(listOf(3), parts((1..3).toList()).map { it.size })
        assertEquals(listOf(20, 20, 20, 3), parts((1..60).toList()).map { it.size })
        val sixty = parts((1..60).toList())
        assertEquals(sixty[0].last(), sixty[1].first())
        for (pages in listOf(1, 3, 19, 20, 21, 39, 40, 60, 100)) assertEquals(requests(pages), parts((1..pages).toList()).size, "pages $pages")
    }

    @Test fun theSendFileHoldsOnlyTheReviewedTextWithPageHeads() {
        val built = buildSendPdf(listOf(SentPage(4, "Jewelry is covered up to 1,500 dollars for any one loss."), SentPage(9, "Report the loss within 60 days.")))
        assertEquals(listOf(4, 9), built.map)
        val read = readBooklet(built.bytes, PersonalValues()) as ReadResult.Ok
        assertTrue(read.pages[0].text.startsWith("Page 4"))
        assertTrue(read.pages[0].text.contains("Jewelry is covered up to 1,500 dollars"))
        assertTrue(read.pages[1].text.contains("within 60 days"))
    }

    @Test fun aLongPageRunsOnAndKeepsItsOriginalNumber() {
        val long = (1..120).joinToString(" ") { "Sentence $it about the contents cover and its limits." }
        val built = buildSendPdf(listOf(SentPage(7, long)))
        assertTrue(built.map.size > 1)
        assertTrue(built.map.all { it == 7 })
    }

    @Test fun notAPdfIsBrokenAndTooBigIsRefused() {
        assertEquals(ReadResult.Bad("broken"), readBooklet("not a pdf".toByteArray(), PersonalValues()))
        assertEquals(ReadResult.Bad("too_big"), readBooklet(ByteArray(PDF_MAX_BYTES + 1), PersonalValues()))
    }

    @Test fun aRuleWhoseQuoteIsNotInTheSentTextIsLeftOutWithItsReason() {
        val p = BookletPayload("w", "s", "sha", listOf(BookletPage(4, "Jewelry is covered up to $1,500 for any one loss.")), emptyList())
        val done = listOf(
            PartDone(0, listOf(
                RawCard("sub_limit", "Jewelry", "Jewelry is covered up to $1,500 for any one loss.", 4, "$1,500", null),
                RawCard("sub_limit", "Art", "Art is covered up to $5,000.", 4, "$5,000", null),
                RawCard("sub_limit", "Jewelry again", "Jewelry is covered up to $1,500 for any one loss.", 4, "$2,500", null),
            )),
            PartDone(1, failed = true),
        )
        var n = 0
        val (kept, left, failed) = checkCards(p, done, 2, "2026-11-17T00:00:00Z") { "id${n++}" }
        assertEquals(1, kept.size)
        assertEquals(150_000L, kept[0].amountMinor)
        assertEquals(4, kept[0].page)
        assertEquals(listOf("quote", "amount"), left.map { it.why })
        assertEquals(1, failed)
    }
}
