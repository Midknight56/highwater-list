package com.midknightltd.highwaterlist.logic

import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

val SLOTS = listOf(
    "LOSS_DATE", "ITEM_COUNT", "ROOM_COUNT", "TOTAL_CONFIRMED", "TOTAL_ESTIMATED", "POLICY_NUMBER", "PROOF_DUE_DATE",
)

val ASKS = listOf("advance", "adjuster_visit", "more_time")

private val SLOT_RE = Regex("\\{\\{([A-Z_]+)\\}\\}")
private val TAG_RE = Regex("\\[(estimates|advance|adjuster_visit|more_time): ([^\\]]*)\\]")
private val OPENING_RE = Regex("[A-Za-z]+(?: +[A-Za-z]+)*\\.")
private val DIGIT_RE = Regex("\\p{Nd}")
private val SPACES_RE = Regex(" +")
private val ARTICLE_RE = Regex("^(an?|the) ")
private const val WRITING_RULES = "rules/writing-words.json"

data class LetterOpeningCheck(val text: String? = null, val reason: String? = null)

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

fun letterCauseWord(cause: String): String {
    val word = cause.trim().lowercase().replace(ARTICLE_RE, "")
    val causes = Shared.json(WRITING_RULES).getValue("causes").jsonArray
    return if (causes.any { it.jsonPrimitive.content == word }) word else "loss"
}

/** Validate the raw answer before any text is shown or saved. */
fun checkLetterOpening(answer: String, cause: String): LetterOpeningCheck {
    val text = answer.trim()
    val rules = Shared.json(WRITING_RULES)
    val prefix = rules.getValue("prefix").jsonPrimitive.content
    if (DIGIT_RE.containsMatchIn(text)) return LetterOpeningCheck(reason = "digits")
    if (!text.startsWith("$prefix ") || !OPENING_RE.matches(text)) return LetterOpeningCheck(reason = "schema")
    val words = text.dropLast(1).lowercase().split(SPACES_RE)
    if (words.size > rules.getValue("maxWords").jsonPrimitive.int) return LetterOpeningCheck(reason = "words")
    val expected = letterCauseWord(cause)
    val allowed = rules.getValue("words").jsonArray.map { it.jsonPrimitive.content }.toSet()
    if (expected !in words || words.any { it != expected && it !in allowed }) return LetterOpeningCheck(reason = "schema")
    return LetterOpeningCheck(text = text)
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
