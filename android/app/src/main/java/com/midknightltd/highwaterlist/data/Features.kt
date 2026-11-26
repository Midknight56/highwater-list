package com.midknightltd.highwaterlist.data

import com.midknightltd.hybridkit.guard.AnswerJson
import com.midknightltd.hybridkit.core.Mode
import com.midknightltd.hybridkit.telemetry.buckets
import android.graphics.Bitmap
import com.midknightltd.highwaterlist.logic.F2Row
import com.midknightltd.highwaterlist.logic.F5Result
import com.midknightltd.highwaterlist.logic.LeftRow
import com.midknightltd.highwaterlist.logic.LineRow
import com.midknightltd.highwaterlist.logic.PageAnswer
import com.midknightltd.highwaterlist.logic.PersonalValues
import com.midknightltd.highwaterlist.logic.PhotoRow
import com.midknightltd.highwaterlist.logic.Pill
import com.midknightltd.highwaterlist.logic.PriceEntry
import com.midknightltd.highwaterlist.logic.RoomRef
import com.midknightltd.highwaterlist.logic.Shared
import com.midknightltd.highwaterlist.logic.BuiltinReminder
import com.midknightltd.highwaterlist.logic.builtinBody
import com.midknightltd.highwaterlist.logic.checkF1
import com.midknightltd.highwaterlist.logic.checkF2
import com.midknightltd.highwaterlist.logic.checkF3
import com.midknightltd.highwaterlist.logic.checkF5
import com.midknightltd.highwaterlist.logic.checkF7
import com.midknightltd.highwaterlist.logic.checkF8
import com.midknightltd.highwaterlist.logic.checkLetterOpening
import com.midknightltd.highwaterlist.logic.letterCauseWord
import com.midknightltd.highwaterlist.logic.personalHit
import com.midknightltd.highwaterlist.logic.plainRow
import com.midknightltd.highwaterlist.logic.keepOriginalNote
import com.midknightltd.hybridkit.ai.KitPrompt
import com.midknightltd.hybridkit.ai.KitSchema
import com.midknightltd.hybridkit.ai.ModelReply
import com.midknightltd.hybridkit.ai.Reject
import kotlinx.coroutines.flow.first
import com.midknightltd.hybridkit.ai.RunResult
import com.midknightltd.hybridkit.core.FailureKind
import com.midknightltd.hybridkit.core.KitFailure
import com.midknightltd.hybridkit.core.Side
import com.midknightltd.hybridkit.preview.Decision
import com.midknightltd.hybridkit.preview.Attachment
import com.midknightltd.hybridkit.preview.Payload
import com.midknightltd.hybridkit.preview.PersonalDataLeak
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

// The eight model calls (spec 5c), as web/src/ai/features.ts: the prompt fill, the mode steps of 16.A2, the router
// call, the plain code check, and the plain code path when no model answer passes. Every answer that breaks its shared
// schema is refused whole (one retry with the rule, then the plain path); only then do the content checks run.

/** Web's short feature code for events: "F1_photo" is "f1". */
fun featureCode(id: String): String = id.substringBefore('_').lowercase()

/** Time taken, as the events table's own buckets (every timed Highwater event uses the same ms list). */
private fun Core.msSince(t0: Long) = com.midknightltd.hybridkit.telemetry.msBucket(env.clock.nowMs() - t0, telemetry.table.buckets("photo_read_end", "ms"))
private fun cap(n: Int) = com.midknightltd.hybridkit.telemetry.capCount(n)

object FeatureIds {
    const val F1 = "F1_photo"
    const val F2 = "F2_line"
    const val F3 = "F3_note"
    const val F4 = "F4_booklet"
    const val F5 = "F5_page"
    const val F6 = "F6_letter"
    const val F7 = "F7_room"
    const val F8 = "F8_price"
}

/** Why a feature used its plain code path. */
enum class Why { NO_MODEL, DECLINED, QUOTA, OFFLINE, CHECKS, CLOSED, PERSONAL, REFUSED, STOPPED, DEVICE_TIMEOUT }

sealed interface Got<out T> {
    data class Ok<T>(val value: T, val side: Side, val model: String?) : Got<T>
    data class Fallback(val why: Why, val nextTryMs: Long? = null) : Got<Nothing>
}

private val holes = Regex("""\{(\w+)\}""")
internal fun fill(tpl: String, v: Map<String, String>): String =
    holes.replace(tpl) { m -> v[m.groupValues[1]] ?: m.value }.trimEnd()

private fun prompt(name: String): String = Shared.text("prompts/$name.txt")

private fun labelOf(group: String, key: String): String =
    Shared.json("tables/labels.json")[group]?.jsonObject?.get(key)?.jsonPrimitive?.content ?: key

