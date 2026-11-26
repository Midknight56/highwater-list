package com.midknightltd.highwaterlist.logic

import java.text.Normalizer

data class SentPage(
    val page: Int,
    val text: String,
)

data class QuoteResult(
    val found: Boolean,
    val page: Int? = null,
    val endPage: Int? = null,
    val places: Int? = null,
    val reason: String? = null,
)

data class TimingDaysResult(
    val days: Int?,
    val date_mode: String,
)

fun norm(s: String?): String {
    val n = Normalizer.normalize(s ?: "", Normalizer.Form.NFKC)
    return n
        .replace(Regex("""[‘’‚‛′]"""), "'")
        .replace(Regex("""[“”„‟″]"""), "\"")
        .replace(Regex("""[–—−]"""), "-")
        .replace('\u00A0', ' ')
        .replace("\u00AD", "")
        .replace(Regex("""\s+"""), " ")
        .trim()
}

fun joinHyphens(s: String): String {
    return s.replace(Regex("""([a-z])- ([a-z])""")) { "${it.groupValues[1]}${it.groupValues[2]}" }
}

private val DIGIT_AFTER = Regex("""^(\d|[.,]\d)""")

fun amountInQuote(amountText: String, quote: String): Boolean {
    val a = norm(amountText)
    val q = norm(quote)
    if (a.isEmpty()) return false
    var at = q.indexOf(a)
    while (at >= 0) {
        val before = if (at == 0) "" else q[at - 1].toString()
        val after = q.substring(at + a.length)
        val beforeHasDigit = before.isNotEmpty() && before[0].isDigit()
        val afterDigit = DIGIT_AFTER.containsMatchIn(after)
        if (!beforeHasDigit && !afterDigit) return true
        at = q.indexOf(a, at + 1)
    }
    return false
}

private fun crosses(joined: String, q: String, splitAt: Int): Boolean {
    var at = joined.indexOf(q)
    while (at >= 0) {
        if (at < splitAt && at + q.length > splitAt + 1) return true
        at = joined.indexOf(q, at + 1)
    }
    return false
}

fun findQuote(
    pages: List<SentPage>,
    quote: String,
    amountText: String? = null,
    timingText: String? = null,
): QuoteResult {
    val q = norm(quote)
    if (q.isEmpty()) return QuoteResult(found = false, reason = "not_found")
    if (amountText != null && !amountInQuote(amountText, quote)) return QuoteResult(found = false, reason = "amount")
    if (timingText != null && !q.contains(norm(timingText))) return QuoteResult(found = false, reason = "timing")
    val hits = mutableListOf<Pair<Int, Int>>()
    val byNumber = pages.associate { it.page to norm(it.text) }
    for (p in pages) {
        val t = byNumber[p.page] ?: ""
        if (t.contains(q) || joinHyphens(t).contains(q)) hits.add(Pair(p.page, p.page))
    }
    for (p in pages) {
        val a = byNumber[p.page] ?: ""
        val b = byNumber[p.page + 1] ?: continue
        val plain = "$a $b"
        if (crosses(plain, q, a.length) || crosses(joinHyphens(plain), q, joinHyphens(a).length)) {
            hits.add(Pair(p.page, p.page + 1))
        }
    }
    if (hits.isEmpty()) return QuoteResult(found = false, reason = "not_found")
    hits.sortWith(compareBy({ it.first }, { it.second }))
    val first = hits[0]
    return QuoteResult(found = true, page = first.first, endPage = first.second, places = hits.size)
}

