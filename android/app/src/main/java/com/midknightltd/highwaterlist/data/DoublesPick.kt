package com.midknightltd.highwaterlist.data

import com.midknightltd.highwaterlist.logic.MergeRow
import com.midknightltd.highwaterlist.logic.mergeRows

/** The most photos a row keeps, as web S08 and mergeRows. */
const val MERGE_PHOTO_MAX = 12

/**
 * What the person must pick before two rows merge, as web S08 PairCard: the price when both rows are priced and the
 * prices differ, the note when both have a note and the notes differ, and the photos when the two hold more than 12.
 */
data class PairPicks(val priceDiff: Boolean, val noteDiff: Boolean, val allPhotos: List<String>) {
    val photosToPick: Boolean get() = allPhotos.size > MERGE_PHOTO_MAX
}

fun pairPicks(a: Item, b: Item): PairPicks = PairPicks(
    priceDiff = a.priceState != "none" && b.priceState != "none" && (a.unitPriceMinor != b.unitPriceMinor || a.estLowMinor != b.estLowMinor),
    noteDiff = a.damageNote.isNotEmpty() && b.damageNote.isNotEmpty() && a.damageNote != b.damageNote,
    allPhotos = (a.photoIds + b.photoIds).distinct(),
)

private fun Item.toMergeRow() = MergeRow(
    id = id,
    created_at = createdAt,
    qty = qty,
    photo_ids = photoIds,
    price_state = priceState,
    unit_price_minor = unitPriceMinor,
    est_low_minor = estLowMinor,
    est_high_minor = estHighMinor,
    price_origin = priceOrigin,
    price_checked = priceChecked,
    age_years = ageYears,
    condition = condition,
    brand_model = brandModel,
    damage_note = damageNote,
)

/**
 * Web S08 merge: mergeRows picks the row kept and the row deleted; the picked price, the picked note and the picked
 * photos replace what the rule would keep. [price] and [note] are a or b (ignored when the rows do not differ there).
 * Keeps the undo of Core.mergeDoubles. Returns false when more than 12 photos are picked.
 */
fun Core.mergePicked(a: Item, b: Item, price: Item?, note: Item?, photos: List<String>): Boolean {
    if (photos.size > MERGE_PHOTO_MAX) return false
    val picks = pairPicks(a, b)
    val res = mergeRows(a.toMergeRow(), b.toMergeRow())
    val keep = res.keep
    val keptItem = if (res.deleteId == a.id) b else a
    val deletedItem = if (res.deleteId == a.id) a else b
    val p = if (picks.priceDiff && price != null) price.toMergeRow() else keep
    val t = now()
    val merged = keptItem.copy(
        qty = keep.qty,
        photoIds = photos,
        ageYears = keep.age_years,
        condition = keep.condition,
        brandModel = keep.brand_model,
        damageNote = if (picks.noteDiff && note != null) note.damageNote else keep.damage_note,
        priceState = p.price_state,
        unitPriceMinor = p.unit_price_minor,
        estLowMinor = p.est_low_minor,
        estHighMinor = p.est_high_minor,
        priceOrigin = p.price_origin,
        priceChecked = p.price_checked,
        revision = keptItem.revision + 1,
        updatedAt = t,
    )
    lastMerge = Core.MergeUndo(keep = keptItem, deleted = deletedItem, expiresMs = env.clock.nowMs() + 10_000L)
    return save({ it.copy(items = (it.items - deletedItem.id) + (merged.id to merged)) }, "item/${merged.id}", "item/${deletedItem.id}")
}