private val schemas = mapOf(
    FeatureIds.F1 to "ai/f1_photo_items.schema.json",
    FeatureIds.F2 to "ai/f2_line_items.schema.json",
    FeatureIds.F4 to "ai/f4_rule_cards.schema.json",
    FeatureIds.F5 to "ai/f5_personal_page.schema.json",
    FeatureIds.F7 to "ai/f7_room_prompts.schema.json",
    FeatureIds.F8 to "ai/f8_prices.schema.json",
)

internal val photoSchema = KitSchema(PhotoAnswer.serializer(), schemas[FeatureIds.F1]) { PhotoAnswer.firebaseAISchema() }
internal val lineSchema = KitSchema(LineAnswer.serializer(), schemas[FeatureIds.F2]) { LineAnswer.firebaseAISchema() }
internal val bookletSchema = KitSchema(BookletAnswer.serializer(), schemas[FeatureIds.F4]) { BookletAnswer.firebaseAISchema() }
internal val pageSchema = KitSchema(PageReadAnswer.serializer(), schemas[FeatureIds.F5]) { PageReadAnswer.firebaseAISchema() }
internal val roomSchema = KitSchema(RoomAnswer.serializer(), schemas[FeatureIds.F7]) { RoomAnswer.firebaseAISchema() }
internal val priceSchema = KitSchema(PriceAnswer.serializer(), schemas[FeatureIds.F8]) { PriceAnswer.firebaseAISchema() }

/** The top of the next hour, when a spent free quota is worth another try. */
fun nextHourTop(nowMs: Long): Long = (nowMs / 3_600_000L + 1) * 3_600_000L

fun Core.personalValues(): PersonalValues = page?.values ?: PersonalValues()

/** The cloud gate: the person's Cloud help switch, age and country, and Remote Config's switch after a fresh fetch. */
fun Core.cloudOpen(): Boolean = config.cloudOn(cloudHelpPasses())

private fun Core.failOf(f: KitFailure?): Got.Fallback = when (f?.kind) {
    FailureKind.RATE_LIMITED, FailureKind.SERVER_BUSY -> Got.Fallback(Why.QUOTA, nextHourTop(env.clock.nowMs()))
    FailureKind.OFFLINE -> Got.Fallback(Why.OFFLINE)
    FailureKind.DEVICE_MISSING -> Got.Fallback(Why.NO_MODEL)
    FailureKind.APP_CHECK, FailureKind.UNAUTHENTICATED, FailureKind.FORBIDDEN -> Got.Fallback(Why.REFUSED)
    FailureKind.CLOUD_OFF -> Got.Fallback(Why.CLOSED)
    else -> Got.Fallback(Why.CHECKS)
}

private val deviceStepOn = setOf(FailureKind.DEVICE_MISSING, FailureKind.DEVICE_BUSY, FailureKind.DEVICE_QUOTA)

/**
 * Spec A 11: ErrorCode.BACKGROUND_USE_BLOCKED, "inference is permitted only when the app is the top foreground
 * application". The call waits until the app is back in front, then runs again (at most 3 times).
 */
private suspend fun <T> Core.checkedInFront(
    featureId: String,
    prompt: KitPrompt,
    call: suspend (KitPrompt, Side?) -> RunResult<T>,
    check: (T) -> Reject?,
    cloudOnSecondFail: Boolean = false,
): com.midknightltd.hybridkit.ai.Checked<T> {
    var r = router.checkedWithReason(featureId, prompt, call, check, cloudOnSecondFail)
    var tries = 0
    while (r.value == null && r.failure?.kind == FailureKind.BACKGROUND && tries < 3) {
        inFront.first { it }
        tries++
        r = router.checkedWithReason(featureId, prompt, call, check, cloudOnSecondFail)
    }
    return r
}

/** Saves the per feature yes ("Do not ask again" on the sheet), so the sheet is not shown again for this feature. */
fun Core.grantText(feature: String) {
    savePrivate { p ->
        val c = p.consent ?: Consent(updatedAt = now())
        p.copy(consent = c.copy(textFeatures = (c.textFeatures + feature).distinct(), updatedAt = now()))
    }
}

/** Shows the What goes up sheet. A payload with personal data in it is never shown or sent. */
private suspend fun Core.askUp(feature: String, text: String, alwaysAsk: Boolean = false, attachments: List<Attachment> = emptyList()): Decision? = try {
    whatGoesUp.ask(Payload(feature, text, attachments), alwaysAsk)
} catch (e: PersonalDataLeak) {
    null
}

