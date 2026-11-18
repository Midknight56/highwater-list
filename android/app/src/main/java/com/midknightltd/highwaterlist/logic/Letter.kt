package com.midknightltd.highwaterlist.logic

val SLOTS = listOf(
    "LOSS_DATE", "ITEM_COUNT", "ROOM_COUNT", "TOTAL_CONFIRMED", "TOTAL_ESTIMATED", "POLICY_NUMBER", "PROOF_DUE_DATE",
)

val ASKS = listOf("advance", "adjuster_visit", "more_time")

private val SLOT_RE = Regex("\\{\\{([A-Z_]+)\\}\\}")
private val TAG_RE = Regex("\\[(estimates|advance|adjuster_visit|more_time): ([^\\]]*)\\]")
private val DIGIT_RE = Regex("\\d")
private val FORBIDDEN_CHARS_RE = Regex("[{}@]")
private val HTTP_RE = Regex("http", RegexOption.IGNORE_CASE)

data class LetterCheck(val ok: Boolean, val reason: String? = null)

data class LetterPart(
    val text: String,
    val slot: String? = null,
    val missing: Boolean = false,
)

data class LetterHead(
    val insured_name: String? = null,
    val address: String? = null,
    val policy_number: String? = null,
    val claim_number: String? = null,
    val today: String,
)

fun paragraphs(text: String): List<String> {
    return text
        .replace("\r\n", "\n")
        .split(Regex("\\n\\s*\\n"))
        .map { p ->
            p.replace(Regex("\\s*\\n\\s*"), " ")
                .replace(Regex(" {2,}"), " ")
                .trim()
        }
        .filter { it.isNotEmpty() }
}

fun builtinBody(template: String, estimates: Boolean, asks: List<String>): String {
    val on = (asks + (if (estimates) listOf("estimates") else emptyList())).toSet()
    val kept = TAG_RE.replace(template) { m ->
        val key = m.groupValues[1]
        val body = m.groupValues[2]
        if (on.contains(key)) body else ""
    }
    return paragraphs(kept).joinToString("\n\n")
}

fun checkLetterDraft(text: String?, estimates: Boolean): LetterCheck {
    val t = (text ?: "").trim()
    if (t.length < 200 || t.length > 1400) return LetterCheck(ok = false, reason = "length")
    val paras = paragraphs(t)
    if (paras.size > 4) return LetterCheck(ok = false, reason = "paragraphs")
    val words = t.split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (words.size > 180) return LetterCheck(ok = false, reason = "words")
    val used = SLOT_RE.findAll(t).map { it.groupValues[1] }.toList()
    if (used.any { it !in SLOTS }) return LetterCheck(ok = false, reason = "unknown_slot")
    val bare = SLOT_RE.replace(t, "")
    if (DIGIT_RE.containsMatchIn(bare)) return LetterCheck(ok = false, reason = "digit")
    if (FORBIDDEN_CHARS_RE.containsMatchIn(bare) || HTTP_RE.containsMatchIn(bare)) return LetterCheck(ok = false, reason = "forbidden")
    if ("ITEM_COUNT" !in used || "TOTAL_CONFIRMED" !in used) return LetterCheck(ok = false, reason = "missing_slot")
    if (!estimates && "TOTAL_ESTIMATED" in used) return LetterCheck(ok = false, reason = "estimate_slot")
    return LetterCheck(ok = true)
}

fun fillParts(body: String, values: Map<String, String?>): List<LetterPart> {
    val out = mutableListOf<LetterPart>()
    var last = 0
    for (m in SLOT_RE.findAll(body)) {
        val range = m.range
        val start = range.first
        val end = range.last + 1
        if (start > last) {
            out.add(LetterPart(text = body.substring(last, start)))
        }
        val slot = m.groupValues[1]
        val v = values[slot]
        if (!v.isNullOrEmpty()) {
            out.add(LetterPart(text = v, slot = slot))
        } else {
            out.add(
                LetterPart(
                    text = if (slot == "POLICY_NUMBER") "[policy number]" else "",
                    slot = slot,
                    missing = true,
                )
            )
        }
        last = end
    }
    if (last < body.length) {
        out.add(LetterPart(text = body.substring(last)))
    }
    return out
}

fun fillSlots(body: String, values: Map<String, String?>): String {
    return fillParts(body, values).joinToString("") { it.text }
}

fun composeLetter(head: LetterHead, filledBody: String): String {
    val addressLines = (head.address ?: "").split(Regex("\\r?\\n"))
    val lines = listOfNotNull(
        head.insured_name,
        *addressLines.toTypedArray(),
        if (!head.policy_number.isNullOrBlank()) "Policy number: ${head.policy_number}" else null,
        if (!head.claim_number.isNullOrBlank()) "Claim number: ${head.claim_number}" else null,
        head.today,
    ).filter { it.isNotBlank() }

    val close = listOfNotNull(
        "Sincerely,",
        head.insured_name?.takeIf { it.isNotEmpty() }
    )

    return listOf(
        lines.joinToString("\n"),
        "Dear Claims Team,",
        filledBody,
        close.joinToString("\n")
    ).joinToString("\n\n")
}

fun proofDueText(dues: List<String>, format: (String) -> String): String {
    val sorted = dues.sorted()
    return if (sorted.isNotEmpty()) format(sorted[0]) else "the date my policy sets"
}
