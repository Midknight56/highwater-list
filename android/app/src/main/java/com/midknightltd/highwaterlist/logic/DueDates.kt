package com.midknightltd.highwaterlist.logic

import java.time.LocalDate
import java.time.format.DateTimeParseException

data class DueInput(
    val date_mode: String?,
    val start: String?,
    val days: Long?,
    val exact_due_date: String?,
)

data class DueResult(
    val due: String?,
    val left: Long?,
    val words: String,
)

private val ISO_DATE_REGEX = Regex("""^\d{4}-\d{2}-\d{2}$""")

fun dayNumber(iso: String): Long {
    return LocalDate.parse(iso).toEpochDay()
}

fun isoFromDay(n: Long): String {
    return LocalDate.ofEpochDay(n).toString()
}

fun isRealDate(iso: String?): Boolean {
    if (iso == null || !ISO_DATE_REGEX.matches(iso)) return false
    return try {
        val parsed = LocalDate.parse(iso)
        parsed.toString() == iso
    } catch (_: DateTimeParseException) {
        false
    }
}

fun addDays(iso: String, days: Long): String {
    return LocalDate.parse(iso).plusDays(days).toString()
}

fun leftWords(left: Long): String {
    if (left >= 2) return "$left days left"
    if (left == 1L) return "1 day left"
    if (left == 0L) return "Due today"
    if (left == -1L) return "1 day late"
    return "${-left} days late"
}

fun dueTone(left: Long): String {
    if (left <= 3) return "flare"
    if (left <= 14) return "amber"
    return "normal"
}

fun dueFor(c: DueInput, today: String): DueResult {
    if (c.date_mode == "exact_date") {
        if (!isRealDate(c.exact_due_date)) return DueResult(due = null, left = null, words = "Needs a date")
        val left = dayNumber(c.exact_due_date!!) - dayNumber(today)
        return DueResult(due = c.exact_due_date, left = left, words = leftWords(left))
    }
    if (c.date_mode == "calendar_days") {
        if (!isRealDate(c.start) || c.days == null) return DueResult(due = null, left = null, words = "Needs a start date")
        val due = addDays(c.start!!, c.days)
        val left = dayNumber(due) - dayNumber(today)
        return DueResult(due = due, left = left, words = leftWords(left))
    }
    return DueResult(due = null, left = null, words = "Read the rule")
}

fun startFor(countsFrom: String?, startDate: String?, lossDate: String): String? {
    return if (countsFrom == "loss_date") lossDate else startDate
}