/** The text features that are device only until the text yes (spec A "Consent before the instance"). */
private val DEVICE_FIRST = setOf(FeatureIds.F2, FeatureIds.F3, FeatureIds.F6, FeatureIds.F7)

/** Registers [feature] as PREFER_ON_DEVICE only with a text yes for it, else ONLY_ON_DEVICE. */
private fun Core.textMode(feature: String, yes: Boolean) {
    if (feature !in DEVICE_FIRST) return
    val f = router.feature(feature)
    val m = if (yes) Mode.PREFER_ON_DEVICE else Mode.ONLY_ON_DEVICE
    if (f.mode != m) router.register(f.copy(mode = m))
}

/**
 * A text feature (F2, F3, F6, F7, F8): the device first when it is ready; the cloud only with the per feature yes, an
 * open gate and a clean personal scan. [call] makes the model call on the side given (null: the feature's own mode).
 */
private suspend fun <T> Core.textCall(
    feature: String,
    promptText: String,
    scanText: String,
    call: suspend (KitPrompt, Side?) -> RunResult<T>,
    check: (T) -> Reject?,
): Got<T> {
    val personal = personalHit(scanText, personalValues())
    fun cloudOk() = cloudOpen() && online && !personal
    val kp = KitPrompt(promptText)
    textMode(feature, feature in consent.textFeatures)
    var steppedFromDevice = false

    if (gate.isReady) {
        var failedSide: Side? = null
        val r = checkedInFront(
            feature, kp,
            call = { p, side ->
                val target = side ?: Side.DEVICE
                call(p, target).also { if (it is RunResult.Failed) failedSide = target }
            },
            check = check,
            cloudOnSecondFail = cloudOk() && feature in consent.textFeatures,
        )
        if (r.value != null) {
            if (r.side == Side.DEVICE) deviceNoteFlow.value = null
            return Got.Ok(r.value!!, r.side, r.reply?.cloudModel ?: r.reply?.deviceModelName)
        }
        val f = r.failure
        if (f == null) return Got.Fallback(Why.CHECKS)
        if (f.kind == FailureKind.TIMEOUT && failedSide == Side.DEVICE &&
            (feature == FeatureIds.F3 || feature == FeatureIds.F7)
        ) return Got.Fallback(Why.DEVICE_TIMEOUT)
        // Spec A 11: after BUSY at 1, 2 and 4 s, and after the battery quota, the phone says so; then the cloud or plain.
        when (f.kind) {
            FailureKind.DEVICE_BUSY -> deviceNoteFlow.value = com.midknightltd.highwaterlist.ui.S("device.busy")
            FailureKind.DEVICE_QUOTA -> deviceNoteFlow.value = com.midknightltd.highwaterlist.ui.S("device.quota")
            else -> {}
        }
        if (f.kind !in deviceStepOn) return failOf(f)
        steppedFromDevice = true
    }
    if (personal) return Got.Fallback(Why.PERSONAL)
    if (!online) return Got.Fallback(Why.OFFLINE)
    if (!cloudOpen()) return Got.Fallback(Why.CLOSED)
    if (feature !in consent.textFeatures) {
        val d = askUp(feature, promptText) ?: return Got.Fallback(Why.PERSONAL)
        if (d != Decision.SEND) return Got.Fallback(Why.DECLINED)
    }
    if (!cloudOk()) return Got.Fallback(Why.CLOSED)
    // The yes covers this exact text: only now may a cloud capable instance exist; afterwards the saved yes decides.
    textMode(feature, true)
    val r = try {
        // A feature that prefers the phone would pick the phone again; after the phone failed, this call is the cloud's.
        checkedInFront(feature, kp, call = { p, side -> call(p, side ?: if (steppedFromDevice) Side.CLOUD else null) }, check = check)
    } finally {
        textMode(feature, feature in consent.textFeatures)
    }
    if (r.value != null) return Got.Ok(r.value!!, r.side, r.reply?.cloudModel ?: r.reply?.deviceModelName)
    return if (r.failure == null) Got.Fallback(Why.CHECKS) else failOf(r.failure)
}

/** A typed text feature: the full shared schema check first (part 1 of the rows rule), then [check]. */
private suspend fun <T : Any> Core.objCall(
    feature: String,
    promptText: String,
    scanText: String,
    schema: KitSchema<T>,
    check: (T) -> Reject?,
): Got<T> {
    var lastText = ""
    // An answer that does not decode into the type (a row with no name, T01) is a schema reject like any other: it is
    // counted as rejected and asked once more, not taken as a failed call. The value is then null and never kept.
    val got: Got<T?> = textCall(
        feature, promptText, scanText,
        call = { p, side -> router.obj(feature, p, schema, side).also { lastText = if (it is RunResult.Ok) it.reply.text else "" }.schemaMissAsNull(side) },
        check = { v -> if (v == null) Reject("schema", SCHEMA_RULE) else typedRule(schema, lastText, v)?.let { Reject("schema", it) } ?: check(v) },
    )
    @Suppress("UNCHECKED_CAST")
    return got as Got<T>
}

