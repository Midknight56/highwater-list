package com.midknightltd.highwaterlist.logic

import android.content.Context
import com.midknightltd.highwaterlist.data.Core
import com.midknightltd.highwaterlist.data.Item
import com.midknightltd.highwaterlist.data.Prefs
import com.midknightltd.highwaterlist.data.Room
import com.midknightltd.highwaterlist.data.money
import com.midknightltd.highwaterlist.data.totals
import com.midknightltd.highwaterlist.ui.S
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDDocumentInformation
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

fun Item.toCsvItem(): CsvItem = CsvItem(
    id = id,
    room_id = roomId,
    name = name,
    brand_model = brandModel,
    qty = qty,
    category = category,
    age_years = ageYears,
    condition = condition,
    damage_state = damageState,
    damage_note = damageNote,
    unit_price_minor = unitPriceMinor,
    price_state = priceState,
    est_low_minor = estLowMinor,
    est_high_minor = estHighMinor,
    price_origin = priceOrigin,
    price_checked = priceChecked,
    confirmed = confirmed,
    photo_ids = photoIds,
    created_at = createdAt,
)

fun Room.toCsvRoom(): CsvRoom = CsvRoom(
    id = id,
    name = name,
    order = order,
)

val PAPER_SIZES = mapOf(
    "a4" to Pair(595.28f, 841.89f),
    "letter" to Pair(612f, 792f),
)

fun paperFor(locale: Locale = Locale.getDefault()): String =
    if (locale.country.equals("US", ignoreCase = true) || locale.country.equals("CA", ignoreCase = true)) "letter" else "a4"

data class ListPdfIn(
    val appName: String,
    val lossDate: String,
    val currencyPlaces: Int,
    val rooms: List<CsvRoom>,
    val items: List<CsvItem>,
    val personal: PersonalValues? = null,
    val paper: String = "letter",
    val labels: Labels,
    val exportDate: String,
    val money: (Long) -> String,
    val thumbs: Map<String, ByteArray>? = null,
)

fun longDate(iso: String): String {
    return runCatching {
        val d = LocalDate.parse(iso.take(10))
        d.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(Locale.getDefault()))
    }.getOrDefault(iso)
}

fun mediumDate(iso: String): String {
    return runCatching {
        val d = LocalDate.parse(iso.take(10))
        d.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Locale.getDefault()))
    }.getOrDefault(iso)
}

fun letterSlotValues(core: Core): Map<String, String> {
    val claim = core.claim
    val tot = core.totals
    val confirmedRooms = core.confirmedItems.map { it.roomId }.toSet()
    val dues = mutableListOf<String>()
    val lossDate = claim?.lossDate ?: ""
    for (c in core.cards) {
        if (c.kind != "deadline" || !c.inUse || c.deadlineTask != "proof_of_loss") continue
        val start = startFor(c.countsFrom, c.startDate, lossDate)
        val d = dueFor(DueInput(c.dateMode, start, c.days, c.exactDueDate), core.today())
        if (d.due != null) dues.add(d.due)
    }
    return mapOf(
        "LOSS_DATE" to if (lossDate.isNotEmpty()) longDate(lossDate) else "",
        "ITEM_COUNT" to tot.items.toString(),
        "ROOM_COUNT" to confirmedRooms.size.toString(),
        "TOTAL_CONFIRMED" to core.money(tot.documented),
        "TOTAL_ESTIMATED" to core.money(tot.estimated),
        "POLICY_NUMBER" to (core.page?.policyNumber ?: ""),
        "PROOF_DUE_DATE" to proofDueText(dues) { longDate(it) },
    )
}

fun fullLetter(core: Core, body: String): String {
    val p = core.page
    val head = LetterHead(
        insured_name = p?.insuredName?.ifBlank { null },
        address = p?.address?.ifBlank { null },
        policy_number = p?.policyNumber?.ifBlank { null },
        claim_number = p?.claimNumber?.ifBlank { null },
        today = longDate(core.today()),
    )
    return composeLetter(head, fillSlots(body, letterSlotValues(core)))
}

private class Writer(val size: Pair<Float, Float>) {
    val m = 40f
    val doc = PDDocument()
    val font: PDFont = PDType1Font.HELVETICA
    val bold: PDFont = PDType1Font.HELVETICA_BOLD
    var page: PDPage? = null
    var cs: PDPageContentStream? = null
    var y = 0f

