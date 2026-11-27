package com.midknightltd.highwaterlist.logic

import java.text.Normalizer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

data class PhotoRow(
    val name: String,
    val qty: Long,
    val cat: String,
)

data class LineRow(
    val name: String,
    val qty: Long,
    val cat: String,
    val age_years: Int? = null,
    val room: String? = null,
    val original_words: String? = null,
)

data class RoomRef(
    val id: String,
    val name: String,
    val kind: String,
)

data class F2Row(
    val name: String,
    val qty: Long,
    val cat: String,
    val age_years: Int? = null,
    val room: String? = null,
    val room_id: String? = null,
)

/** A row the checks left out, kept so the person is shown it and why (a valid row is never dropped unseen). */
data class LeftRow(val name: String, val qty: Long, val age_years: Int?, val why: String)

data class F2Result(
    val ok: Boolean,
    val rows: List<F2Row> = emptyList(),
    val reason: String? = null,
    val dropped: Int = 0,
    val left: List<LeftRow> = emptyList(),
)

data class NoteCheck(
    val ok: Boolean,
    val text: String? = null,
    val reason: String? = null,
)

data class PageAnswer(
    val insured_name: String? = null,
    val address: String? = null,
    val policy_number: String? = null,
    val contents_limit_text: String? = null,
    val deductible_text: String? = null,
    val period_start: String? = null,
    val period_end: String? = null,
)

data class PageForm(
    val insured_name: String = "",
    val address: String = "",
    val policy_number: String = "",
    val contents_limit_minor: Long? = null,
    val deductible_minor: Long? = null,
    val period_start: String? = null,
    val period_end: String? = null,
)

data class F5Result(
    val form: PageForm,
    val marks: List<String>,
)

data class BuiltinReminder(val name: String, val category: String)

data class Pill(
    val name: String,
    val source: String,
    val category: String,
)

data class PriceEntry(val n: Int, val low: Long?, val high: Long?)

data class PriceRange(val low: Long, val high: Long)

data class F8Result(
    val ok: Boolean,
    val ranges: Map<Int, PriceRange> = emptyMap(),
    val noPrice: List<Int> = emptyList(),
    val reason: String? = null,
)

data class MergeRow(
    val id: String,
    val created_at: String,
    val qty: Long,
    val photo_ids: List<String> = emptyList(),
    val price_state: String = "none",
    val unit_price_minor: Long? = null,
    val est_low_minor: Long? = null,
    val est_high_minor: Long? = null,
    val price_origin: String = "",
    val price_checked: Boolean = false,
    val age_years: Int? = null,
    val condition: String? = null,
    val brand_model: String = "",
    val damage_note: String = "",
)

data class MergeResult(
    val keep: MergeRow,
    val deleteId: String,
)

private fun aiWords(s: String): List<String> = normal(s).split(" ").filter { it.isNotEmpty() }

fun checkF1(items: List<PhotoRow>, stop: List<String>, max: Int): List<PhotoRow> {
    val stopSet = stop.toSet()
    val merged = LinkedHashMap<String, PhotoRow>()
    for (r in items) {
        val name = r.name.trim()
        if (name.isEmpty() || stopSet.contains(name.lowercase())) continue
        val key = normal(name)
        val prev = merged[key]
        if (prev != null) {
            val newQty = kotlin.math.min(99L, prev.qty + r.qty)
            merged[key] = prev.copy(qty = newQty)
        } else {
            merged[key] = PhotoRow(name = name, qty = r.qty, cat = r.cat)
        }
    }
    return merged.values.take(max)
}

fun normalizeF2(obj: JsonObject): JsonObject {
    val items = obj["items"]?.let { it as? JsonArray } ?: return obj
    val newItems = items.map { rEl ->
        if (rEl is JsonObject) {
            val map = rEl.toMutableMap()
            if (!map.containsKey("age_years")) map["age_years"] = JsonNull
            if (!map.containsKey("room")) map["room"] = JsonNull
            JsonObject(map)
        } else {
            rEl
        }
    }
    val newObj = obj.toMutableMap()
    newObj["items"] = JsonArray(newItems)
    return JsonObject(newObj)
}