/** A typed answer that did not decode (BAD_OUTPUT) as an answer with no value, so the check can refuse it as schema. */
private fun <T : Any> RunResult<T>.schemaMissAsNull(side: Side?): RunResult<T?> = when (this) {
    is RunResult.Ok -> this
    is RunResult.Failed -> if (failure.kind != FailureKind.BAD_OUTPUT) this else RunResult.Ok(ModelReply<T?>(null, "", side ?: Side.DEVICE, null, 0, null, 1))
}

/**
 * A check's own reason as one of the ledger's codes (spec A ledger_entry reject_reason: schema, empty, quote, digits,
 * length, ids, range, personal, refusal, truncated, context). A number or money sign is digits; a size limit (letters,
 * words, lines, paragraphs) is length; a missing or unknown slot or a forbidden mark is the answer's shape, schema.
 */
internal fun reasonCode(reason: String?): String = when (reason) {
    "digit", "digits", "currency" -> "digits"
    "length", "words", "lines", "paragraphs" -> "length"
    "damage" -> "context"
    else -> "schema"
}

/** The retry line for an answer that does not fit the schema at all. */
internal const val SCHEMA_RULE = "answer in the exact JSON shape asked for, every field of every item filled"

/** The typed answer written out as the schema names it: every field, an absent one as null. */
private val answerJson = Json { encodeDefaults = true; explicitNulls = true }

/**
 * The full shared schema check of a typed answer. A cloud answer is JSON text, and the text is checked as sent. The
 * phone model's typed answer is an object with no text (Pixel, 25 Nov 2026: the empty text was refused and every typed
 * read failed), so the object itself is written out and checked.
 */
internal fun <T : Any> Core.typedRule(schema: KitSchema<T>, text: String, value: T?): String? {
    val file = schema.guardFile!!
    if (value == null || guard.shape(file, text) is JsonObject) return schemaRule(file, text)
    return firstError(file, answerJson.encodeToJsonElement(schema.serializer, value))
}

/** The first schema error as a rule line, or null when the answer passes the full shared schema. */
internal fun Core.schemaRule(file: String, text: String): String? {
    // A fence anywhere and a bare list for a one list shape are read (SchemaGuard.shape); the check still runs.
    val element = guard.shape(file, text) ?: return "the answer must be JSON"
    return firstError(file, element)
}

private fun Core.firstError(file: String, element: JsonElement): String? {
    val e = guard.check(file, element).errors.firstOrNull() ?: return null
    return "${e.path.ifEmpty { "/" }} ${e.message}"
}

// ---------- F2 typed line ----------

data class LineOut(
    val rows: List<F2Row>,
    val side: Side?,
    val plain: Boolean,
    val why: Why? = null,
    val nextTryMs: Long? = null,
    val left: List<LeftRow> = emptyList(),
)

suspend fun Core.readLine(line: String, localOnly: Boolean = false): LineOut {
    val t0 = env.clock.nowMs()
    telemetry.log("line_read_start")
    return readLineInner(line, localOnly).also { out ->
        logWhy("f2", out.why)
        telemetry.log("line_read_end", mapOf(
            "source" to if (out.plain) "builtin" else if (out.side == Side.CLOUD) "cloud" else "device",
            "rows" to cap(out.rows.size), "ms" to msSince(t0), "ok" to if (out.plain) "0" else "1",
        ))
    }
}

/** The F2 prompt for a line, exactly as readLine sends it (the PA7 batch proof sends the same). */
internal fun Core.linePrompt(text: String): String = fill(prompt("f2_line"), mapOf(
    "line" to text,
    "line_json_string" to Json.encodeToString(kotlinx.serialization.serializer<String>(), text),
    "room_names_json" to Json.encodeToString(kotlinx.serialization.serializer<List<String>>(), rooms.map { it.name }),
))

/** One F2 answer through the app's own checks: [parseOk] when it passes them, [fields] the kept rows, [why] the first refusal. */
data class LineCheck(val parseOk: Boolean, val fields: String, val why: String)

/**
 * The same checks readLine runs on an answer: the full shared schema on the raw text, then checkF2 on the items.
 * [value] is the engine's typed answer when it has one; otherwise the raw text is decoded here.
 */