    init {
        val fixed = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(2026, Calendar.JANUARY, 1, 0, 0, 0)
        }
        doc.documentInformation = PDDocumentInformation().apply {
            title = ""
            author = ""
            creator = ""
            producer = ""
            creationDate = fixed
            modificationDate = fixed
        }
        newPage()
    }

    fun newPage() {
        cs?.close()
        val p = PDPage(PDRectangle(size.first, size.second))
        doc.addPage(p)
        page = p
        cs = PDPageContentStream(doc, p)
        y = size.second - m
    }

    fun need(h: Float) {
        if (y - h < m + 24f) newPage()
    }

    fun textWidth(s: String, f: PDFont, size: Float): Float {
        val safe = s.replace(Regex("[\r\n\t]"), " ")
        return runCatching { f.getStringWidth(safe) / 1000f * size }.getOrDefault(size * 0.5f * safe.length)
    }

    fun text(s: String, x: Float, size: Float = 10f, isBold: Boolean = false, maxW: Float? = null) {
        var v = winAnsi(s).replace(Regex("[\r\n\t]"), " ")
        val f = if (isBold) bold else font
        if (maxW != null) {
            while (v.length > 1 && textWidth(v, f, size) > maxW) {
                v = v.dropLast(2) + "."
            }
        }
        val stream = cs ?: return
        stream.beginText()
        stream.setFont(f, size)
        stream.newLineAtOffset(x, y)
        stream.showText(v)
        stream.endText()
    }

    fun line(s: String, size: Float = 10f, isBold: Boolean = false) {
        need(size + 6f)
        text(s, m, size, isBold, this.size.first - m * 2f)
        y -= size + 6f
    }

    fun wrap(s: String, size: Float = 10.5f) {
        for (para in s.split("\n")) {
            var cur = ""
            for (w in para.split(Regex("\\s+")).filter { it.isNotEmpty() }) {
                val next = if (cur.isEmpty()) w else "$cur $w"
                if (textWidth(winAnsi(next), font, size) > this.size.first - m * 2f && cur.isNotEmpty()) {
                    line(cur, size)
                    cur = w
                } else {
                    cur = next
                }
            }
            line(cur, size)
        }
    }

    fun drawThumb(thumbBytes: ByteArray, x: Float, y: Float, width: Float, height: Float) {
        try {
            val img = JPEGFactory.createFromByteArray(doc, thumbBytes)
            cs?.drawImage(img, x, y, width, height)
        } catch (_: Throwable) {
            // a bad thumbnail is left out
        }
    }

    fun finish(foot: String): ByteArray {
        cs?.close()
        cs = null
        val totalPages = doc.numberOfPages
        for (i in 0 until totalPages) {
            val p = doc.getPage(i)
            val stream = PDPageContentStream(doc, p, PDPageContentStream.AppendMode.APPEND, true, true)
            val pageStr = winAnsi(S("pdf.page", "n" to i + 1, "total" to totalPages)).replace(Regex("[\r\n\t]"), " ")
            stream.beginText()
            stream.setFont(font, 8f)
            stream.newLineAtOffset(m, 20f)
            stream.showText(pageStr)
            stream.endText()

            val footText = winAnsi(foot).replace(Regex("[\r\n\t]"), " ")
            val w = textWidth(footText, font, 8f)
            stream.beginText()
            stream.setFont(font, 8f)
            stream.newLineAtOffset(size.first - m - w, 20f)
            stream.showText(footText)
            stream.endText()
            stream.close()
        }
        val out = ByteArrayOutputStream()
        doc.save(out)
        doc.close()
        return out.toByteArray()
    }
}

