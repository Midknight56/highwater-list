package com.midknightltd.highwaterlist.logic

const val UNIT_MAX: Long = 99_999_999L
const val QTY_MAX: Long = 999L
const val ROWS_MAX: Long = 2000L
const val LINE_MAX: Long = QTY_MAX * UNIT_MAX
const val CLAIM_MAX: Long = ROWS_MAX * LINE_MAX

sealed interface MoneyResult {
    val ok: Boolean
    val minor: Long?
    val reason: String?

    data class Ok(override val minor: Long) : MoneyResult {
        override val ok: Boolean = true
        override val reason: String? = null
    }

    data class Fail(override val reason: String) : MoneyResult {
        override val ok: Boolean = false
        override val minor: Long? = null
    }
}

private val CURRENCY_PREFIX = Regex("""^[A-Z]{3}(?=[\s\u00A0\u202F\d$€£¥₹¢])""")
private val CURRENCY_SUFFIX = Regex("""(?<=[\d\s\u00A0\u202F])[A-Z]{3}$""")
private val SIGNS = Regex("""[\s\u00A0\u202F$€£¥₹¢]""")
private val VALID_CHARS = Regex("""^[0-9.,]+$""")

private fun groupsOk(parts: List<String>): Boolean {
    return parts[0].length in 1..3 && parts.drop(1).all { it.length == 3 && it.all { c -> c.isDigit() } }
}

fun parseMoney(text: String?, places: Int, max: Long = UNIT_MAX): MoneyResult {
    var raw = (text ?: "").trim()
    raw = raw.replace(CURRENCY_PREFIX, "").replace(CURRENCY_SUFFIX, "")
    val s = raw.replace(SIGNS, "")
    if (s.isEmpty()) return MoneyResult.Fail("empty")
    if (!VALID_CHARS.matches(s) || !s.any { it.isDigit() }) return MoneyResult.Fail("invalid")

    var intStr = s
    var fracStr = ""
    val lastComma = s.lastIndexOf(',')
    val lastDot = s.lastIndexOf('.')
    if (lastComma >= 0 && lastDot >= 0) {
        val dec = if (lastComma > lastDot) ',' else '.'
        val at = s.lastIndexOf(dec)
        intStr = s.substring(0, at).replace(".", "").replace(",", "")
        fracStr = s.substring(at + 1)
        if (fracStr.contains('.') || fracStr.contains(',')) return MoneyResult.Fail("invalid")
    } else if (lastComma >= 0 || lastDot >= 0) {
        val mark = if (lastComma >= 0) ',' else '.'
        val parts = s.split(mark)
        val many = parts.size > 2
        val thousands: Boolean
        if (many) {
            if (!groupsOk(parts)) return MoneyResult.Fail("invalid")
            thousands = true
        } else if (places == 0) {
            if (!groupsOk(parts)) return MoneyResult.Fail("invalid")
            thousands = true
        } else if (places == 3) {
            thousands = false
        } else {
            thousands = parts[1].length == 3 && parts[0].isNotEmpty()
        }
        if (thousands) {
            intStr = parts.joinToString("")
        } else {
            intStr = parts[0]
            fracStr = parts[1]
        }
    }
    if (fracStr.length > places) return MoneyResult.Fail("decimals")
    if (intStr.isEmpty() && fracStr.isEmpty()) return MoneyResult.Fail("invalid")

    val whole = if (intStr.isEmpty()) 0L else (intStr.toLongOrNull() ?: return MoneyResult.Fail("cap"))
    val paddedFrac = (fracStr + "0".repeat(places)).take(places)
    val fracMinor = if (paddedFrac.isEmpty()) 0L else (paddedFrac.toLongOrNull() ?: return MoneyResult.Fail("invalid"))

    var mult = 1L
    for (i in 0 until places) mult *= 10L
    if (mult > 0L && whole > (Long.MAX_VALUE - fracMinor) / mult) return MoneyResult.Fail("cap")
    val minor = whole * mult + fracMinor
    if (minor > 9007199254740991L) return MoneyResult.Fail("cap")
    if (minor <= 0L) return MoneyResult.Fail("zero")
    if (minor > max) return MoneyResult.Fail("cap")
    return MoneyResult.Ok(minor)
}

fun plainAmount(minor: Long, places: Int): String {
    if (places == 0) return minor.toString()
    val neg = minor < 0
    val absStr = kotlin.math.abs(minor).toString().padStart(places + 1, '0')
    val prefix = if (neg) "-" else ""
    return prefix + absStr.substring(0, absStr.length - places) + "." + absStr.takeLast(places)
}

fun formatMoney(minor: Long, currency: String, places: Int, locale: String? = null): String {
    return "$currency ${plainAmount(minor, places)}"
}

fun majorToMinor(major: Long, places: Int): Long? {
    if (major < 1L) return null
    var mult = 1L
    for (i in 0 until places) mult *= 10L
    if (major > UNIT_MAX / mult) return null
    val minor = major * mult
    return if (minor <= UNIT_MAX) minor else null
}
