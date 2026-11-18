package com.midknightltd.highwaterlist.data

import android.util.Base64
import android.util.JsonReader
import android.util.JsonToken
import com.midknightltd.highwaterlist.logic.Shared
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.InputStream
import java.io.InputStreamReader
import java.security.MessageDigest

/*
 * "Save a copy" and "Open a saved copy" (16.A8), and the older lists kept on this device, as web lists.ts.
 * A copy holds the validated records, the personal page and each photo (the original with its hash, the display copy
 * and the thumbnail), with the shared photo schema's file names, so a copy made on one platform opens on another.
 * It never holds consent or preferences: those stay with the device, so a copy never brings a yes.
 * An older list is archive/list-<id>.json (the workspace) with archive/list-<id>/personal.json and its photos in
 * archive/list-<id>/photos/. Opening one keeps the list in use as a new older list first, so nothing is overwritten.
 */

const val COPY_FORMAT = "highwater-list-copy"
/** The largest copy this app opens; a bigger file is refused before a byte is read. */
const val COPY_MAX_BYTES = 200L * 1024 * 1024

private val ID = Regex("^[A-Za-z0-9-]{1,64}$")
private val EXT = mapOf("image/jpeg" to "jpg", "image/png" to "png", "image/heic" to "heic", "image/heif" to "heif")