internal fun Core.checkLineAnswer(line: String, raw: String, value: LineAnswer? = null): LineCheck {
    val text = line.trim().take(300)
    typedRule(lineSchema, raw, value)?.let { return LineCheck(false, "", it) }
    val v = value ?: AnswerJson.decode(raw, LineAnswer.serializer())
        ?: return LineCheck(false, "", "the answer did not decode")
    val c = checkF2(text, v.items.map { LineRow(plainName(it.name), it.qty.toLong(), it.cat, it.age_years, it.room) }, rooms.map { RoomRef(it.id, it.name, it.kind) })
    if (!c.ok) return LineCheck(false, "", c.reason ?: "check_failed")
    val fields = c.rows.joinToString("|") { r -> "name=${r.name};qty=${r.qty};cat=${r.cat};age=${r.age_years ?: ""};room=${r.room_id ?: ""}" }
    return LineCheck(true, fields, "")
}

private suspend fun Core.readLineInner(line: String, localOnly: Boolean): LineOut {
    val text = line.trim().take(300)
    fun plain(why: Why? = null, nextTryMs: Long? = null): LineOut {
        val r = plainRow(text)
        return LineOut(listOf(F2Row(r.name, r.qty, r.cat, r.age_years, null, null)), null, plain = true, why = why, nextTryMs = nextTryMs)
    }
    if (localOnly) return plain()
    val names = rooms.map { it.name }
    val p = linePrompt(text)
    val refs = rooms.map { RoomRef(it.id, it.name, it.kind) }
    var kept = emptyList<F2Row>()
    var left = emptyList<LeftRow>()
    val got = objCall(FeatureIds.F2, p, "$text ${names.joinToString(" ")}", lineSchema) { v ->
        val c = checkF2(text, v.items.map { LineRow(plainName(it.name), it.qty.toLong(), it.cat, it.age_years, it.room) }, refs)
        if (!c.ok) Reject("empty", "use only items the line names, with the line's own numbers") else {
            kept = c.rows
            left = c.left
            null
        }
    }
    if (got is Got.Ok) return LineOut(kept, got.side, plain = false, left = left)
    got as Got.Fallback
    return plain(got.why, got.nextTryMs)
}

// ---------- F3 damage note ----------

data class NoteOut(val text: String, val side: Side?, val why: Why? = null)

suspend fun Core.writeNote(item: Item, words: String): NoteOut {
    val t0 = env.clock.nowMs()
    telemetry.log("note_write_start")
    return writeNoteInner(item, words).also { out ->
        logWhy("f3", out.why)
        telemetry.log("note_write_end", mapOf(
            "source" to (out.side?.let { if (it == Side.CLOUD) "cloud" else "device" } ?: "builtin"),
            "ms" to msSince(t0), "ok" to if (out.side != null) "1" else "0",
        ))
    }
}

private suspend fun Core.writeNoteInner(item: Item, words: String): NoteOut {
    val w = words.trim().take(200)
    if (keepOriginalNote(w)) return NoteOut(w, null)
    val state = item.damageState?.let { labelOf("damage_state", it) }
    val template = prompt("f3_note").let {
        if (state == null) it.replace(Regex("^State: \\{damage_state\\}\\r?\\n", RegexOption.MULTILINE), "") else it
    }
    val p = fill(template, mapOf("name" to item.name, "damage_state" to state.orEmpty(), "words" to w))
    var kept = ""
    val got = textCall(FeatureIds.F3, p, "${item.name} $w",
        call = { kp, side -> router.text(FeatureIds.F3, kp, side) },
        check = { text ->
            val plain = plainText(text)
            val c = checkF3(plain, w, item.name)
            if (!c.ok) Reject(reasonCode(c.reason), if (c.reason == "damage") "do not add a claim about damage" else "one sentence, no new numbers") else { kept = c.text ?: plain; null }
        })
    return if (got is Got.Ok) NoteOut(kept, got.side) else NoteOut(w, null, (got as Got.Fallback).why)
}

// ---------- F7 what else ----------

data class PillsOut(val pills: List<Pill>, val side: Side? = null, val why: Why? = null)

fun Core.roomReminders(kind: String): List<BuiltinReminder> {
    val rooms = Shared.json("tables/room_reminders.json")["rooms"]?.jsonObject ?: return emptyList()
    val list = rooms[kind] ?: rooms["other"] ?: return emptyList()
    return list.jsonArray.map {
        val o = it.jsonObject
        BuiltinReminder(o.getValue("name").jsonPrimitive.content, o.getValue("category").jsonPrimitive.content)
    }
}

