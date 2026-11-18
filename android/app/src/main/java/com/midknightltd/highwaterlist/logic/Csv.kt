package com.midknightltd.highwaterlist.logic

val CSV_COLUMNS = listOf(
    "No", "Room", "Item", "Brand or model", "Qty", "Age (years)", "Condition", "State", "Replacement cost each",
    "Replacement cost total", "Price is", "What happened", "Category", "Photos", "Price checked", "Estimate low", "Estimate high",
)

data class Labels(
    val category: Map<String, String> = emptyMap(),
    val condition: Map<String, String> = emptyMap(),
    val damage_state: Map<String, String> = emptyMap(),
    val price_is: Map<String, String> = emptyMap(),
    val yes_no: Map<String, String> = emptyMap(),
)

data class CsvRoom(
    val id: String,
    val name: String,
    val order: Int,
)

data class CsvItem(
    val id: String,
    val room_id: String,
    val name: String,
    val brand_model: String = "",
    override val qty: Long,
    val category: String,
    val age_years: Int? = null,
    val condition: String? = null,
    val damage_state: String? = null,
    val damage_note: String = "",
    override val unit_price_minor: Long? = null,
    override val price_state: String = "none",
    override val est_low_minor: Long? = null,
    override val est_high_minor: Long? = null,
    val price_origin: String = "",
    override val price_checked: Boolean = false,
    override val confirmed: Boolean = false,
    val photo_ids: List<String> = emptyList(),
    val created_at: String,
) : PricedRow

private val GUARD_RE = Regex("^[=+\\-@\\t\\r]")

fun guard(text: String): String {
    return if (GUARD_RE.containsMatchIn(text)) "'$text" else text
}

private fun cell(v: String): String {
    return "\"${v.replace("\"", "\"\"")}\""
}

fun priceIs(i: CsvItem, labels: Labels): String {
    if (i.price_state == "estimate") return labels.price_is["estimate"] ?: ""
    if (i.price_state == "confirmed") {
        return if (i.price_origin == "typed") labels.price_is["typed"] ?: "" else labels.price_is["accepted"] ?: ""
    }
    return labels.price_is["none"] ?: ""
}

fun exportRows(items: List<CsvItem>, rooms: List<CsvRoom>): List<CsvItem> {
    val order = rooms.associate { it.id to it.order }
    return items
        .filter { it.confirmed }
        .sortedWith(
            compareBy<CsvItem> { order[it.room_id] ?: 1_000_000_000 }
                .thenBy { it.created_at }
                .thenBy { it.id }
        )
}

fun buildCsv(items: List<CsvItem>, rooms: List<CsvRoom>, places: Int, labels: Labels): String {
    val roomName = rooms.associate { it.id to it.name }
    fun money(m: Long?): String = if (m == null) "" else plainAmount(m, places)

    val lines = mutableListOf<String>()
    lines.add(CSV_COLUMNS.joinToString(",") { cell(it) })

    exportRows(items, rooms).forEachIndexed { n, i ->
        val each = when {
            i.price_state == "confirmed" -> i.unit_price_minor
            i.price_state == "estimate" && i.est_low_minor != null && i.est_high_minor != null -> mid(i.est_low_minor, i.est_high_minor)
            else -> null
        }
        val row = listOf(
            (n + 1).toString(),
            guard(roomName[i.room_id] ?: ""),
            guard(i.name),
            guard(i.brand_model),
            i.qty.toString(),
            i.age_years?.toString() ?: "",
            if (!i.condition.isNullOrEmpty()) labels.condition[i.condition] ?: "" else "",
            if (!i.damage_state.isNullOrEmpty()) labels.damage_state[i.damage_state] ?: "" else "",
            money(each),
            money(if (each == null) null else each * i.qty),
            priceIs(i, labels),
            guard(i.damage_note),
            labels.category[i.category] ?: "",
            i.photo_ids.size.toString(),
            labels.yes_no[i.price_checked.toString()] ?: "",
            money(i.est_low_minor),
            money(i.est_high_minor),
        )
        lines.add(row.joinToString(",") { cell(it) })
    }

    val t = totals(items)
    lines.add("")
    lines.add(listOf(cell("Total documented"), cell(plainAmount(t.documented, places))).joinToString(","))
    lines.add(listOf(cell("Total estimated"), cell(plainAmount(t.estimated, places))).joinToString(","))

    return "\uFEFF" + lines.joinToString("\r\n") + "\r\n"
}

fun exportName(localDate: String, kind: String, taken: List<String> = emptyList()): String {
    val base = "highwater-list-$localDate${if (kind == "letter") "-letter" else ""}"
    val ext = if (kind == "csv") ".csv" else ".pdf"
    var name = "$base$ext"
    var k = 2
    while (taken.contains(name)) {
        name = "$base ($k)$ext"
        k++
    }
    return name
}