private fun sha256(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
private fun b64(b: ByteArray?) = if (b == null) "" else Base64.encodeToString(b, Base64.NO_WRAP)
private fun unb64(s: String): ByteArray? = runCatching { Base64.decode(s, Base64.DEFAULT) }.getOrNull()

/** A photo row as the shared photo schema names its files (local/photo.schema.json, the same on every platform). */
internal fun PhotoRec.schemaNamed() = copy(originalFile = "originals/$id.${EXT[originalMime] ?: "jpg"}", file = "photos/$id.jpg", thumbFile = "thumbs/$id.jpg")
private fun PhotoRec.copyNamed() = schemaNamed()
private fun PhotoRec.storeNamed() = schemaNamed()
/** The names this app used before 18 Nov 2026 (the original was the display file). */
internal fun PhotoRec.oldNamed() = copy(originalFile = "photos/$id.jpg", file = "photos/$id.jpg", thumbFile = "photos/${id}_thumb.jpg")

/**
 * One time, at start: photos saved under the old names move to the schema names. Crash safe: each file is copied and
 * read back and compared first; only then the row changes, and only then the old files go. A move cut short runs
 * again on the next start (the row still has the old names), and an old file left after the row changed is removed.
 */
fun Core.movePhotoNames(): Int {
    var moved = 0
    for (p in workspace.value.photos.values) {
        val to = p.schemaNamed()
        val old = p.oldNamed()
        if (p.originalFile == to.originalFile && p.file == to.file && p.thumbFile == to.thumbFile) {
            if (old.thumbFile != to.thumbFile && env.store.getFile(old.thumbFile) != null) env.store.deleteFile(old.thumbFile)
            continue
        }
        val pairs = listOf(p.originalFile to to.originalFile, p.file to to.file, p.thumbFile to to.thumbFile).filter { it.first != it.second }
        val copied = pairs.all { (from, dest) ->
            val b = env.store.getFile(from) ?: return@all true
            runCatching { env.store.putFile(dest, b) }.isSuccess && env.store.getFile(dest)?.contentEquals(b) == true
        }
        if (!copied) continue
        if (!save({ w -> w.photos[p.id]?.let { w.copy(photos = w.photos + (p.id to it.schemaNamed())) } ?: w }, "photo/${p.id}")) continue
        val keep = setOf(to.originalFile, to.file, to.thumbFile)
        pairs.map { it.first }.filter { it !in keep }.distinct().forEach { env.store.deleteFile(it) }
        moved++
    }
    return moved
}

/** The copy file of the list in use. */
internal fun Core.buildCopy(): ByteArray {
    val ws = workspace.value
    val o = buildJsonObject {
        put("format", COPY_FORMAT)
        put("version", 2)
        put("app_version", Shared.json("tables/app.json")["version"]?.jsonPrimitive?.content ?: "0")
        put("made_on", today())
        put("claim", ws.claim?.let { StoreJson.encodeToJsonElement(Claim.serializer(), it) } ?: JsonNull)
        put("rooms", StoreJson.encodeToJsonElement(ListSerializer(Room.serializer()), ws.rooms.values.sortedBy { it.order }))
        put("items", StoreJson.encodeToJsonElement(ListSerializer(Item.serializer()), ws.items.values.sortedBy { it.createdAt }))
        put("cards", StoreJson.encodeToJsonElement(ListSerializer(RuleCard.serializer()), ws.ruleCards.values.toList()))
        put("personal", privateData.value.page?.let { StoreJson.encodeToJsonElement(PersonalPage.serializer(), it) } ?: JsonNull)
        put("photos", buildJsonArray {
            for (p in ws.photos.values.sortedBy { it.takenAt }) {
                val original = env.store.getFile(p.originalFile)
                add(buildJsonObject {
                    put("meta", StoreJson.encodeToJsonElement(PhotoRec.serializer(), p.copyNamed()))
                    put("original", b64(original))
                    put("display", b64(env.store.getFile(p.file)))
                    put("thumb", b64(env.store.getFile(p.thumbFile) ?: original))
                })
            }
        })
    }
    return o.toString().toByteArray(Charsets.UTF_8)
}

sealed interface RestoreOut {
    data class Ready(val name: String, val madeOn: String, val items: Int) : RestoreOut
    data object Bad : RestoreOut
    data object TooBig : RestoreOut
}

private class BadCopy : Exception()

private fun JsonReader.element(): JsonElement = when (peek()) {
    JsonToken.BEGIN_OBJECT -> { beginObject(); val m = LinkedHashMap<String, JsonElement>(); while (hasNext()) m[nextName()] = element(); endObject(); JsonObject(m) }
    JsonToken.BEGIN_ARRAY -> { beginArray(); val l = ArrayList<JsonElement>(); while (hasNext()) l.add(element()); endArray(); JsonArray(l) }
    JsonToken.STRING -> JsonPrimitive(nextString())
    JsonToken.NUMBER -> { val s = nextString(); JsonPrimitive(s.toLongOrNull() ?: s.toDoubleOrNull() ?: throw BadCopy()) }
    JsonToken.BOOLEAN -> JsonPrimitive(nextBoolean())
    JsonToken.NULL -> { nextNull(); JsonNull }
    else -> throw BadCopy()
}

/**
 * S19 "Open a saved copy": [size] is checked before the file is opened; then the copy is read as a stream, one value
 * at a time, each photo written to its file as it is read, and every check made (shape, schemas, file names, each
 * original against its hash). A good copy becomes a new older list; a bad one leaves nothing behind.
 */
fun Core.restoreCopy(size: Long, open: () -> InputStream): RestoreOut {
    telemetry.log("restore_start")
    val out = restoreCopy0(size, open)
    telemetry.log("restore_end", mapOf("ok" to if (out is RestoreOut.Ready) "1" else "0"))
    return out
}

private fun Core.restoreCopy0(size: Long, open: () -> InputStream): RestoreOut {
    if (size < 0 || size > COPY_MAX_BYTES) return RestoreOut.TooBig
    val name = "list-${newId()}"
    val written = ArrayList<String>()
    fun put(path: String, bytes: ByteArray) { env.store.putFile(path, bytes); written.add(path) }
    try {
        var format: String? = null
        var version: Long? = null
        var madeOn = ""
        var claim: Claim? = null
        val rooms = ArrayList<Room>()
        val items = ArrayList<Item>()
        val cards = ArrayList<RuleCard>()
        var personal: PersonalPage? = null
        val photos = ArrayList<PhotoRec>()
        fun ok(schema: String, e: JsonElement) { if (!guard.check(schema, e).ok) throw BadCopy() }
        open().use { input ->
            val r = JsonReader(InputStreamReader(input, Charsets.UTF_8))
            r.beginObject()
            while (r.hasNext()) {
                when (r.nextName()) {
                    "format" -> format = (r.element() as? JsonPrimitive)?.content
                    "version" -> version = (r.element() as? JsonPrimitive)?.content?.toLongOrNull()
                    "made_on" -> madeOn = (r.element() as? JsonPrimitive)?.content.orEmpty()
                    "claim" -> r.element().let { e -> if (e !is JsonNull) { ok("claim.schema.json", e); claim = StoreJson.decodeFromJsonElement(Claim.serializer(), e) } }
                    "rooms" -> { r.beginArray(); while (r.hasNext()) r.element().let { e -> ok("room.schema.json", e); rooms.add(StoreJson.decodeFromJsonElement(Room.serializer(), e)) }; r.endArray() }
                    "items" -> { r.beginArray(); while (r.hasNext()) r.element().let { e -> ok("item.schema.json", e); items.add(StoreJson.decodeFromJsonElement(Item.serializer(), e)) }; r.endArray() }
                    "cards" -> { r.beginArray(); while (r.hasNext()) r.element().let { e -> ok("rule_card.schema.json", e); cards.add(StoreJson.decodeFromJsonElement(RuleCard.serializer(), e)) }; r.endArray() }
                    "personal" -> r.element().let { e -> if (e !is JsonNull) { ok("local/personal_page.schema.json", e); personal = StoreJson.decodeFromJsonElement(PersonalPage.serializer(), e) } }
                    "photos" -> {
                        r.beginArray()
                        while (r.hasNext()) {
                            var meta: PhotoRec? = null
                            val parts = HashMap<String, ByteArray>()
                            r.beginObject()
                            while (r.hasNext()) {
                                when (val k = r.nextName()) {
                                    "meta" -> r.element().let { e -> ok("local/photo.schema.json", e); meta = StoreJson.decodeFromJsonElement(PhotoRec.serializer(), e) }
                                    "original", "display", "thumb" -> parts[k] = unb64(r.nextString()) ?: throw BadCopy()
                                    else -> r.skipValue()
                                }
                            }
                            r.endObject()
                            val m = meta ?: throw BadCopy()
                            // Only the shared file names: no folder of the copy's choosing, no "..".
                            val named = m.copyNamed()
                            if (!ID.matches(m.id) || m.originalFile != named.originalFile || m.file != named.file || m.thumbFile != named.thumbFile) throw BadCopy()
                            val original = parts["original"] ?: throw BadCopy()
                            if (original.size.toLong() != m.originalBytes || sha256(original) != m.originalSha256) throw BadCopy()
                            val here = m.storeNamed()
                            put("archive/$name/${here.originalFile}", original)
                            put("archive/$name/${here.file}", parts["display"]?.takeIf { it.isNotEmpty() } ?: original)
                            parts["thumb"]?.takeIf { it.isNotEmpty() }?.let { put("archive/$name/${here.thumbFile}", it) }
                            photos.add(here)
                        }
                        r.endArray()
                    }
                    else -> r.skipValue()
                }
            }
            r.endObject()
        }
        if (format != COPY_FORMAT || version != 2L) throw BadCopy()
        if (rooms.any { !ID.matches(it.id) } || items.any { !ID.matches(it.id) } || cards.any { !ID.matches(it.id) }) throw BadCopy()
        personal?.let { put("archive/$name/personal.json", StoreJson.encodeToString(PersonalPage.serializer(), it).toByteArray()) }
        val ws = Workspace(claim = claim, rooms = rooms.associateBy { it.id }, items = items.associateBy { it.id },
            ruleCards = cards.associateBy { it.id }, photos = photos.associateBy { it.id })
        // The workspace file goes last: an older list exists only once all of it is in place.
        put("archive/$name.json", StoreJson.encodeToString(Workspace.serializer(), ws).toByteArray())
        return RestoreOut.Ready(name, madeOn, items.size)
    } catch (e: Exception) {
        // A bad copy, a broken file or a refused write: nothing it wrote stays.
        written.forEach { runCatching { env.store.deleteFile(it) } }
        return RestoreOut.Bad
    }
}

data class OlderList(val name: String, val date: String, val items: Int)

private fun Core.readOlder(name: String): Workspace? =
    env.store.getFile("archive/$name.json")?.let { runCatching { StoreJson.decodeFromString(Workspace.serializer(), String(it, Charsets.UTF_8)) }.getOrNull() }

/** The older lists on this device, newest first. */
fun Core.olderLists(): List<OlderList> = env.store.archiveLists().mapNotNull { n ->
    val ws = readOlder(n) ?: return@mapNotNull null
    OlderList(n, ws.claim?.updatedAt?.take(10).orEmpty(), ws.items.size)
}.sortedByDescending { it.name }

/** Keeps the list in use as a new older list (its workspace, personal page and photos). */
private fun Core.keepCurrent() {
    val name = "list-${newId()}"
    val ws = workspace.value
    for (p in ws.photos.values) for (f in listOf(p.originalFile, p.file, p.thumbFile).distinct()) {
        env.store.getFile(f)?.let { env.store.putFile("archive/$name/$f", it) }
    }
    privateData.value.page?.let { env.store.putFile("archive/$name/personal.json", StoreJson.encodeToString(PersonalPage.serializer(), it).toByteArray()) }
    env.store.putFile("archive/$name.json", StoreJson.encodeToString(Workspace.serializer(), ws.copy(unsynced = emptySet())).toByteArray())
}

/**
 * Opens an older list (a restored copy is one): the list in use is kept first as a new older list, then the chosen
 * list replaces it (claim as an update: same created_at, revision one up), then the chosen older list goes.
 * Consent and preferences stay as they are.
 */
fun Core.openOlderList(name: String): Boolean {
    if (name !in env.store.archiveLists()) return false
    val t = readOlder(name) ?: return false
    val personal = env.store.getFile("archive/$name/personal.json")?.let { runCatching { StoreJson.decodeFromString(PersonalPage.serializer(), String(it, Charsets.UTF_8)) }.getOrNull() }
    keepCurrent()
    val ws = workspace.value
    for (p in ws.photos.values) listOf(p.originalFile, p.file, p.thumbFile).distinct().forEach { env.store.deleteFile(it) }
    for (p in t.photos.values) for (f in listOf(p.originalFile, p.file, p.thumbFile).distinct()) {
        env.store.getFile("archive/$name/$f")?.let { env.store.putFile(f, it) }
    }
    val claim = t.claim?.let { c -> ws.claim?.takeIf { it.id == c.id }?.let { old -> c.copy(createdAt = old.createdAt, revision = old.revision + 1) } ?: c }
    val dirty = listOf("claim") + (ws.rooms.keys + t.rooms.keys).map { "room/$it" } + (ws.items.keys + t.items.keys).map { "item/$it" } +
        (ws.ruleCards.keys + t.ruleCards.keys).map { "rule_card/$it" } + (ws.photos.keys + t.photos.keys).map { "photo/$it" }
    val ok = save({ it.copy(claim = claim, rooms = t.rooms, items = t.items, ruleCards = t.ruleCards, photos = t.photos) }, *dirty.distinct().toTypedArray())
    if (!ok) return false
    savePrivate { it.copy(page = personal) }
    for (p in t.photos.values) listOf(p.originalFile, p.file, p.thumbFile).distinct().forEach { env.store.deleteFile("archive/$name/$it") }
    env.store.deleteFile("archive/$name/personal.json")
    env.store.deleteFile("archive/$name.json")
    return true
}
