package com.midknightltd.highwaterlist.data

import com.midknightltd.highwaterlist.logic.Shared
import com.midknightltd.hybridkit.guard.SchemaGuard
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

object CloudShape {
    val TIME_KEYS = setOf("created_at", "updated_at", "next_try_at")

    private val guard by lazy {
        SchemaGuard { path -> Shared.text("schemas/$path") }
    }

    fun schemaFor(kind: String): String = when (kind) {
        "claim" -> "claim.schema.json"
        "room" -> "room.schema.json"
        "item" -> "item.schema.json"
        "rule_card", "card" -> "rule_card.schema.json"
        "job" -> "job.schema.json"
        else -> error("no schema for $kind")
    }

    sealed interface Result {
        data class Ok(val data: JsonObject) : Result
        data class Bad(val problems: List<String>) : Result
    }

    fun shape(kind: String, raw: JsonObject): Result {
        val file = schemaFor(kind)
        val schemaObj = Shared.json("schemas/$file")
        val props = schemaObj["properties"]?.jsonObject?.keys ?: emptySet()
        val required = schemaObj["required"]?.jsonArray?.map { it.jsonPrimitive.content } ?: emptyList()

        val map = mutableMapOf<String, JsonElement>()
        for ((k, v) in raw) {
            if (k in props) map[k] = v
        }
        for (req in required) {
            if (!map.containsKey(req)) {
                map[req] = JsonNull
            }
        }
        val o = JsonObject(map)
        val checkRes = guard.check(file, o)
        return if (checkRes.ok) Result.Ok(o) else Result.Bad(checkRes.errors.map { "${it.path}: ${it.word} ${it.message}" })
    }
}