private val measurementOnly by lazy {
    val pattern = Shared.json("rules/line-measurements.json").getValue("pattern").jsonPrimitive.content
    Regex(pattern, RegexOption.IGNORE_CASE)
}

private val emptyName by lazy {
    Regex(Shared.json("rules/line-empty-names.json").getValue("pattern").jsonPrimitive.content, RegexOption.IGNORE_CASE)
}
private val noLossRules by lazy { Shared.json("rules/line-device-no-loss.json") }
private val noLossLine by lazy { Regex(noLossRules.getValue("line").jsonPrimitive.content, RegexOption.IGNORE_CASE) }
private val lossName by lazy { Regex(noLossRules.getValue("name").jsonPrimitive.content, RegexOption.IGNORE_CASE) }
private val deviceCountValues by lazy {
    noLossRules.getValue("counts").jsonObject.flatMap { (qty, phrases) ->
        phrases.jsonArray.map { it.jsonPrimitive.content to qty.toLong() }
    }.toMap<String, Long?>() + ("tree" to null)
}
private val deviceCountSpace = Regex("[ \\t-]+")
private val deviceCountPattern by lazy {
    val counts = deviceCountValues.keys.sortedByDescending { it.length }
        .joinToString("|") { it.replace(" ", "[ \\t-]+") }
    Regex("""(?<![\p{L}\p{M}\p{N}_])($counts)(?=[ \t]+([\p{L}\p{M}\p{N} \t'’-]+))""", RegexOption.IGNORE_CASE)
}

private val countContainer = Regex("""^(?:bags?|box(?:es)?|cases?|cartons?|crates?|packs?|pallets?)[ \t]+of[ \t]+""", RegexOption.IGNORE_CASE)

private fun deviceCounts(line: String): List<Pair<Long?, String>> = buildList {
    for (match in deviceCountPattern.findAll(Normalizer.normalize(line, Normalizer.Form.NFC))) {
        val (count, following) = match.destructured
        val word = count.lowercase().replace(deviceCountSpace, " ")
        if (word !in deviceCountValues) continue
        val qty = deviceCountValues[word]
        add(qty to (normal(following) + " "))
        if (qty == null && countContainer.containsMatchIn(following)) {
            add(qty to (normal(countContainer.replaceFirst(following, "")) + " "))
        }
    }
}

private fun boundedName(name: String): String = " " + normal(name.replace("×", " x ")) + " "

/** Match the item named after the size in the typed line. Model row order can differ. */
private fun joinMeasurements(line: String, rows: List<F2Row>, left: MutableList<LeftRow>): List<F2Row> {
    val (sizes, itemRows) = rows.partition { measurementOnly.matches(it.name) }
    if (sizes.isEmpty() || itemRows.isEmpty()) return rows
    val items = itemRows.toMutableList()
    val segments = line.split(Regex("[,;\\r\\n]+")).map(::boundedName)
    val names = itemRows.map { boundedName(it.name) }
    for (size in sizes) {
        val key = boundedName(size.name)
        val matches = items.indices.filter { i ->
            val following = names[i].replaceFirst(key, " ").trim()
            val fits = key in names[i] || size.name.length + 1 + items[i].name.length <= 80
            fits && segments.any { segment -> "$key$following " in segment }
        }
        val index = matches.singleOrNull()
        if (index == null) {
            left += LeftRow(size.name, size.qty, size.age_years, "measurement")
            continue
        }
        val item = items[index]
        if (key !in boundedName(item.name)) items[index] = item.copy(name = size.name + " " + item.name)
    }
    return items
}