suspend fun Core.whatElse(room: Room, onList: List<String>, shown: List<String>, localOnly: Boolean = false): PillsOut {
    telemetry.log("room_prompt_start")
    return whatElseInner(room, onList, shown, localOnly).also { out ->
        val first = out.pills.firstOrNull()
        val src = if (first != null && first.source == "model") when (out.side) { Side.CLOUD -> "cloud"; Side.DEVICE -> "device"; else -> "unknown" } else "builtin"
        logWhy("f7", out.why)
        telemetry.log("room_prompt_end", mapOf("source" to src, "shown" to cap(out.pills.size), "added" to 0))
    }
}

private suspend fun Core.whatElseInner(room: Room, onList: List<String>, shown: List<String>, localOnly: Boolean): PillsOut {
    val builtin = roomReminders(room.kind)
    if (localOnly) return PillsOut(checkF7(emptyList(), onList, shown, builtin))
    val names = onList.take(40).map { it.take(30) }
    val p = fill(prompt("f7_room"), mapOf(
        "room_kind" to labelOf("room_kind", room.kind),
        "names" to names.joinToString(", ").ifEmpty { "nothing yet" },
    ))
    var pills = emptyList<Pill>()
    val got = objCall(FeatureIds.F7, p, names.joinToString(" "), roomSchema) { v ->
        pills = checkF7(v.suggestions.map(::plainName), onList, shown, builtin)
        null
    }
    return if (got is Got.Ok) PillsOut(pills, got.side) else PillsOut(checkF7(emptyList(), onList, shown, builtin), null, (got as Got.Fallback).why)
}

// ---------- F6 letter ----------

data class LetterIn(val cause: String, val asks: List<String>, val hasEstimates: Boolean, val hasOverLimit: Boolean)
data class LetterOut(val body: String, val side: Side?, val builtin: Boolean, val why: Why? = null, val model: String? = null)

fun letterPrompt(i: LetterIn): String =
    fill(prompt("f6_letter"), mapOf("cause" to letterCauseWord(i.cause)))

suspend fun Core.writeLetter(i: LetterIn, localOnly: Boolean = false): LetterOut {
    val t0 = env.clock.nowMs()
    telemetry.log("letter_start")
    return writeLetterInner(i, localOnly).also { out ->
        logWhy("f6", out.why)
        telemetry.log("letter_end", mapOf(
            "source" to if (out.builtin) "builtin" else if (out.side == Side.CLOUD) "cloud" else "device",
            "ms" to msSince(t0), "ok" to if (out.builtin) "0" else "1",
        ))
    }
}

private suspend fun Core.writeLetterInner(i: LetterIn, localOnly: Boolean): LetterOut {
    val body = builtinBody(Shared.text("tables/letter_builtin.txt"), i.hasEstimates, i.asks)
    if (localOnly) return LetterOut(body, null, builtin = true)
    var opening = ""
    val got = textCall(FeatureIds.F6, letterPrompt(i), "",
        call = { kp, side -> router.text(FeatureIds.F6, kp, side) },
        check = { text ->
            val c = checkLetterOpening(text, i.cause)
            if (c.text == null) Reject(reasonCode(c.reason), "return only the requested opening sentence")
            else { opening = c.text; null }
        })
    if (got is Got.Ok) return LetterOut("$opening\n\n$body", got.side, builtin = false, model = got.model)
    return LetterOut(body, null, builtin = true, why = (got as Got.Fallback).why)
}

// ---------- F8 prices ----------

data class PriceRangeOut(val low: Long, val high: Long, val side: Side)
data class PricesOut(val ranges: Map<String, PriceRangeOut>, val noPrice: List<String>, val why: Why? = null, val nextTryMs: Long? = null)

fun pricePrompt(batch: List<Pair<String, String>>, country: String?, currency: String): String {
    val rows = batch.mapIndexed { n, (name, cat) -> "${n + 1}. $name|$cat" }.joinToString("\n")
    var p = prompt("f8_price").replace("{currency}", currency).replaceFirst("{rows}", rows)
    p = if (country != null) p.replaceFirst("{country}", country) else p.replaceFirst(" in {country}", "")
    return p.trimEnd()
}

suspend fun Core.suggestPrices(rows: List<Item>): PricesOut {
    val t0 = env.clock.nowMs()
    telemetry.log("price_start")
    return suggestPricesInner(rows).also { out ->
        val first = out.ranges.values.firstOrNull()
        logWhy("f8", out.why)
        telemetry.log("price_end", mapOf(
            "source" to (first?.let { if (it.side == Side.CLOUD) "cloud" else "device" } ?: "none"),
            "rows" to cap(rows.size), "kept" to cap(out.ranges.size), "ms" to msSince(t0),
        ))
    }
}

