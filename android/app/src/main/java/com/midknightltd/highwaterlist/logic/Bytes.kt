package com.midknightltd.highwaterlist.logic

private val UNITS = listOf(
    "KB" to 1_000L,
    "MB" to 1_000_000L,
    "GB" to 1_000_000_000L,
    "TB" to 1_000_000_000_000L,
)

/** Round n / size half up to d decimals, as an integer count of 10^-d units. */
private fun scaled(n: Long, size: Long, d: Int): Long {
    val f = if (d == 0) 1L else 10L
    return (n * f * 2 + size) / (size * 2)
}

fun bytesText(n: Long): String {
    if (n < 1000L) return "$n bytes"
    for (u in UNITS.indices) {
        val (unit, size) = UNITS[u]
        var d = if (unit == "KB") 0 else 1
        var s = scaled(n, size, d)
        if (unit == "MB" && s >= 100) {
            d = 0
            s = scaled(n, size, 0)
        }
        val pow = if (d == 0) 1L else 10L
        if (s >= 1000L * pow && u < UNITS.size - 1) continue
        val text = if (d == 0) s.toString() else "${s / 10}.${s % 10}"
        return "$text $unit"
    }
    return "$n bytes"
}