fun checkF2(line: String, items: List<LineRow>, rooms: List<RoomRef>, device: Boolean = false): F2Result {
    if (device && noLossLine.matches(line.trim())) return F2Result(ok = true, rows = emptyList(), dropped = 0, left = emptyList())
    fun isEmpty(row: LineRow): Boolean = row.name.trim().let { emptyName.matches(it) || (device && lossName.matches(it)) }
    val lineWords = aiWords(line).toSet()
    val stated = numbersIn(line).map { it.toLong() }.toSet()
    val sizes = sizeOrAgeOnly(line).map { it.toLong() }.toSet()
    val counts = if (device) deviceCounts(line) else emptyList()
    val rows = mutableListOf<F2Row>()
    val left = mutableListOf<LeftRow>()
    var needsQtyReview = false
    for (read in items) {
        if (isEmpty(read)) continue
        // A size or an age read as the count ("55 inch tv" read as 55 TVs) is one thing, and the row is kept.
        val r = if (read.qty in sizes) read.copy(qty = 1) else read
        // Every word normal() keeps must be in the line: short real names like "tv" stay, an unsaid "pc" is invented (R16b).
        val content = aiWords(r.name)
        val invented = content.isEmpty() || content.any { !lineWords.contains(it) }
        val namePrefix = content.joinToString(" ") + " "
        val countConflict = !invented && counts.any { (qty, following) ->
            qty != r.qty && following.startsWith(namePrefix)
        }
        val badQty = countConflict || (r.qty != 1L && !stated.contains(r.qty))
        if (countConflict) needsQtyReview = true
        val badAge = r.age_years != null && !stated.contains(r.age_years.toLong())
        if (invented || badQty || badAge) {
            left += LeftRow(r.name.trim(), r.qty, r.age_years, if (invented) "name" else if (badQty) "qty" else "age")
            continue
        }
        val want = r.room?.trim()?.lowercase()
        val room = if (want != null) {
            rooms.find {
                it.name.lowercase() == want || it.kind.replace("_", " ") == want.replace("_", " ")
            }
        } else {
            null
        }
        rows.add(
            F2Row(
                name = r.name.trim(),
                qty = r.qty,
                cat = r.cat,
                age_years = r.age_years,
                room = room?.name,
                room_id = room?.id,
            )
        )
    }
    // Every row the model gave is a word for no item ("nothing"): there is nothing to add, and no failed read.
    if (items.isNotEmpty() && items.all(::isEmpty)) {
        return F2Result(ok = true, rows = emptyList(), dropped = 0, left = emptyList())
    }
    val joined = joinMeasurements(line, rows, left)
    return if (joined.isNotEmpty() || needsQtyReview) {
        F2Result(ok = true, rows = joined, dropped = left.size, left = left)
    } else {
        F2Result(ok = false, reason = "empty", dropped = left.size, left = left)
    }
}

fun plainRow(line: String): LineRow {
    val t = line.trim()
    return LineRow(
        name = t.take(80),
        qty = 1L,
        cat = "other",
        age_years = null,
        room = null,
        original_words = t,
    )
}

private val LEADING_QUOTES = Regex("^[\"'“‘]+")
private val TRAILING_QUOTES = Regex("[\"'”’]+$")
private val DIGIT_RUN = Regex("\\d+")

private val damageNoteRules by lazy { Shared.json("rules/note-no-damage.json") }
private val noDamagePhrase by lazy { Regex(damageNoteRules.getValue("pattern").jsonPrimitive.content, RegexOption.IGNORE_CASE) }

fun keepOriginalNote(text: String): Boolean = noDamagePhrase.containsMatchIn(text)

