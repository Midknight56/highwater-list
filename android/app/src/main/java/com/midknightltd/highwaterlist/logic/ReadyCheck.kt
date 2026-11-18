package com.midknightltd.highwaterlist.logic

interface ReadyItem {
    val confirmed: Boolean
    val price_state: String
    val price_checked: Boolean
    val age_years: Int?
    val condition: String?
    val photo_ids: List<String>
}

data class SimpleReadyItem(
    override val confirmed: Boolean,
    override val price_state: String,
    override val price_checked: Boolean,
    override val age_years: Int? = null,
    override val condition: String? = null,
    override val photo_ids: List<String> = emptyList(),
) : ReadyItem

data class ReadyCheckResult(
    val unconfirmed: Int,
    val unchecked_price: Int,
    val no_age: Int,
    val pairs: Int,
    val no_condition: Int,
    val no_photo: Int,
    val ready: Boolean,
    val empty: Boolean,
)

fun readyCheck(items: List<ReadyItem>, pairs: Int): ReadyCheckResult {
    val live = items.filter { it.confirmed }
    val unconfirmed = items.size - live.size
    val unchecked_price = live.count { it.price_state != "confirmed" || !it.price_checked }
    val no_age = live.count { it.age_years == null }
    val no_condition = live.count { it.condition == null }
    val no_photo = live.count { it.photo_ids.isEmpty() }
    val empty = items.isEmpty()
    val ready = !empty && unconfirmed == 0 && unchecked_price == 0 && no_age == 0 && pairs == 0
    return ReadyCheckResult(
        unconfirmed = unconfirmed,
        unchecked_price = unchecked_price,
        no_age = no_age,
        pairs = pairs,
        no_condition = no_condition,
        no_photo = no_photo,
        ready = ready,
        empty = empty,
    )
}
