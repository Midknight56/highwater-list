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
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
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

/** One embedded font and the letters it has (asked once per letter). */
private class Face(val font: PDFont) {
    private val has = HashMap<Int, Boolean>()
    fun has(cp: Int): Boolean = has.getOrPut(cp) { runCatching { font.encode(String(Character.toChars(cp))).isNotEmpty() }.getOrDefault(false) }
}

/** Spec A 3545: the app's licensed fonts, embedded (only the letters used). Text is Atkinson Hyperlegible Next, money is
 *  JetBrains Mono; a letter they lack comes from Noto Sans, and a letter no font has prints as a visible box. */
private class Faces(private val doc: PDDocument) {
    private fun load(name: String) = Face(PDType0Font.load(doc, Shared.bytes("fonts/$name").inputStream(), true))
    val text = load("AtkinsonHyperlegibleNext-Regular.ttf")
    val textBold = load("AtkinsonHyperlegibleNext-Bold.ttf")
    val mono = load("JetBrainsMono-Regular.ttf")
    val monoBold = load("JetBrainsMono-Bold.ttf")
    val noto = load("NotoSans-Regular.ttf")
    val notoBold = load("NotoSans-Bold.ttf")
    fun chain(bold: Boolean, money: Boolean): List<Face> = when {
        money -> if (bold) listOf(monoBold, notoBold) else listOf(mono, noto)
        else -> if (bold) listOf(textBold, notoBold, monoBold) else listOf(text, noto, mono)
    }
}

/** The box a letter no font has prints as (JetBrains Mono has it). */
private const val BOX = 0x25A1

private class Writer(val size: Pair<Float, Float>) {
    val m = 40f
    val doc = PDDocument()
    val faces = Faces(doc)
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

    /** The text cut into runs, each in the first font of [chain] that has its letters; never a "?" or a lost accent. */
    fun runs(s: String, chain: List<Face>): List<Pair<Face, String>> {
        val out = mutableListOf<Pair<Face, StringBuilder>>()
        val t = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFC)
        var k = 0
        while (k < t.length) {
            var cp = t.codePointAt(k)
            k += Character.charCount(cp)
            if (cp < 0x20 || cp == 0x7f) cp = 0x20
            val face = chain.firstOrNull { it.has(cp) } ?: faces.mono.also { cp = BOX }
            if (out.isNotEmpty() && out.last().first === face) out.last().second.appendCodePoint(cp)
            else out += face to StringBuilder().appendCodePoint(cp)
        }
        return out.map { it.first to it.second.toString() }
    }

    fun width(s: String, size: Float, bold: Boolean = false, money: Boolean = false): Float =
        runs(s, faces.chain(bold, money)).sumOf { (f, r) -> (f.font.getStringWidth(r) / 1000f * size).toDouble() }.toFloat()

    /** [s] split into lines no wider than [maxW]: at spaces, and inside a word only when the word alone is too wide. */
    fun lines(s: String, size: Float, maxW: Float, bold: Boolean = false, money: Boolean = false): List<String> {
        val out = mutableListOf<String>()
        for (para in s.split(Regex("""\r?\n"""))) {
            var cur = ""
            for (word in para.split(Regex("""[ \t]+""")).filter { it.isNotEmpty() }) {
                val next = if (cur.isEmpty()) word else "$cur $word"
                if (width(next, size, bold, money) <= maxW) { cur = next; continue }
                if (cur.isNotEmpty()) out += cur
                cur = ""
                var piece = ""
                for (ch in word.codePoints().toArray()) {
                    val more = piece + String(Character.toChars(ch))
                    if (piece.isNotEmpty() && width(more, size, bold, money) > maxW) { out += piece; piece = String(Character.toChars(ch)) } else piece = more
                }
                cur = piece
            }
            out += cur
        }
        return out.ifEmpty { listOf("") }
    }

    /** One line of text at [x], as written (no shortening). */
    fun draw(s: String, x: Float, size: Float = 10f, bold: Boolean = false, money: Boolean = false, atY: Float = y, stream: PDPageContentStream? = cs) {
        val st = stream ?: return
        st.beginText()
        st.newLineAtOffset(x, atY)
        for ((f, r) in runs(s, faces.chain(bold, money))) {
            st.setFont(f.font, size)
            st.showText(r)
        }
        st.endText()
    }

    /** A paragraph across the page: wrapped, never cut. */
    fun line(s: String, size: Float = 10f, isBold: Boolean = false) {
        for (l in lines(s, size, this.size.first - m * 2f, isBold)) {
            need(size + 6f)
            draw(l, m, size, isBold)
            y -= size + 6f
        }
    }

    fun wrap(s: String, size: Float = 10.5f) = line(s, size)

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
            draw(S("pdf.page", "n" to i + 1, "total" to totalPages), m, 8f, atY = 20f, stream = stream)
            draw(foot, size.first - m - width(foot, 8f), 8f, atY = 20f, stream = stream)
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
    val roomName = o.rooms.associate { it.id to it.name }
    val table = rows.withIndex().map { (n, i) ->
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
        i to listOf(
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
    }
    val heads = listOf("pdf.col_no", "pdf.col_room", "pdf.col_item", "pdf.col_brand", "pdf.col_qty", "pdf.col_age", "pdf.col_condition",
        "pdf.col_state", "pdf.col_each", "pdf.col_total", "pdf.col_price_is", "pdf.col_what").map { S(it) }
    val share = mutableListOf(0.04f, 0.1f, 0.17f, 0.1f, 0.04f, 0.04f, 0.07f, 0.07f, 0.08f, 0.08f, 0.09f, 0.12f)
    // The number, amount and count columns are never cut or broken: they widen to their widest value, taking the room
    // from the word columns (item, brand, what happened), which wrap instead.
    val money = setOf(0, 4, 5, 8, 9)
    for (k in money) {
        val need = (table.maxOfOrNull { w.width(it.second[k], 7f, money = true) } ?: 0f) + 4f
        val extra = need / W - share[k]
        if (extra > 0f) {
            share[k] += extra
            for (t in listOf(2, 3, 11)) share[t] -= extra / 3f
        }
    }
    val colW = share.map { it * W - 2f }
    val lineH = 8.5f
    fun head() {
        val hl = heads.mapIndexed { k, h -> w.lines(h, 7f, colW[k], bold = true) }
        val h = hl.maxOf { it.size } * lineH + 4f
        w.need(h)
        var x = w.m
        for ((k, ls) in hl.withIndex()) {
            ls.forEachIndexed { r, l -> w.draw(l, x, 7f, bold = true, atY = w.y - r * lineH) }
            x += share[k] * W
        }
        w.y -= h
    }
    head()

    for ((i, cells) in table) {
        val thumb = o.thumbs?.get(i.id)
        val cl = cells.mapIndexed { k, c -> if (k in money) listOf(c) else w.lines(c, 7f, colW[k]) }
        val h = maxOf(if (thumb != null) 40f else 0f, cl.maxOf { it.size } * lineH + 3.5f)
        if (w.y - h < w.m + 24f) {
            w.newPage()
            head()
        }
        var x = w.m
        for ((k, ls) in cl.withIndex()) {
            ls.forEachIndexed { r, l -> w.draw(l, x, 7f, money = k in money, atY = w.y - r * lineH) }
            x += share[k] * W
        }
        if (thumb != null) {
            w.drawThumb(thumb, w.m + share[0] * W, w.y - 38f, 34f, 34f)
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