private val deviceNoteContext by lazy { Shared.json("rules/note-device-context.json") }
private fun noteContextWords(key: String) = deviceNoteContext.getValue(key).jsonArray.map { it.jsonPrimitive.content }
private val missingNoteInformation by lazy { Regex(noteContextWords("missingInformation").joinToString("|"), RegexOption.IGNORE_CASE) }
private val uncertainNote by lazy { Regex(deviceNoteContext.getValue("uncertainNote").jsonPrimitive.content, RegexOption.IGNORE_CASE) }
private val lossClaims by lazy {
    val negatedLoss = deviceNoteContext.getValue("negatedLoss").jsonPrimitive.content
    noteContextWords("lossClaims").map { Regex("($negatedLoss)?(?:$it)", RegexOption.IGNORE_CASE) }
}
private val noteJoins by lazy { noteContextWords("joins").toSet() }
private val noteSkip by lazy { noteContextWords("skip").toSet() }
private val noteWord = Regex("""[\p{L}\p{M}\p{N}]+(?:['’][\p{L}\p{M}\p{N}]+)*""")
private val noteCurrency = Regex("""[$€£¥₹¢][ \t]*\d+(?:[.,]\d+)*|(?<!\d)\d+(?:[.,]\d+)*[ \t]*[$€£¥₹¢](?![ \t]*\d)|[$€£¥₹¢]""")
private val noteCurrencySpace = Regex("[ \\t]")

private fun statesLoss(text: String, claim: Regex): Boolean =
    claim.findAll(text).any { it.groups[1] == null }

private fun noteJoinPairs(text: String): List<String?> {
    val content = noteWord.findAll(text.lowercase()).map { it.value }.filterNot { it in noteSkip }.toList()
    return content.indices.filter { content[it] in noteJoins }.map { i ->
        content.getOrNull(i + 1)?.let { next -> content[i] + " " + next }
    }
}

fun checkF3Candidate(answer: String?, notes: String, itemName: String): NoteCheck {
    var t = (answer ?: "").trim()
    t = t.replace(LEADING_QUOTES, "").replace(TRAILING_QUOTES, "").trim()
    if (t.contains("\r") || t.contains("\n")) return NoteCheck(ok = false, reason = "lines")
    if (t.length < 10 || t.length > 200) return NoteCheck(ok = false, reason = "length")
    val words = t.split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (words.size > 25) return NoteCheck(ok = false, reason = "words")
    val signedAmounts = noteCurrency.findAll(notes).map { it.value.replace(noteCurrencySpace, "") }.toSet()
    if (noteCurrency.findAll(t).any {
        !DIGIT_RUN.containsMatchIn(it.value) || it.value.replace(noteCurrencySpace, "") !in signedAmounts
    }) return NoteCheck(ok = false, reason = "currency")
    if (Regex("http", RegexOption.IGNORE_CASE).containsMatchIn(t)) return NoteCheck(ok = false, reason = "forbidden")
    if (keepOriginalNote(notes) || noDamagePhrase.containsMatchIn(t)) return NoteCheck(ok = false, reason = "damage")
    val allowedDigits = DIGIT_RUN.findAll("$notes $itemName").map { it.value }.toSet()
    if (DIGIT_RUN.findAll(t).any { it.value !in allowedDigits }) return NoteCheck(ok = false, reason = "digits")
    return NoteCheck(ok = true, text = t)
}

fun checkF3(answer: String?, notes: String, itemName: String, deviceContext: Boolean = true): NoteCheck {
    val candidate = checkF3Candidate(answer, notes, itemName)
    val t = candidate.text ?: return candidate
    val answerDigits = DIGIT_RUN.findAll(t).map { it.value }.toSet()
    val missingDigits = DIGIT_RUN.findAll(notes).map { it.value }.filter { it !in answerDigits }.toList()
    if (missingDigits.isNotEmpty()) {
        val spelledNumbers = numbersIn(t.replace(DIGIT_RUN, "x")).toSet()
        if (missingDigits.any { it.length > 3 || it.toInt() !in spelledNumbers }) {
            return NoteCheck(ok = false, reason = "digits")
        }
    }
    if (deviceContext) {
        val statedJoins = noteJoinPairs(notes).toSet()
        if (uncertainNote.matches(notes.trim()) || missingNoteInformation.containsMatchIn(t) ||
            lossClaims.any { statesLoss(t, it) && !statesLoss(notes, it) } ||
            noteJoinPairs(t).any { it == null || it !in statedJoins }) {
            return NoteCheck(ok = false, reason = "context")
        }
    }
    return NoteCheck(ok = true, text = t)
}