private val ONES = mapOf("one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6, "seven" to 7, "eight" to 8, "nine" to 9)
private val TEENS = mapOf(
    "ten" to 10, "eleven" to 11, "twelve" to 12, "thirteen" to 13, "fourteen" to 14,
    "fifteen" to 15, "sixteen" to 16, "seventeen" to 17, "eighteen" to 18, "nineteen" to 19,
)
private val TENS = mapOf(
    "twenty" to 20, "thirty" to 30, "forty" to 40, "fifty" to 50,
    "sixty" to 60, "seventy" to 70, "eighty" to 80, "ninety" to 90,
)

private data class ReadNumResult(val value: Int, val used: Int)

private fun readNumber(t: List<String>): ReadNumResult? {
    val first = t.getOrNull(0) ?: ""
    if (Regex("""^\d{1,3}$""").matches(first)) return ReadNumResult(first.toInt(), 1)
    var i = 0
    var value = 0
    var any = false
    if (ONES.containsKey(t.getOrNull(i)) && t.getOrNull(i + 1) == "hundred") {
        value += ONES[t[i]]!! * 100
        i += 2
        any = true
        while (t.getOrNull(i) == "and") i++
    }
    val w = t.getOrNull(i)
    if (w != null && TENS.containsKey(w)) {
        value += TENS[w]!!
        i++
        any = true
        val nextW = t.getOrNull(i)
        if (nextW != null && ONES.containsKey(nextW)) {
            value += ONES[nextW]!!
            i++
        }
    } else if (w != null && TEENS.containsKey(w)) {
        value += TEENS[w]!!
        i++
        any = true
    } else if (w != null && ONES.containsKey(w)) {
        value += ONES[w]!!
        i++
        any = true
    }
    return if (any) ReadNumResult(value, i) else null
}

private fun tokens(s: String): List<String> {
    return norm(s).lowercase().replace("-", " ").split(" ").filter { it.isNotEmpty() }
}

fun numberFromWords(s: String): Int? {
    val t = tokens(s)
    val r = readNumber(t) ?: return null
    if (r.value < 1 || r.value > 999) return null
    val next = t.getOrNull(r.used)
    if (next != null && Regex("""^\(\d+\)$""").matches(next)) {
        val parenVal = next.substring(1, next.length - 1).toIntOrNull()
        if (parenVal != r.value) return null
    }
    return r.value
}

/** Each number in the words, with the place of the word that follows it. */
private fun numberSpans(t: List<String>): List<Pair<Int, Int>> {
    val out = mutableListOf<Pair<Int, Int>>()
    var i = 0
    while (i < t.size) {
        if (Regex("""^\d+$""").matches(t[i])) {
            val value = t[i].toIntOrNull()
            i++
            if (value != null) out.add(value to i)
            continue
        }
        val r = readNumber(t.subList(i, t.size))
        if (r != null && r.used > 0 && !t[i][0].isDigit()) {
            i += r.used
            out.add(r.value to i)
        } else {
            i++
        }
    }
    return out
}

private fun plainWords(text: String): List<String> = tokens(text.replace(Regex("""[^\p{L}\p{N}\s-]"""), " "))

/** Every count a text states: digit runs, and number words read by the 6g reader ("two", "ninety nine"). */
fun numbersIn(text: String): List<Int> = numberSpans(plainWords(text)).map { it.first }

/** A number before one of these is a size or an age, never a count of things. */
private val MEASURES = setOf("inch", "inches", "ft", "foot", "feet", "cm", "mm", "l", "litre", "litres", "liter", "liters",
    "kg", "lb", "lbs", "w", "watt", "watts", "volt", "volts", "year", "years", "yr", "yrs", "month", "months", "seater")

/** "55 in tv" is a size; "12 in the garage" counts things. */
private val AFTER_PLACE_IN = setOf("the", "a", "an", "my", "our", "each")

/** The numbers a text gives only as a size or an age: 55 in "55 inch tv", 3 in "3 years old". */
fun sizeOrAgeOnly(text: String): Set<Int> {
    // 55" and 65in are written without a space.
    val t = plainWords(
        text.replace(Regex("""(\d)\s*(?:"|”|″|'')"""), "$1 inch ")
            .replace(Regex("""(\d)in\b""", RegexOption.IGNORE_CASE), "$1 inch")
            .replace(Regex("""(\d)(?=\p{L})"""), "$1 "),
    )
    val sizes = mutableSetOf<Int>()
    val counts = mutableSetOf<Int>()
    for ((value, next) in numberSpans(t)) {
        val word = t.getOrNull(next)
        val measured = word in MEASURES || (word == "in" && value >= 10 && t.getOrNull(next + 1) !in AFTER_PLACE_IN)
        (if (measured) sizes else counts).add(value)
    }
    return sizes - counts
}

fun timingDays(text: String): TimingDaysResult {
    val none = TimingDaysResult(days = null, date_mode = "quote_only")
    var t = tokens(text)
    if (t.getOrNull(0) == "within") t = t.drop(1)
    val r = readNumber(t) ?: return none
    if (r.value < 1 || r.value > 999) return none
    var i = r.used
    val next = t.getOrNull(i)
    if (next != null && Regex("""^\(\d+\)$""").matches(next)) {
        val parenVal = next.substring(1, next.length - 1).toIntOrNull()
        if (parenVal != r.value) return none
        i++
    }
    if (t.getOrNull(i) == "calendar") i++
    val dayWord = t.getOrNull(i)
    if (dayWord != "days" && dayWord != "day") return none
    return TimingDaysResult(days = r.value, date_mode = "calendar_days")
}

fun isScan(pageTexts: List<String>): Boolean {
    return pageTexts.sumOf { norm(it).length } < 200
}

fun pageReadable(text: String): Boolean {
    return Regex("""[\p{L}\p{N}]""").findAll(text).count() >= 20
}