fun buildListPdf(o: ListPdfIn): ByteArray {
    val size = PAPER_SIZES[o.paper] ?: PAPER_SIZES["letter"]!!
    val w = Writer(size)
    val places = o.currencyPlaces
    w.line(o.appName, 16f, true)
    if (o.personal != null) {
        val lines = listOfNotNull(
            o.personal.insured_name,
            *(o.personal.address?.split(Regex("\\r?\\n"))?.toTypedArray() ?: emptyArray()),
            o.personal.policy_number?.let { S("pdf.policy_number", "v" to it) },
            o.personal.claim_number?.let { S("pdf.claim_number", "v" to it) },
        ).filter { it.isNotBlank() }
        for (l in lines) w.line(l)
    }
    w.line(S("pdf.loss_date", "date" to o.lossDate))
    val rows = exportRows(o.items, o.rooms)
    val tot = totals(rows)
    w.line(S("pdf.total_documented", "amount" to o.money(tot.documented)), 11f, true)
    if (tot.estimated > 0) w.line(S("pdf.total_estimated", "amount" to o.money(tot.estimated)), 11f, true)
    w.y -= 6f
    w.line(S("pdf.by_room"), 12f, true)
    for (r in o.rooms.sortedBy { it.order }) {
        val its = rows.filter { it.room_id == r.id }
        if (its.isNotEmpty()) {
            val roomAmount = its.sumOf { rowValue(it) }
            w.line(S("pdf.group_row", "name" to r.name, "n" to its.size, "amount" to o.money(roomAmount)))
        }
    }
    w.y -= 6f
    w.line(S("pdf.by_category"), 12f, true)
    data class CatSum(var n: Int = 0, var v: Long = 0L)
    val cats = linkedMapOf<String, CatSum>()
    for (i in rows) {
        val c = cats.getOrPut(i.category) { CatSum() }
        c.n++
        c.v += rowValue(i)
    }
    for ((k, c) in cats) {
        val catName = o.labels.category[k] ?: k
        w.line(S("pdf.group_row", "name" to catName, "n" to c.n, "amount" to o.money(c.v)))
    }

    // The table, on new pages.
    w.newPage()
    val W = w.size.first - w.m * 2f
    val cols: List<Pair<String, Float>> = listOf(
        S("pdf.col_no") to 0.04f,
        S("pdf.col_room") to 0.1f,
        S("pdf.col_item") to 0.17f,
        S("pdf.col_brand") to 0.1f,
        S("pdf.col_qty") to 0.04f,
        S("pdf.col_age") to 0.04f,
        S("pdf.col_condition") to 0.07f,
        S("pdf.col_state") to 0.07f,
        S("pdf.col_each") to 0.08f,
        S("pdf.col_total") to 0.08f,
        S("pdf.col_price_is") to 0.09f,
        S("pdf.col_what") to 0.12f,
    )
    fun head() {
        var x = w.m
        w.need(14f)
        for ((h, f) in cols) {
            w.text(h, x, 7f, true, f * W - 2f)
            x += f * W
        }
        w.y -= 12f
    }
    head()

    val roomName = o.rooms.associate { it.id to it.name }
    for ((n, i) in rows.withIndex()) {
        val thumb = o.thumbs?.get(i.id)
        val h = if (thumb != null) 40f else 12f
        if (w.y - h < w.m + 24f) {
            w.newPage()
            head()
        }
        val est = i.price_state == "estimate"
        val each = when {
            i.price_state == "confirmed" -> i.unit_price_minor?.let { plainAmount(it, places) } ?: ""
            est -> {
                val midVal = if (i.est_low_minor != null && i.est_high_minor != null) mid(i.est_low_minor, i.est_high_minor) else 0L
                S("pdf.each_estimate", "amount" to plainAmount(midVal, places))
            }
            else -> ""
        }
        val total = if (i.price_state == "none") "" else plainAmount(rowValue(i), places)
        val cells = listOf(
            (n + 1).toString(),
            roomName[i.room_id] ?: "",
            i.name,
            i.brand_model,
            i.qty.toString(),
            i.age_years?.toString() ?: "",
            i.condition?.let { o.labels.condition[it] } ?: "",
            i.damage_state?.let { o.labels.damage_state[it] } ?: "",
            each,
            total,
            priceIs(i, o.labels),
            i.damage_note,
        )
        var x = w.m
        for ((k, c) in cells.withIndex()) {
            w.text(c, x, 7f, false, cols[k].second * W - 2f)
            x += cols[k].second * W
        }
        if (thumb != null) {
            w.drawThumb(thumb, w.m + 0.04f * W, w.y - 38f, 34f, 34f)
        }
        w.y -= h
    }
    return w.finish(S("pdf.made_with", "app" to o.appName, "date" to o.exportDate))
}

fun buildLetterPdf(text: String, paper: String, appName: String, exportDate: String): ByteArray {
    val size = PAPER_SIZES[paper] ?: PAPER_SIZES["letter"]!!
    val w = Writer(size)
    for (block in text.split("\n\n")) {
        w.wrap(block)
        w.y -= 8f
    }
    return w.finish(S("pdf.made_with", "app" to appName, "date" to exportDate))
}

/** Test hook: the next export file write fails once, so a test can reach the failed state and Retry. */
object ExportFaults {
    @Volatile var failNextWrite: Boolean = false
}

private fun writeExport(dir: File, name: String, bytes: ByteArray): File {
    if (ExportFaults.failNextWrite) {
        ExportFaults.failNextWrite = false
        throw java.io.IOException("export write failed")
    }
    return File(dir, name).apply { writeBytes(bytes) }
}

data class ExportOptions(
    val pdf: Boolean = true,
    val csv: Boolean = true,
    val letter: Boolean = false,
    val photos: Boolean = false,
    val paper: String = "letter",
)