private val pageMoney by lazy { Shared.json("rules/page-money-labels.json") }
private fun pageMoneyRule(name: String) = Regex(pageMoney.getValue(name).jsonPrimitive.content, RegexOption.IGNORE_CASE)
private val moneyLine by lazy { pageMoneyRule("line") }
private val contentsLabel by lazy { pageMoneyRule("contents") }
private val deductibleLabel by lazy { pageMoneyRule("deductible") }
private val labelSeparators = Regex("[^a-z]+", RegexOption.IGNORE_CASE)
private val fieldAmount = Regex("""(?:[$€£][ \t\u00a0\u202f]*)?(?:[0-9]{1,3}(?:[ \u00a0\u202f][0-9]{3})+\b|[0-9]+)(?:[.,][0-9]+)*(?:[ \t\u00a0\u202f]*[$€£])?""")
private val fieldCurrency = Regex("""[$€£]""")
private val otherContents = Regex("""\b(?:dwelling|building|coverage a|premium|deductible|deducible|franchise)\b""", RegexOption.IGNORE_CASE)
private val otherDeductible = Regex("""\b(?:wind|hail|hurricane|earthquake|flood|water damage|all (?:other )?perils|premium|contents|contenido|contenu|personal property)\b""", RegexOption.IGNORE_CASE)
private val coverHeading by lazy {
    val cover = Shared.json("rules/page-device-fields.json").getValue("cover").jsonPrimitive.content
    Regex("(?:$cover)+", RegexOption.IGNORE_CASE)
}

fun checkF5(a: PageAnswer, places: Int, device: Boolean = false): F5Result {
    var start = a.period_start
    var end = a.period_end
    if (start == null || end == null || !isRealDate(start) || !isRealDate(end) || !(start < end)) {
        start = null
        end = null
    }
    fun money(text: String?, label: Regex, otherLabel: Regex): Long? {
        val field = text?.trim().orEmpty()
        val match = moneyLine.matchEntire(field)
        val amount = if (match != null && label.matches(match.groupValues[1].replace(labelSeparators, " ").trim())) {
            match.groupValues[2]
        } else {
            if (!device || otherLabel.containsMatchIn(field) || '%' in field) return null
            val only = fieldAmount.findAll(field).take(2).toList().singleOrNull() ?: return null
            val before = field.substring(0, only.range.first).trimEnd()
            if (fieldCurrency.findAll(only.value).count() != 1 || before.endsWith('-') || before.endsWith('−')) return null
            only.value
        }
        val r = parseMoney(amount, places, 9_007_199_254_740_991L)
        return if (r is MoneyResult.Ok) r.minor else null
    }
    val name = a.insured_name?.trim().orEmpty()
    val form = PageForm(
        insured_name = if (device && coverHeading.matches(name)) "" else name,
        address = a.address?.trim() ?: "",
        policy_number = a.policy_number?.trim() ?: "",
        contents_limit_minor = money(a.contents_limit_text, contentsLabel, otherContents),
        deductible_minor = money(a.deductible_text, deductibleLabel, otherDeductible),
        period_start = start,
        period_end = end,
    )
    val entries: List<Pair<String, Any?>> = listOf(
        "insured_name" to form.insured_name,
        "address" to form.address,
        "policy_number" to form.policy_number,
        "contents_limit_minor" to form.contents_limit_minor,
        "deductible_minor" to form.deductible_minor,
        "period_start" to form.period_start,
        "period_end" to form.period_end,
    )
    val marks = entries.filter { (_, v) -> v != null && v != "" }.map { it.first }
    return F5Result(form, marks)
}

