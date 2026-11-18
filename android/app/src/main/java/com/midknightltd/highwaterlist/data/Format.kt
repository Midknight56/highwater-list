package com.midknightltd.highwaterlist.data

import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Currency
import java.util.Locale

object Format {
    private val dateOnlyFormat = DateTimeFormatter.ofPattern("EEE d MMM", Locale.US)
    private val dateTimeFormat = DateTimeFormatter.ofPattern("EEE d MMM, h:mm a", Locale.US)
    private val zone = ZoneId.systemDefault()

    fun date(isoDate: String): String {
        return runCatching {
            val d = LocalDate.parse(isoDate.take(10))
            dateOnlyFormat.format(d)
        }.getOrDefault(isoDate)
    }

    fun dateTime(isoTimestamp: String): String {
        return runCatching {
            val instant = Instant.parse(isoTimestamp)
            val zdt = instant.atZone(zone)
            dateTimeFormat.format(zdt)
        }.getOrElse { date(isoTimestamp) }
    }

    fun clock(epochMs: Long): String {
        val instant = Instant.ofEpochMilli(epochMs)
        val zdt = instant.atZone(zone)
        return DateTimeFormatter.ofPattern("h:mm a", Locale.US).format(zdt)
    }

    fun currencySymbol(code: String): String {
        return when (code.uppercase()) {
            "USD" -> "$"
            "CAD" -> "CA$"
            "GBP" -> "£"
            "EUR" -> "€"
            "AUD" -> "A$"
            "JMD" -> "J$"
            "BBD" -> "BBD$"
            "BSD" -> "BSD$"
            "TTD" -> "TT$"
            "XCD" -> "EC$"
            "MXN" -> "MX$"
            else -> try {
                Currency.getInstance(code).symbol
            } catch (_: Exception) {
                code
            }
        }
    }

    fun money(minor: Long, currency: String = "USD", places: Int = 2): String {
        val sym = currencySymbol(currency)
        val sign = if (minor < 0) "-" else ""
        val absVal = kotlin.math.abs(minor)
        return if (places == 0) {
            val nf = NumberFormat.getIntegerInstance(Locale.US)
            "$sign$sym${nf.format(absVal)}"
        } else {
            var mult = 1.0
            for (i in 0 until places) mult *= 10.0
            val major = absVal / mult
            val nf = NumberFormat.getNumberInstance(Locale.US).apply {
                minimumFractionDigits = places
                maximumFractionDigits = places
            }
            "$sign$sym${nf.format(major)}"
        }
    }
}

object Money {
    fun parse(text: String?, places: Int, max: Long = com.midknightltd.highwaterlist.logic.UNIT_MAX) =
        com.midknightltd.highwaterlist.logic.parseMoney(text, places, max)
    fun plainAmount(minor: Long, places: Int): String =
        com.midknightltd.highwaterlist.logic.plainAmount(minor, places)
}
