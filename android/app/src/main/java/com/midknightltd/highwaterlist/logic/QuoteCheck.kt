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

fun numbersIn(text: String): List<Int> {
    val out = mutableListOf<Int>()
    val cleaned = text.replace(Regex("""[^\p{L}\p{N}\s-]"""), " ")
    val t = tokens(cleaned)
    var i = 0
    while (i < t.size) {
        if (Regex("""^\d+$""").matches(t[i])) {
            t[i].toIntOrNull()?.let { out.add(it) }
            i++
            continue
        }
        val sub = t.subList(i, t.size)
        val r = readNumber(sub)
        if (r != null && r.used > 0 && !t[i][0].isDigit()) {
            out.add(r.value)
            i += r.used
        } else {
            i++
        }
    }
    return out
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