fun checkF7(
    suggestions: List<String>,
    onList: List<String>,
    shown: List<String>,
    builtin: List<BuiltinReminder>,
    max: Int = 8,
): List<Pill> {
    val taken = (onList + shown).map { normal(it) }.toMutableSet()
    val catOf = builtin.associate { normal(it.name) to it.category }
    val out = mutableListOf<Pill>()
    val digitOrCurrency = Regex("[\\d$€£¥₹¢]")
    for (s in suggestions) {
        val k = normal(s)
        if (k.isEmpty() || taken.contains(k) || digitOrCurrency.containsMatchIn(s)) continue
        taken.add(k)
        out.add(Pill(name = s.trim(), source = "model", category = catOf[k] ?: "other"))
    }
    if (out.size < 3) {
        for (b in builtin) {
            if (out.size >= 3) break
            val k = normal(b.name)
            if (taken.contains(k)) continue
            taken.add(k)
            out.add(Pill(name = b.name, source = "builtin", category = b.category))
        }
    }
    return out.take(max)
}

fun builtinPills(
    onList: List<String>,
    shown: List<String>,
    builtin: List<BuiltinReminder>,
    max: Int = 8,
): List<Pill> {
    if (checkF7(emptyList(), onList, shown, builtin, max).size < 3 && builtin.isEmpty()) {
        return emptyList()
    }
    val taken = (onList + shown).map { normal(it) }.toSet()
    return builtin
        .filter { !taken.contains(normal(it.name)) }
        .take(max)
        .map { Pill(name = it.name, source = "builtin", category = it.category) }
}

fun checkF8(sent: List<Int>, estimates: List<PriceEntry>, places: Int): F8Result {
    val seen = estimates.map { it.n }
    val unique = seen.toSet()
    val sentSet = sent.toSet()
    if (unique.size != seen.size || seen.size != sent.size || seen.any { !sentSet.contains(it) }) {
        return F8Result(ok = false, reason = "ids")
    }
    val ranges = mutableMapOf<Int, PriceRange>()
    val noPrice = mutableListOf<Int>()
    for (e in estimates) {
        val ok = e.low != null && e.high != null && e.low <= e.high && e.high <= 10L * e.low
        val low = if (ok) majorToMinor(e.low, places) else null
        val high = if (ok) majorToMinor(e.high, places) else null
        if (low == null || high == null || high > UNIT_MAX) {
            noPrice.add(e.n)
        } else {
            ranges[e.n] = PriceRange(low, high)
        }
    }
    return F8Result(ok = true, ranges = ranges, noPrice = noPrice)
}

private fun priceRank(state: String): Int = when (state) {
    "confirmed" -> 2
    "estimate" -> 1
    else -> 0
}

fun mergeRows(a: MergeRow, b: MergeRow): MergeResult {
    val aIsOlder = a.created_at < b.created_at || (a.created_at == b.created_at && a.id <= b.id)
    val older = if (aIsOlder) a else b
    val newer = if (aIsOlder) b else a

    val price = if (priceRank(newer.price_state) > priceRank(older.price_state)) newer else older

    val combinedPhotos = (older.photo_ids + newer.photo_ids).distinct().take(12)
    val keep = older.copy(
        qty = maxOf(older.qty, newer.qty),
        photo_ids = combinedPhotos,
        price_state = price.price_state,
        unit_price_minor = price.unit_price_minor,
        est_low_minor = price.est_low_minor,
        est_high_minor = price.est_high_minor,
        price_origin = price.price_origin,
        price_checked = price.price_checked,
        age_years = older.age_years ?: newer.age_years,
        condition = older.condition ?: newer.condition,
        brand_model = if (older.brand_model.isNotEmpty()) older.brand_model else newer.brand_model,
        damage_note = if (newer.damage_note.length > older.damage_note.length) newer.damage_note else older.damage_note,
    )
    return MergeResult(keep = keep, deleteId = newer.id)
}
