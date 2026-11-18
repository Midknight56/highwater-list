package com.midknightltd.highwaterlist.logic

interface PricedRow {
    val qty: Long
    val confirmed: Boolean
    val price_state: String
    val unit_price_minor: Long?
    val est_low_minor: Long?
    val est_high_minor: Long?
    val price_checked: Boolean
}

data class SimplePricedRow(
    override val qty: Long,
    override val confirmed: Boolean,
    override val price_state: String,
    override val unit_price_minor: Long? = null,
    override val est_low_minor: Long? = null,
    override val est_high_minor: Long? = null,
    override val price_checked: Boolean = false,
) : PricedRow

data class TotalsResult(
    val items: Int,
    val documented: Long,
    val estimated: Long,
    val checked: Int,
    val estimates: Int,
    val fill: Double,
)

fun mid(low: Long, high: Long): Long {
    return (low + high + 1L) / 2L
}

fun rowValue(r: PricedRow): Long {
    if (r.price_state == "confirmed" && r.unit_price_minor != null) return r.qty * r.unit_price_minor!!
    if (r.price_state == "estimate" && r.est_low_minor != null && r.est_high_minor != null) {
        return r.qty * mid(r.est_low_minor!!, r.est_high_minor!!)
    }
    return 0L
}

fun totals(rows: List<PricedRow>): TotalsResult {
    var documented = 0L
    var estimated = 0L
    var items = 0
    var checked = 0
    var estimates = 0
    for (r in rows) {
        if (!r.confirmed) continue
        items++
        if (r.price_state == "confirmed" && r.unit_price_minor != null) {
            documented += r.qty * r.unit_price_minor!!
            if (r.price_checked) checked++
        } else if (r.price_state == "estimate") {
            estimated += rowValue(r)
            estimates++
        }
    }
    val fill = if (items == 0) 0.0 else checked.toDouble() / items.toDouble()
    return TotalsResult(items, documented, estimated, checked, estimates, fill)
}