private suspend fun Core.suggestPricesInner(rows: List<Item>): PricesOut {
    val cl = claim
    val currency = cl?.currency ?: "USD"
    val places = cl?.currencyPlaces ?: 2
    val ranges = mutableMapOf<String, PriceRangeOut>()
    val noPrice = mutableListOf<String>()
    val device = gate.isReady
    val cloud = cloudOpen() && online && FeatureIds.F8 in consent.textFeatures
    val size = (if (cloud) configNumber("price_batch_cloud") else configNumber("price_batch_device"))?.toInt()?.takeIf { it > 0 }
        ?: if (cloud) 20 else 5
    var why: Why? = null
    var nextTry: Long? = null
    for (batch in rows.chunked(size)) {
        val p = pricePrompt(batch.map { it.name to it.category }, cl?.country, currency)
        var res: com.midknightltd.highwaterlist.logic.F8Result? = null
        val got = objCall(FeatureIds.F8, p, batch.joinToString(" ") { it.name }, priceSchema) { v ->
            val c = checkF8(batch.indices.map { it + 1 }, v.estimates.map { PriceEntry(it.n, it.low?.toLong(), it.high?.toLong()) }, places)
            if (!c.ok) Reject("ids", "one entry for each n sent, each n once") else { res = c; null }
        }
        val r = res
        if (got !is Got.Ok || r == null) {
            (got as? Got.Fallback)?.let { why = it.why; nextTry = it.nextTryMs } ?: run { why = Why.CHECKS }
            batch.forEach { noPrice += it.id }
            if (!device && !cloud) break
            continue
        }
        batch.forEachIndexed { n, item ->
            val x = r.ranges[n + 1]
            if (x != null) ranges[item.id] = PriceRangeOut(x.low, x.high, got.side) else noPrice += item.id
        }
    }
    return PricesOut(ranges, noPrice, why, nextTry)
}

/**
 * Saves each range on the row it was asked for. Returns how many ranges were not saved because the row changed (spec
 * T39: "Some items changed. Review the remaining prices.").
 */
fun Core.applyPrices(asked: List<Item>, out: PricesOut): Int {
    var skipped = 0
    asked.forEach { asked1 ->
        val r = out.ranges[asked1.id] ?: return@forEach
        // The row as it is now, not as it was asked: a deleted row stays deleted, and a renamed, recategorised or
        // already priced row keeps what the person did (web jobs.ts: rowHash of name, category and price state).
        val item = workspace.value.items[asked1.id]
        if (item == null || item.name != asked1.name || item.category != asked1.category || item.priceState != asked1.priceState) {
            skipped++
            return@forEach
        }
        saveItem(item.copy(
            priceState = "estimate",
            estLowMinor = r.low,
            estHighMinor = r.high,
            priceOrigin = if (r.side == Side.CLOUD) "cloud_estimate" else "device_estimate",
            updatedAt = now(),
        ))
    }
    return skipped
}

// ---------- F1 photo ----------

data class PhotoOut(val rows: List<PhotoRow>, val side: Side?, val cut: Boolean, val why: Why? = null)

fun Core.photoPrompt(roomKind: String): Pair<Int, String> {
    val max = configNumber("photo_rows_max")?.toInt()?.takeIf { it > 0 } ?: 8
    return max to fill(prompt("f1_photo"), mapOf("MAX" to max.toString(), "room_kind" to labelOf("room_kind", roomKind)))
}

/**
 * Reads one photo. On the device only, unless [cloud] is set: then the person has already seen the crop on the What goes
 * up sheet (photos are asked about every time) and said send.
 */
suspend fun Core.readPhoto(image: Bitmap, bytes: Int, roomKind: String, cloud: Boolean = false): PhotoOut {
    val t0 = env.clock.nowMs()
    telemetry.log("photo_read_start")
    if (cloud) telemetry.log("crop_review_start")
    return readPhotoInner(image, bytes, roomKind, cloud).also { out ->
        if (cloud && (out.why == null || out.why == Why.DECLINED)) {
            telemetry.log("crop_review_end", mapOf("result" to if (out.why == Why.DECLINED) "not_now" else "send"))
        }
        logWhy("f1", out.why)
        telemetry.log("photo_read_end", mapOf(
            "source" to when (out.side) { Side.CLOUD -> "cloud"; Side.DEVICE -> "device"; else -> "none" },
            "rows" to cap(out.rows.size), "ms" to msSince(t0), "ok" to if (out.why != null) "0" else "1",
        ))
    }
}

