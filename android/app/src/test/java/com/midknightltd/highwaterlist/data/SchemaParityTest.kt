package com.midknightltd.highwaterlist.data

import com.google.firebase.ai.type.JsonSchema
import com.midknightltd.highwaterlist.logic.TestShared
import com.midknightltd.hybridkit.guard.SchemaGuard
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/**
 * Spec C T08, schema parity on Android. Two checks per AI answer shape:
 * 1. The schema KSP makes from each @Generable class in Answers.kt has the same fields, types, nullability and enum
 *    values as its shared file in shared/schemas/ai (bounds are left out on purpose: the model sees none, the guard
 *    checks them).
 * 2. Each case in shared/fixtures/schema-cases/ai-schema-cases.json is taken or refused as the shared schema says
 *    (web checks the same file with ajv). Android's real path: decode with the class as FirebaseEngine does
 *    (ignoreUnknownKeys), so a left out nullable field reads as null, then the guard checks the answer's own text
 *    against the full shared file. An answer is taken only when both pass.
 */
class SchemaParityTest {
    private class Shape(val serializer: KSerializer<*>, val ksp: JsonSchema<*>)

    private val shapes = mapOf(
        "ai/f1_photo_items.schema.json" to Shape(PhotoAnswer.serializer(), PhotoAnswer.firebaseAISchema()),
        "ai/f2_line_items.schema.json" to Shape(LineAnswer.serializer(), LineAnswer.firebaseAISchema()),
        "ai/f4_rule_cards.schema.json" to Shape(BookletAnswer.serializer(), BookletAnswer.firebaseAISchema()),
        "ai/f5_personal_page.schema.json" to Shape(PageReadAnswer.serializer(), PageReadAnswer.firebaseAISchema()),
        "ai/f7_room_prompts.schema.json" to Shape(RoomAnswer.serializer(), RoomAnswer.firebaseAISchema()),
        "ai/f8_prices.schema.json" to Shape(PriceAnswer.serializer(), PriceAnswer.firebaseAISchema()),
    )
    private val engineJson = Json { ignoreUnknownKeys = true }
    private val guard = SchemaGuard { path -> File(TestShared.dir, "schemas/$path").readText() }
    private fun shared(path: String): JsonObject = Json.parseToJsonElement(File(TestShared.dir, "schemas/$path").readText()).jsonObject

    @Test
    fun everySharedAiSchemaHasAnAndroidShape() {
        val files = File(TestShared.dir, "schemas/ai").listFiles()!!.filter { it.name.endsWith(".schema.json") }.map { "ai/${it.name}" }.sorted()
        assertEquals(files, shapes.keys.sorted())
    }

    @Test
    fun theKspSchemasMatchTheSharedFiles() {
        val diffs = mutableListOf<String>()
        for ((file, shape) in shapes) compare(file, resolve(shared(file)), shape.ksp, file, diffs)
        assertEquals("KSP schema differs from the shared file", emptyList<String>(), diffs)
    }

    @Test
    fun theSharedCasesAreTakenAndRefusedAsTheSharedSchemasSay() {
        val doc = Json.parseToJsonElement(File(TestShared.dir, "fixtures/schema-cases/ai-schema-cases.json").readText()).jsonObject
        val wrong = mutableListOf<String>()
        var n = 0
        for ((name, case) in doc.getValue("cases").jsonObject) {
            val file = case.jsonObject.getValue("schema").jsonPrimitive.content
            val shape = shapes.getValue(file)
            for (want in listOf("accept", "reject")) {
                case.jsonObject.getValue(want).jsonArray.forEachIndexed { i, value ->
                    n++
                    val text = value.toString()
                    val decoded = runCatching { engineJson.decodeFromString(shape.serializer, text) }.isSuccess
                    val guarded = guard.check(file, value).errors.isEmpty()
                    val taken = decoded && guarded
                    if (taken != (want == "accept")) wrong += "$name $want #$i: decoded=$decoded guard=$guarded $text"
                    // A case the shared schema takes must also decode: the class never refuses a good answer.
                    if (want == "accept" && !decoded) wrong += "$name accept #$i does not decode"
                }
            }
        }
        assertEquals("cases read", true, n >= 50)
        assertEquals("cases taken or refused differently from the shared schema", emptyList<String>(), wrong)
    }

    /** Inlines a $ref to enums.json, the only reference the AI schemas use. */
    private fun resolve(node: JsonElement): JsonElement = when (node) {
        is JsonObject -> {
            val ref = (node["\$ref"] as? JsonPrimitive)?.contentOrNull
            if (ref != null) {
                val (path, pointer) = ref.split('#')
                var target: JsonElement = shared("ai/$path")
                for (part in pointer.trim('/').split('/')) target = target.jsonObject.getValue(part)
                resolve(target)
            } else JsonObject(node.mapValues { resolve(it.value) })
        }
        is JsonArray -> JsonArray(node.map { resolve(it) })
        else -> node
    }

    private fun compare(file: String, s: JsonElement, k: JsonSchema<*>, at: String, diffs: MutableList<String>) {
        val o = s.jsonObject
        val types = when (val t = o["type"]) {
            is JsonArray -> t.map { it.jsonPrimitive.content }
            is JsonPrimitive -> listOf(t.content)
            else -> if (o.containsKey("enum")) listOf("string") else emptyList()
        }
        val main = types.filter { it != "null" }.singleOrNull() ?: "?"
        val kType = k.type.lowercase()
        if (main != kType) diffs += "$at type: shared $main, KSP $kType"
        val nullable = "null" in types
        if (nullable != (k.nullable == true)) diffs += "$at nullable: shared $nullable, KSP ${k.nullable}"
        val enum = o["enum"]?.jsonArray?.map { it.jsonPrimitive.content }?.toSet()
        if (enum != k.enum?.toSet()) diffs += "$at enum: shared $enum, KSP ${k.enum}"
        when (main) {
            "object" -> {
                val props = o["properties"]?.jsonObject ?: JsonObject(emptyMap())
                val kProps = k.properties ?: emptyMap()
                if (props.keys != kProps.keys) diffs += "$at fields: shared ${props.keys.sorted()}, KSP ${kProps.keys.sorted()}"
                for (key in props.keys intersect kProps.keys) compare(file, props.getValue(key), kProps.getValue(key), "$at.$key", diffs)
            }
            "array" -> {
                val items = o["items"]
                val kItems = k.items
                if (items == null || kItems == null) diffs += "$at items: shared ${items != null}, KSP ${kItems != null}"
                else compare(file, items, kItems, "$at[]", diffs)
            }
        }
    }
}
