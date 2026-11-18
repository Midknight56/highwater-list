package com.midknightltd.highwaterlist.logic

data class LimitStatus(
    val status: String,
    val diff: Long,
)

data class LimitCard(
    val scope: String,
    val item_ids: List<String>,
    val amount_minor: Long?,
)

data class LimitListedResult(
    val listed: Long,
    val covered: Int,
    val missing: Int,
    val status: String,
    val diff: Long,
)

interface IdentifiedPricedRow : PricedRow {
    val id: String
}

data class SimpleIdentifiedPricedRow(
    override val id: String,
    override val qty: Long,
    override val confirmed: Boolean,
    override val price_state: String,
    override val unit_price_minor: Long? = null,
    override val est_low_minor: Long? = null,
    override val est_high_minor: Long? = null,
    override val price_checked: Boolean = false,
) : IdentifiedPricedRow

fun limitStatus(listed: Long, amount: Long, covered: Int): LimitStatus {
    if (covered == 0) return LimitStatus("nothing", 0L)
    if (listed > amount) return LimitStatus("over", listed - amount)
    if (listed == amount) return LimitStatus("at", 0L)
    return LimitStatus("under", amount - listed)
}

fun limitListed(card: LimitCard, items: List<IdentifiedPricedRow>): LimitListedResult? {
    if (card.scope == "quote_only" || card.amount_minor == null) return null
    val byId = items.associateBy { it.id }
    var covered = 0
    var missing = 0
    var listed = 0L
    val rows = if (card.scope == "whole_claim") {
        items
    } else {
        card.item_ids.mapNotNull { id ->
            val r = byId[id]
            if (r == null) missing++
            r
        }
    }
    for (r in rows) {
        if (!r.confirmed) continue
        covered++
        listed += rowValue(r)
    }
    val ls = limitStatus(listed, card.amount_minor, covered)
    return LimitListedResult(
        listed = listed,
        covered = covered,
        missing = missing,
        status = ls.status,
        diff = ls.diff,
    )
}
