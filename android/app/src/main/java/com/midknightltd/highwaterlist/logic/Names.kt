package com.midknightltd.highwaterlist.logic

import java.text.Normalizer

private val DROP = setOf("a", "an", "the", "of", "my", "our", "old", "new")
private val STEM_REGEX = Regex("""(s|x|z|ch|sh)$""")

private fun singular(w: String): String {
    if (w.length <= 3) return w
    if (w.endsWith("ies")) return w.dropLast(3) + "y"
    if (w.endsWith("es")) {
        val stem = w.dropLast(2)
        if (STEM_REGEX.containsMatchIn(stem)) return stem
    }
    if (w.endsWith("s") && !w.endsWith("ss")) return w.dropLast(1)
    return w
}

fun normal(name: String?): String {
    val norm = Normalizer.normalize(name ?: "", Normalizer.Form.NFKD)
    val plain = norm
        .lowercase()
        .replace(Regex("""\p{M}"""), "")
        .replace(Regex("""[^a-z0-9]+"""), " ")
        .trim()
    return plain
        .split(" ")
        .filter { it.isNotEmpty() && it !in DROP }
        .joinToString(" ") { singular(it) }
}

fun isDoublePair(a: String?, b: String?, sameRoom: Boolean): Boolean {
    val na = normal(a)
    return sameRoom && na.isNotEmpty() && na == normal(b)
}

interface DoubleRow {
    val id: String
    val room_id: String
    val name: String
    val confirmed: Boolean
    val not_double_of: List<String>
    val photo_ids: List<String>
    val made_by: String?
}

data class SimpleDoubleRow(
    override val id: String,
    override val room_id: String,
    override val name: String,
    override val confirmed: Boolean,
    override val not_double_of: List<String> = emptyList(),
    override val photo_ids: List<String> = emptyList(),
    override val made_by: String? = null,
) : DoubleRow

fun <T : DoubleRow> findPairs(rows: List<T>): List<Pair<T, T>> {
    val pairs = mutableListOf<Pair<T, T>>()
    val live = rows.filter { it.confirmed }
    for (i in 0 until live.size) {
        for (j in i + 1 until live.size) {
            val a = live[i]
            val b = live[j]
            if (a.room_id != b.room_id) continue
            if (a.not_double_of.contains(b.id) || b.not_double_of.contains(a.id)) continue
            if (!isDoublePair(a.name, b.name, true)) continue
            val samePhoto = a.made_by == "photo" && b.made_by == "photo" && a.photo_ids.any { b.photo_ids.contains(it) }
            if (samePhoto) continue
            pairs.add(Pair(a, b))
        }
    }
    return pairs
}