private suspend fun Core.readPhotoInner(image: Bitmap, bytes: Int, roomKind: String, cloud: Boolean): PhotoOut {
    val (max, p) = photoPrompt(roomKind)
    val stop = Shared.json("tables/stop_words.json")["photo_stop"]?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty()
    var rows = emptyList<PhotoRow>()
    var cut = false
    var lastText = ""
    val check: (PhotoAnswer) -> Reject? = { v ->
        typedRule(photoSchema, lastText, v)?.let { Reject("schema", it) } ?: run {
            cut = v.items.size > max
            rows = checkF1(v.items.map { PhotoRow(plainName(it.name), it.qty.toLong(), it.cat) }, stop, max)
            null
        }
    }
    val side = if (cloud) Side.CLOUD else Side.DEVICE
    if (!cloud && !gate.isReady) return PhotoOut(emptyList(), null, false, Why.NO_MODEL)
    if (cloud && (!cloudOpen() || !online)) return PhotoOut(emptyList(), null, false, Why.CLOSED)
    if (cloud) {
        val d = askUp(FeatureIds.F1, p, alwaysAsk = true, attachments = listOf(Attachment("image", bytes, "${image.width} x ${image.height}")))
            ?: return PhotoOut(emptyList(), null, false, Why.PERSONAL)
        if (d != Decision.SEND) return PhotoOut(emptyList(), null, false, Why.DECLINED)
    }
    val r = checkedInFront(FeatureIds.F1, KitPrompt(p, image, bytes),
        call = { kp, s -> router.obj(FeatureIds.F1, kp, photoSchema, s ?: side).also { if (it is RunResult.Ok) lastText = it.reply.text } },
        check = check)
    return if (r.value != null) PhotoOut(rows, r.side, cut) else PhotoOut(emptyList(), null, cut, failOf(r.failure).why)
}

// ---------- F5 personal page (device only, never anything else) ----------

suspend fun Core.readPage(image: Bitmap, bytes: Int, onUnavailable: () -> Unit = {}): F5Result? {
    val t0 = env.clock.nowMs()
    telemetry.log("page_read_start")
    return readPageInner(image, bytes, onUnavailable).also { out ->
        telemetry.log("page_read_end", mapOf("ms" to msSince(t0), "ok" to if (out != null) "1" else "0"))
    }
}

private suspend fun Core.readPageInner(image: Bitmap, bytes: Int, onUnavailable: () -> Unit): F5Result? {
    if (!gate.isReady) {
        onUnavailable()
        return null
    }
    val places = claim?.currencyPlaces ?: 2
    var lastText = ""
    val r = checkedInFront(FeatureIds.F5, KitPrompt(prompt("f5_page").trimEnd(), image, bytes),
        call = { kp, _ -> router.obj(FeatureIds.F5, kp, pageSchema, Side.DEVICE).also { if (it is RunResult.Ok) lastText = it.reply.text } },
        check = { v -> typedRule(pageSchema, lastText, v)?.let { Reject("schema", it) } })
    val v = r.value ?: run {
        if (r.failure?.kind == FailureKind.DEVICE_MISSING) onUnavailable()
        return null
    }
    fun plain(s: String?) = s?.let(::plainName)
    return checkF5(PageAnswer(plain(v.insured_name), plain(v.address), plain(v.policy_number), plain(v.contents_limit_text),
        plain(v.deductible_text), plain(v.period_start), plain(v.period_end)), places)
}

// ---------- S20 Try it ----------

sealed interface TryOut {
    data class Answer(val text: String, val side: Side, val ms: Long) : TryOut
    data class Error(val kind: FailureKind) : TryOut
}

/** S20 "Try it": one full sentence test on the device only, never the cloud. */
suspend fun Core.tryDevice(promptText: String): TryOut =
    when (val r = router.text(FeatureIds.F3, KitPrompt(promptText), Side.DEVICE)) {
        is RunResult.Ok -> TryOut.Answer(plainText(r.reply.text), r.reply.side, r.reply.ms)
        is RunResult.Failed -> TryOut.Error(r.failure.kind)
    }

/** S20 "Try cloud": the What goes up sheet first, then one cloud call. Null when the person did not send. */
suspend fun Core.tryCloud(promptText: String): TryOut? {
    if (!cloudOpen() || !online) return null
    val d = askUp(FeatureIds.F3, promptText, alwaysAsk = true) ?: return null
    if (d != Decision.SEND) return null
    return when (val r = router.text(FeatureIds.F3, KitPrompt(promptText), Side.CLOUD)) {
        is RunResult.Ok -> TryOut.Answer(plainText(r.reply.text), r.reply.side, r.reply.ms)
        is RunResult.Failed -> TryOut.Error(r.failure.kind)
    }
}

/** The Remote Config key that lists the cloud models for a feature (the booklet uses the heavy list). */
fun Core.modelKeyOf(feature: String): String =
    if ((runCatching { router.feature(feature).cloudTimeoutMs }.getOrNull() ?: 0L) >= 120_000L) "cloud_models_heavy" else "cloud_models_light"
