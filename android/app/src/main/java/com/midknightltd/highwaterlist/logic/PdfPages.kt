package com.midknightltd.highwaterlist.logic

import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDDocumentInformation
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.ByteArrayOutputStream
import java.text.Normalizer
import java.util.Calendar
import java.util.TimeZone

// Booklet PDF on the device (S13), the same steps as web logic/pdfPages.ts: read each page's text, mark pages, build the
// text only send file, and split it into parts of at most BOOKLET_PART_PAGES selected pages with one page of overlap.

const val PDF_MAX_BYTES = 14_000_000
const val PDF_MAX_PAGES = 1000

/** shared/logic/freeTier.ts BOOKLET_PART_PAGES (a test reads that file and checks this number). */
const val BOOKLET_PART_PAGES = 20

data class PageInfo(val page: Int, val text: String, val readable: Boolean, val personal: Boolean)

sealed interface ReadResult {
    data class Ok(val pages: List<PageInfo>, val scan: Boolean) : ReadResult
    data class Bad(val reason: String) : ReadResult
}

fun readBooklet(bytes: ByteArray, values: PersonalValues): ReadResult {
    if (bytes.size > PDF_MAX_BYTES) return ReadResult.Bad("too_big")
    val doc = try {
        PDDocument.load(bytes)
    } catch (e: InvalidPasswordException) {
        return ReadResult.Bad("locked")
    } catch (e: Throwable) {
        return ReadResult.Bad("broken")
    }
    doc.use { d ->
        if (d.isEncrypted && !d.currentAccessPermission.canExtractContent()) return ReadResult.Bad("locked")
        if (d.numberOfPages > PDF_MAX_PAGES) return ReadResult.Bad("too_big")
        val stripper = PDFTextStripper()
        val pages = (1..d.numberOfPages).map { n ->
            stripper.startPage = n
            stripper.endPage = n
            val raw = runCatching { stripper.getText(d) }.getOrDefault("")
            val text = raw.replace(Regex("[ \t]+"), " ").replace(Regex(" *\r?\n *"), "\n").trim()
            PageInfo(n, text, pageReadable(text), personalHit(text, values, "page"))
        }
        return ReadResult.Ok(pages, isScan(pages.map { it.text }))
    }
}

/** Characters the standard PDF font can draw; anything else becomes a close plain letter or "?". */
fun winAnsi(s: String): String =
    Normalizer.normalize(s, Normalizer.Form.NFKD)
        .replace(Regex("[̀-ͯ]"), "")
        .replace(Regex("[‘’]"), "'")
        .replace(Regex("[“”]"), "\"")
        .replace(Regex("[–—]"), "-")
        .replace("…", "...")
        .replace(Regex("[^\\x20-\\x7e\\xa0-\\xff\\n]"), "?")

private fun wrap(text: String, max: Float, width: (String) -> Float): List<String> {
    val out = mutableListOf<String>()
    for (para in text.split("\n")) {
        var line = ""
        for (w in para.split(Regex("\\s+")).filter { it.isNotEmpty() }) {
            val next = if (line.isEmpty()) w else "$line $w"
            if (width(next) > max && line.isNotEmpty()) {
                out += line
                line = w
            } else {
                line = next
            }
        }
        out += line
    }
    return out
}

class SendPdf(val bytes: ByteArray, val map: List<Int>)

/**
 * A new text only PDF from the reviewed text of the selected pages, each page headed with its original number. Nothing
 * of the original survives but the text: no metadata, links, pictures or attachments. Same page size, font, sizes and
 * margins as web buildSendPdf.
 */
fun buildSendPdf(pages: List<SentPage>): SendPdf {
    val map = mutableListOf<Int>()
    PDDocument().use { doc ->
        val fixed = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { clear(); set(2026, Calendar.JANUARY, 1, 0, 0, 0) }
        doc.documentInformation = PDDocumentInformation().apply {
            title = ""; author = ""; creator = ""; producer = ""; creationDate = fixed; modificationDate = fixed
        }
        val font: PDFont = PDType1Font.HELVETICA
        val bold: PDFont = PDType1Font.HELVETICA_BOLD
        fun width(s: String) = font.getStringWidth(s) / 1000f * 10.5f
        for (pg in pages) {
            var page = PDPage(PDRectangle(612f, 792f)).also { doc.addPage(it) }
            map += pg.page
            var cs = PDPageContentStream(doc, page)
            fun head(words: String) {
                cs.beginText(); cs.setFont(bold, 13f); cs.newLineAtOffset(54f, 740f); cs.showText(words); cs.endText()
            }
            head("Page ${pg.page}")
            var y = 716f
            for (line in wrap(winAnsi(pg.text), 504f, ::width)) {
                if (y < 54f) {
                    cs.close()
                    page = PDPage(PDRectangle(612f, 792f)).also { doc.addPage(it) }
                    map += pg.page
                    cs = PDPageContentStream(doc, page)
                    head("Page ${pg.page} (continued)")
                    y = 716f
                }
                if (line.isNotEmpty()) {
                    cs.beginText(); cs.setFont(font, 10.5f); cs.newLineAtOffset(54f, y); cs.showText(line); cs.endText()
                }
                y -= 15f
            }
            cs.close()
        }
        val out = ByteArrayOutputStream()
        doc.save(out)
        return SendPdf(out.toByteArray(), map)
    }
}

/** Parts of at most [size] selected pages with one page of overlap (web parts()). */
fun <T> parts(pages: List<T>, size: Int = BOOKLET_PART_PAGES): List<List<T>> {
    if (pages.size <= size) return listOf(pages)
    val out = mutableListOf<List<T>>()
    var i = 0
    while (i < pages.size) {
        out += pages.subList(i, minOf(i + size, pages.size))
        if (i + size >= pages.size) break
        i += size - 1
    }
    return out
}