data class MadeFile(
    val name: String,
    val file: File,
    val mimeType: String,
)

/** The labels of shared/tables/labels.json, as web passes them to buildCsv and buildListPdf. */
fun exportLabels(): Labels {
    val labelsJson = Shared.json("tables/labels.json").jsonObject
    fun mapOfObj(key: String): Map<String, String> =
        labelsJson[key]?.jsonObject?.entries?.associate { (k, v) -> k to v.jsonPrimitive.content } ?: emptyMap()
    return Labels(
        category = mapOfObj("category"),
        condition = mapOfObj("condition"),
        damage_state = mapOfObj("damage_state"),
        price_is = mapOfObj("price_is"),
        yes_no = mapOfObj("yes_no"),
    )
}

/**
 * Web makeFiles (web/src/screens/S17Export.tsx): the list PDF, the CSV and the letter PDF, in that order, written to
 * the app cache under export/. Each file made logs export_end as web does. Names already taken stay in prefs (last 50).
 */
suspend fun makeFiles(
    context: Context,
    core: Core,
    o: ExportOptions,
    isCancelled: () -> Boolean = { false },
): List<MadeFile> {
    val exportDir = File(context.cacheDir, "export").apply { mkdirs() }
    val claim = core.claim ?: return emptyList()
    val date = core.today()
    val taken = (core.prefs.exportNames).toMutableList()
    val out = mutableListOf<MadeFile>()
    val rows = exportRows(core.items.map { it.toCsvItem() }, core.rooms.map { it.toCsvRoom() })
    val appName = Shared.json("tables/app.json")["app_name"]?.jsonPrimitive?.content.orEmpty()
    val labels = exportLabels()
    val rowCount = minOf(rows.size, 999)

    if (o.pdf) {
        val thumbs = if (o.photos) {
            val map = mutableMapOf<String, ByteArray>()
            for (i in rows) {
                val photoId = i.photo_ids.firstOrNull()
                val photo = if (photoId != null) core.workspace.value.photos[photoId] else null
                val bytes = photo?.let { core.env.store.getFile(it.thumbFile) ?: core.env.store.getFile(it.file) }
                if (bytes != null) map[i.id] = bytes
            }
            map
        } else null

        if (isCancelled()) return out

        val bytes = buildListPdf(
            ListPdfIn(
                appName = appName,
                lossDate = claim.lossDate,
                currencyPlaces = claim.currencyPlaces,
                rooms = core.rooms.map { it.toCsvRoom() },
                items = core.items.map { it.toCsvItem() },
                personal = core.page?.values,
                paper = o.paper,
                labels = labels,
                exportDate = mediumDate(date),
                money = { core.money(it) },
                thumbs = thumbs,
            )
        )
        core.telemetry.log("export_start", mapOf("format" to "pdf", "rows" to rowCount))
        val name = exportName(date, "pdf", taken)
        taken.add(name)
        val file = writeExport(exportDir, name, bytes)
        out.add(MadeFile(name, file, "application/pdf"))
        core.telemetry.log("export_end", mapOf("format" to "pdf", "rows" to rowCount, "ok" to "1"))
    }

    if (o.csv && !isCancelled()) {
        val text = buildCsv(core.items.map { it.toCsvItem() }, core.rooms.map { it.toCsvRoom() }, claim.currencyPlaces, labels)
        core.telemetry.log("export_start", mapOf("format" to "csv", "rows" to rowCount))
        val name = exportName(date, "csv", taken)
        taken.add(name)
        val file = writeExport(exportDir, name, text.toByteArray(Charsets.UTF_8))
        out.add(MadeFile(name, file, "text/csv;charset=utf-8"))
        core.telemetry.log("export_end", mapOf("format" to "csv", "rows" to rowCount, "ok" to "1"))
    }

    if (o.letter && !isCancelled()) {
        val letter = core.letter
        if (letter != null) {
            core.telemetry.log("export_start", mapOf("format" to "letter", "rows" to 0))
            val fullText = fullLetter(core, letter.body)
            val bytes = buildLetterPdf(fullText, o.paper, appName, mediumDate(date))
            val name = exportName(date, "letter", taken)
            taken.add(name)
            val file = writeExport(exportDir, name, bytes)
            out.add(MadeFile(name, file, "application/pdf"))
            core.telemetry.log("export_end", mapOf("format" to "letter", "rows" to 0, "ok" to "1"))
        }
    }

    core.savePrivate {
        it.copy(prefs = (it.prefs ?: Prefs(deviceId = core.env.deviceId)).copy(exportNames = taken.takeLast(50)))
    }

    return out
}
