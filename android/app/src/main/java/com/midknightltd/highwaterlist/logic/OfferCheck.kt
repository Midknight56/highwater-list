package com.midknightltd.highwaterlist.logic

import java.math.BigInteger
import kotlin.math.max

data class OfferRowResult(
    val cut: Long,
    val paidInFull: Boolean,
    val cutPctTenths: Long,
    val cutPctText: String,
)

fun offerRow(line: Long, paid: Long): OfferRowResult {
    val cut = max(0L, line - paid)
    val tenths = if (line == 0L) 0L else (cut * 2000L + line) / (2L * line)
    return OfferRowResult(
        cut = cut,
        paidInFull = paid >= line,
        cutPctTenths = tenths,
        cutPctText = "${tenths / 10L}.${tenths % 10L}",
    )
}

interface EligibleOffer {
    val line: Long
    val paid: Long
}

data class SimpleEligibleOffer(
    override val line: Long,
    override val paid: Long,
) : EligibleOffer

private data class CutRatio(val c: BigInteger, val l: BigInteger)

private fun greater(a: CutRatio, b: CutRatio): Boolean {
    return a.c.multiply(b.l) > b.c.multiply(a.l)
}

fun flatFlag(rows: List<EligibleOffer>): Boolean {
    val cut = rows
        .map { CutRatio(BigInteger.valueOf(max(0L, it.line - it.paid)), BigInteger.valueOf(it.line)) }
        .filter { it.c > BigInteger.ZERO && it.l > BigInteger.ZERO }
    if (cut.size < 5) return false
    var hi = cut[0]
    var lo = cut[0]
    for (r in cut) {
        if (greater(r, hi)) hi = r
        if (greater(lo, r)) lo = r
    }
    val diff = (hi.c.multiply(lo.l)).subtract(lo.c.multiply(hi.l))
    val left = BigInteger.valueOf(200L).multiply(diff)
    val right = hi.l.multiply(lo.l)
    return left <= right
}

val NOT_USUALLY_CUT = listOf("art_antiques", "jewelry_watches", "books_media_software")

interface OfferItem {
    val id: String
    val qty: Long
    val confirmed: Boolean
    val price_state: String
    val unit_price_minor: Long?
    val insurer_paid_minor: Long?
    val category: String
}

data class SimpleOfferItem(
    override val id: String,
    override val qty: Long,
    override val confirmed: Boolean,
    override val price_state: String,
    override val unit_price_minor: Long?,
    override val insurer_paid_minor: Long?,
    override val category: String,
) : OfferItem

data class OfferRowDetail(
    val id: String,
    val category: String,
    val line: Long,
    val paid: Long,
    val cut: Long,
    val paidInFull: Boolean,
    val cutPctTenths: Long,
    val cutPctText: String,
)

data class OfferSummaryResult(
    val rows: List<OfferRowDetail>,
    val heldBack: Long,
    val flat: Boolean,
    val flatRows: List<String>,
    val notCut: List<String>,
)

fun offerSummary(items: List<OfferItem>): OfferSummaryResult {
    val eligible = items.filter {
        it.confirmed && it.price_state == "confirmed" && it.unit_price_minor != null && it.insurer_paid_minor != null
    }
    val rows = eligible.map { i ->
        val line = i.qty * i.unit_price_minor!!
        val r = offerRow(line, i.insurer_paid_minor!!)
        OfferRowDetail(
            id = i.id,
            category = i.category,
            line = line,
            paid = i.insurer_paid_minor!!,
            cut = r.cut,
            paidInFull = r.paidInFull,
            cutPctTenths = r.cutPctTenths,
            cutPctText = r.cutPctText,
        )
    }
    val heldBack = rows.sumOf { it.cut }
    val flatEligible = rows.map { SimpleEligibleOffer(it.line, it.paid) }
    val flat = flatFlag(flatEligible)
    val flatRows = if (flat) rows.filter { it.cut > 0L }.map { it.id } else emptyList()
    val notCut = rows.filter { it.cut > 0L && it.category in NOT_USUALLY_CUT }.map { it.id }
    return OfferSummaryResult(
        rows = rows,
        heldBack = heldBack,
        flat = flat,
        flatRows = flatRows,
        notCut = notCut,
    )
}
