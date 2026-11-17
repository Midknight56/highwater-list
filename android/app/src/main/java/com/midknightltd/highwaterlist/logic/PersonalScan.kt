package com.midknightltd.highwaterlist.logic

data class PersonalValues(
    val insured_name: String? = null,
    val address: String? = null,
    val policy_number: String? = null,
    val claim_number: String? = null,
)

private val EMAIL = Regex("""[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}""")
private val PHONE = Regex("""\+?\d(?:[\s.()-]*\d){9,}""")
private val PAGE_POLICY = Regex("""policy\s*(number|no\.?|#)\s*[:-]?\s*([A-Z0-9][A-Z0-9\- ]{4,})""", RegexOption.IGNORE_CASE)
private val PAGE_INSURED = Regex("""named insured\s*[:-]\s*\S+""", RegexOption.IGNORE_CASE)

fun personalReason(text: String?, values: PersonalValues, kind: String = "text"): String? {
    val low = (text ?: "").lowercase()
    val has = { v: String? -> !v.isNullOrBlank() && low.contains(v.trim().lowercase()) }
    val firstLine = (values.address ?: "").split(Regex("""\r?\n"""))[0]
    if (has(values.policy_number) || has(values.claim_number) || has(firstLine)) return "value"

    val words = (values.insured_name ?: "").split(Regex("""[^\p{L}\p{N}'-]+"""))
    for (w in words) {
        if (w.length < 3) continue
        val wordRegex = Regex("""(^|[^\p{L}\p{N}])${Regex.escape(w.lowercase())}($|[^\p{L}\p{N}])""")
        if (wordRegex.containsMatchIn(low)) return "value"
    }

    if (text != null && EMAIL.containsMatchIn(text)) return "email"
    if (text != null && PHONE.containsMatchIn(text)) return "phone"

    if (kind == "page" && text != null) {
        for (m in PAGE_POLICY.findAll(text)) {
            val group2 = m.groupValues[2]
            if (group2.any { it.isDigit() }) return "page_label"
        }
        if (PAGE_INSURED.containsMatchIn(text)) return "page_label"
    }
    return null
}

fun personalHit(text: String?, values: PersonalValues, kind: String = "text"): Boolean {
    return personalReason(text, values, kind) != null
}
