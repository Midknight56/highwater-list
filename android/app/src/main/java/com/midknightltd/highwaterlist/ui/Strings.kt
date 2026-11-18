package com.midknightltd.highwaterlist.ui

import com.midknightltd.highwaterlist.logic.Shared
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Words on screen, only from shared/tables/strings.en.json and labels.json (the files web and iPhone read).
 * Supports {name|one|many} template forms and variable expansion.
 */
object S {
    private val labels: JsonObject by lazy {
        Shared.json("tables/labels.json")
    }

    /** The shared words: shared/tables/strings.en.json, the one file all three platforms read. */
    private val shared: JsonObject by lazy { Shared.json("tables/strings.en.json") }

    operator fun invoke(key: String, vararg args: Pair<String, Any?>): String {
        val p = key.split('.')
        val raw = shared[key]?.jsonPrimitive?.content ?: if (p.size == 2 && labels.containsKey(p[0])) {
            labels[p[0]]?.jsonObject?.get(p[1])?.jsonPrimitive?.content ?: key
        } else {
            key
        }
        var text = fillForms(raw, args.toMap())
        for ((name, value) in args) {
            text = text.replace("{$name}", value?.toString() ?: "")
        }
        return text
    }

    private val formRegex = Regex("""\{(\w+)\|([^|{}]*)\|([^|{}]*)\}""")

    fun fillForms(text: String, args: Map<String, Any?>): String = formRegex.replace(text) { m ->
        val (name, one, many) = m.destructured
        if (!args.containsKey(name)) m.value
        else if (args[name]?.toString()?.trim()?.toDoubleOrNull() == 1.0) one else many
    }

    fun label(group: String, key: String): String {
        return labels[group]?.jsonObject?.get(key)?.jsonPrimitive?.content ?: key
    }
}
