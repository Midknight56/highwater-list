package com.midknightltd.highwaterlist.logic

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/** Reads files from shared/ (the app's assets, or the repo folder in tests). */
object Shared {
    @Volatile var reader: (String) -> String = { error("Shared.reader is not set") }

    private val cache = java.util.concurrent.ConcurrentHashMap<String, JsonObject>()

    fun json(path: String): JsonObject = cache.getOrPut(path) { Json.parseToJsonElement(reader(path)).jsonObject }

    fun text(path: String): String = reader(path)

    /** Binary shared files (the PDF fonts in fonts/). Set beside [reader]. */
    @Volatile var bytesReader: (String) -> ByteArray = { error("Shared.bytesReader is not set") }

    fun bytes(path: String): ByteArray = bytesReader(path)

    fun clear() = cache.clear()
}
