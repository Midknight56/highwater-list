package com.midknightltd.highwaterlist.data

import com.midknightltd.highwaterlist.logic.SentPage
import com.midknightltd.highwaterlist.logic.Shared
import com.midknightltd.highwaterlist.logic.amountInQuote
import com.midknightltd.highwaterlist.logic.buildSendPdf
import com.midknightltd.highwaterlist.logic.findQuote
import com.midknightltd.highwaterlist.logic.norm
import com.midknightltd.highwaterlist.logic.parseMoney
import com.midknightltd.highwaterlist.logic.parts
import com.midknightltd.highwaterlist.logic.timingDays
import com.midknightltd.hybridkit.ai.KitPrompt
import com.midknightltd.hybridkit.ai.RunResult
import com.midknightltd.hybridkit.core.FailureKind
import com.midknightltd.hybridkit.core.Side
import com.midknightltd.hybridkit.preview.Attachment
import com.midknightltd.hybridkit.preview.Decision
import com.midknightltd.hybridkit.preview.PersonalDataLeak
import com.midknightltd.hybridkit.preview.Payload
import com.midknightltd.hybridkit.queue.CloudJob
import com.midknightltd.hybridkit.queue.HandlerResult
import com.midknightltd.hybridkit.queue.JobStatus
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.security.MessageDigest

// F4 booklet, the same flow as web ai/jobs.ts and screens/S13Booklet.tsx: the selected pages' text becomes a text only
// PDF, split into parts of at most 20 pages with one page of overlap; one cloud request per part, as a queued job whose
// payload never leaves this device; each rule's quote is checked against the sent text before it becomes a card.

@Serializable
data class BookletSource(
    @SerialName("source_id") val sourceId: String,
    @SerialName("left_out") val leftOut: Int,
    val unreadable: Int,
    val pages: Int,
)

@Serializable
data class LeftCard(val kind: String, val title: String, val quote: String, val why: String)

@Serializable
data class BookletResult(
    @SerialName("source_id") val sourceId: String,
    val found: Int,
    val dropped: Int,
    val left: List<LeftCard> = emptyList(),
    @SerialName("failed_parts") val failedParts: Int = 0,
    @SerialName("pages_sent") val pagesSent: Int,
    val at: String,
    val failed: Boolean = false,
)

@Serializable
data class BookletPage(val page: Int, val text: String)

@Serializable
data class BookletPartRef(val file: String, val bytes: Int, val map: List<Int>)

@Serializable
data class BookletPayload(
    @SerialName("work_id") val workId: String,
    @SerialName("source_id") val sourceId: String,
    @SerialName("source_sha256") val sourceSha256: String,
    val pages: List<BookletPage>,
    val parts: List<BookletPartRef>,
)

@Serializable
data class RawCard(
    val kind: String,
    val title: String,
    val quote: String,
    val page: Int,
    @SerialName("amount_text") val amountText: String? = null,
    @SerialName("timing_text") val timingText: String? = null,
)

@Serializable
data class PartDone(val i: Int, val cards: List<RawCard> = emptyList(), val model: String? = null, val failed: Boolean = false)

const val BOOKLET_JOB = "booklet"

private fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

private fun bookletPrompt(map: List<Int>): String {
    val pageMap = map.mapIndexed { n, orig -> """{"file_page":${n + 1},"original_page":$orig}""" }.joinToString(",", "[", "]")
    return Shared.text("prompts/f4_booklet.txt").replace("{page_map_json}", pageMap).trimEnd()
}

sealed interface SendOut {
    data object Queued : SendOut
    data object NotSent : SendOut
    data object Closed : SendOut
}

/**
 * Builds the send file from the selected pages, shows it on the What goes up sheet (asked every time), and on Send
 * queues the job. Returns [SendOut.Closed] when the cloud is closed.
 */
suspend fun Core.sendBooklet(selected: List<SentPage>, allPages: Int, leftOut: Int, unreadable: Int, sourceSha256: String): SendOut {
    if (selected.isEmpty()) return SendOut.NotSent
    // R05 (S13): a page flagged "Looks personal" never goes, even if it was ticked back in; the scan runs again here.
    val values = personalValues()
    if (selected.any { com.midknightltd.highwaterlist.logic.personalHit(it.text, values, "page") }) return SendOut.NotSent
    if (!cloudOpen()) return SendOut.Closed
    val whole = buildSendPdf(selected)
    val label = "${com.midknightltd.highwaterlist.ui.S("up.pages", "n" to selected.size)}: ${selected.joinToString(", ") { it.page.toString() }}"
    telemetry.log("consent_start", mapOf("feature" to "f4", "kind" to "pdf"))
    val decision = try {
        whatGoesUp.ask(Payload(FeatureIds.F4, bookletPrompt(whole.map), listOf(Attachment("pdf", whole.bytes.size, label))), alwaysAsk = true)
    } catch (e: PersonalDataLeak) {
        return SendOut.NotSent
    }
    telemetry.log("consent_end", mapOf("feature" to "f4", "kind" to "pdf", "result" to if (decision == Decision.SEND) "send" else "not_now"))
    if (decision != Decision.SEND) return SendOut.NotSent
    if (!cloudOpen()) return SendOut.Closed

    val workId = newId()
    val refs = parts(selected).mapIndexed { i, group ->
        val built = buildSendPdf(group)
        val file = "work/$workId/part-$i.pdf"
        env.store.putFile(file, built.bytes)
        BookletPartRef(file, built.bytes.size, built.map)
    }
    val sourceId = newId()
    val payload = BookletPayload(workId, sourceId, sourceSha256, selected.map { BookletPage(it.page, it.text) }, refs)
    env.store.putFile("work/$workId/payload.json", StoreJson.encodeToString(BookletPayload.serializer(), payload).toByteArray())
    savePrivate { it.copy(policySource = BookletSource(sourceId, leftOut, unreadable, allPages)) }
    grantJob(payload)
    queue.enqueue(BOOKLET_JOB, payloadRef = "work/$workId/payload.json", id = workId, approved = true)
    telemetry.log("booklet_start", mapOf("pages" to com.midknightltd.hybridkit.telemetry.capCount(allPages), "kept" to 0, "dropped" to 0, "state" to "waiting_quota"))
    return SendOut.Queued
}

private fun Core.loadPayload(ref: String?): BookletPayload? =
    ref?.let { env.store.getFile(it) }?.let { runCatching { StoreJson.decodeFromString(BookletPayload.serializer(), it.toString(Charsets.UTF_8)) }.getOrNull() }

private val partsSerializer = ListSerializer(PartDone.serializer())

/** The prompt each grant is tied to: a new prompt version needs a new Send (16.A2). */
const val PROMPT_VERSION = 1

/** The hash a Send covers: the reviewed content, not the work id. */
internal fun payloadSha(p: BookletPayload): String =
    java.security.MessageDigest.getInstance("SHA-256").digest(StoreJson.encodeToString(BookletPayload.serializer(), p.copy(workId = "")).toByteArray())
        .joinToString("") { "%02x".format(it) }

/** Records the Send for this job's exact content (16.A2 file_grants). Cloud help off clears every grant. */
internal fun Core.grantJob(p: BookletPayload) {
    val g = FileGrant(p.workId, payloadSha(p), PROMPT_VERSION, now())
    savePrivate { pd -> val c = pd.consent ?: Consent(updatedAt = now()); pd.copy(consent = c.copy(fileGrants = c.fileGrants.filter { it.workId != p.workId } + g)) }
}

/** Every send checks consent again, right before it goes (16.A2): an open cloud and this job's own Send. */
internal fun Core.mayDispatch(p: BookletPayload): Boolean {
    val sha = payloadSha(p)
    return cloudOpen() && consent.fileGrants.any { it.workId == p.workId && it.payloadSha256 == sha && it.promptVersion == PROMPT_VERSION }
}

/** The job handler: one request per part not yet done; progress is kept so a retry never repeats a finished part. */
fun Core.registerBookletJob() {
    queue.register(BOOKLET_JOB) { job, model -> startingAt(FeatureIds.F4, model) { runBooklet(job) } }
}

/**
 * The job's calls start at the model the queue picked for this try (web jobs.ts: modelIndex) and still step down the
 * rest of the feature's own list, as Android has no queue timer to come back by itself. The whole list is put back
 * after, on whatever the feature is by then (a price call may have changed its mode meanwhile).
 */
private suspend fun <T> Core.startingAt(featureId: String, model: String, run: suspend () -> T): T {
    val whole = router.feature(featureId).cloudModels
    router.register(router.feature(featureId).copy(cloudModels = {
        val list = whole()
        val at = list.indexOf(model).coerceAtLeast(0)
        list.drop(at) + list.take(at)
    }))
    try {
        return run()
    } finally {
        router.register(router.feature(featureId).copy(cloudModels = whole))
    }
}

/** The kinds web's kit queue fails at once (FAIL_AT_ONCE in web/kit/queue.ts) that Android's FailureKind has. */
private val FAIL_AT_ONCE = setOf(FailureKind.TOO_BIG, FailureKind.FORBIDDEN)

internal suspend fun Core.runBooklet(job: CloudJob): HandlerResult {
    val p = loadPayload(job.payloadRef) ?: return HandlerResult.Fail("payload_missing")
    val progressFile = "work/${p.workId}/progress.json"
    val done = env.store.getFile(progressFile)?.let { runCatching { StoreJson.decodeFromString(partsSerializer, it.toString(Charsets.UTF_8)) }.getOrNull() }
        .orEmpty().toMutableList()
    for ((i, part) in p.parts.withIndex()) {
        if (done.any { it.i == i }) continue
        val pdf = env.store.getFile(part.file) ?: return HandlerResult.Fail("payload_missing")
        if (!mayDispatch(p)) return HandlerResult.Fail("no_consent")
        when (val r = router.obj(FeatureIds.F4, KitPrompt(bookletPrompt(part.map), pdf = pdf), bookletSchema, Side.CLOUD)) {
            is RunResult.Ok -> {
                val cards = r.reply.value.cards.map { c ->
                    RawCard(c.kind, c.title, c.quote, part.map.getOrNull(c.page - 1) ?: c.page, c.amount_text, c.timing_text)
                }
                done += PartDone(i, cards, r.reply.cloudModel)
            }
            is RunResult.Failed -> {
                if (r.failure.kind == FailureKind.BAD_OUTPUT) {
                    done += PartDone(i, failed = true)
                } else if (r.failure.kind in FAIL_AT_ONCE) {
                    // Spec C R15: a part over the input quota (or a refused one) cannot pass by trying again. Fail now, onto
                    // the manual path. The kit queue on Android retries every kind; web's queue fails these at once.
                    env.store.putFile(progressFile, StoreJson.encodeToString(partsSerializer, done).toByteArray())
                    return HandlerResult.Fail(r.failure.kind.word)
                } else {
                    env.store.putFile(progressFile, StoreJson.encodeToString(partsSerializer, done).toByteArray())
                    return HandlerResult.Retry(r.failure)
                }
            }
        }
        env.store.putFile(progressFile, StoreJson.encodeToString(partsSerializer, done).toByteArray())
    }
    return HandlerResult.Done(StoreJson.encodeToString(partsSerializer, done))
}

/** The quote check on F4 cards (web checkCards): a rule whose quote, amount or time limit is not in the sent text is kept as "left out" with its reason. */
fun checkCards(p: BookletPayload, done: List<PartDone>, places: Int, now: String, newId: () -> String): Triple<List<RuleCard>, List<LeftCard>, Int> {
    val pages = p.pages.map { SentPage(it.page, it.text) }
    val kept = mutableListOf<RuleCard>()
    val left = mutableListOf<LeftCard>()
    val seen = mutableSetOf<String>()
    for (part in done) {
        for (c in part.cards) {
            val q = findQuote(pages, c.quote)
            val title = plainName(c.title).take(80)
            val amountOk = c.amountText.isNullOrEmpty() || amountInQuote(c.amountText, c.quote)
            val timingOk = c.timingText.isNullOrEmpty() || norm(c.quote).contains(norm(c.timingText))
            if (!q.found || !amountOk || !timingOk) {
                left += LeftCard(c.kind, title, c.quote, if (!q.found) "quote" else if (!amountOk) "amount" else "timing")
                continue
            }
            val key = "${c.kind}|${q.page}|${norm(c.quote)}"
            if (!seen.add(key)) continue
            val td = if (c.kind == "deadline" && !c.timingText.isNullOrEmpty()) timingDays(c.timingText) else null
            kept += RuleCard(
                id = newId(),
                kind = c.kind,
                title = title,
                quote = c.quote,
                page = q.page,
                endPage = q.endPage?.takeIf { it != q.page },
                origin = "cloud",
                sourceId = p.sourceId,
                sourceSha256 = p.sourceSha256,
                quoteSha256 = sha256(c.quote.toByteArray()),
                amountText = c.amountText,
                timingText = c.timingText,
                amountMinor = c.amountText?.let { parseMoney(it, places, 199_799_998_002_000L) }?.takeIf { it.ok }?.minor,
                dateMode = td?.date_mode,
                days = td?.days?.toLong(),
                countsFrom = td?.let { "loss_date" },
                deadlineTask = if (c.kind != "deadline") null else when {
                    Regex("proof of loss", RegexOption.IGNORE_CASE).containsMatchIn(c.quote) -> "proof_of_loss"
                    Regex("inventory|list", RegexOption.IGNORE_CASE).containsMatchIn(title) -> "inventory"
                    else -> "other"
                },
                model = part.model,
                createdAt = now,
                updatedAt = now,
            )
        }
    }
    return Triple(kept, left, done.count { it.failed })
}

/** Runs due jobs now (when online) and applies what finished. The screen calls it after Send; onSignal also runs it. */
suspend fun Core.runJobsNow() {
    val before = env.jobStore.all().associate { it.id to it.status }
    // The queue runs only while the cloud is open; each send also checks its own grant (runBooklet).
    if (cloudOpen()) queue.runDue(online)
    for (j in env.jobStore.all()) {
        if (j.kind == BOOKLET_JOB && j.status == JobStatus.WAITING_QUOTA && before[j.id] != JobStatus.WAITING_QUOTA) {
            telemetry.log("job_wait", mapOf("kind" to "booklet", "reason" to reasonValue("job_wait", j.lastError)))
        }
    }
    applyFinishedBooklets()
    clearFinishedPrices()
}

/** Applies every finished booklet job once: cards in, the result line saved, the job and its files removed. */
suspend fun Core.applyFinishedBooklets() {
    // R10: an uncertain job stays until Try now; it is not a finished failure.
    val jobs = env.jobStore.all().filter { it.kind == BOOKLET_JOB && (it.status == JobStatus.DONE || (it.status == JobStatus.FAILED && !it.uncertain)) }
    for (job in jobs) {
        val p = loadPayload(job.payloadRef)
        if (p != null && job.status == JobStatus.DONE) {
            val done = job.result?.let { runCatching { StoreJson.decodeFromString(partsSerializer, it) }.getOrNull() }.orEmpty()
            val (kept, left, failedParts) = checkCards(p, done, claim?.currencyPlaces ?: 2, now(), ::newId)
            // A newer booklet's cards are never replaced by an older job's result.
            if (privateData.value.policySource?.sourceId == p.sourceId) {
                save({ w -> w.copy(ruleCards = w.ruleCards + kept.associateBy { it.id }) }, *kept.map { "rule_card/${it.id}" }.toTypedArray())
                savePrivate {
                    it.copy(bookletResult = BookletResult(p.sourceId, kept.size, left.size, left, failedParts, p.pages.size, now(), failed = kept.isEmpty()))
                }
            }
        } else if (p != null && privateData.value.policySource?.sourceId == p.sourceId) {
            savePrivate { it.copy(bookletResult = BookletResult(p.sourceId, 0, 0, emptyList(), p.parts.size, p.pages.size, now(), failed = true)) }
        }
        if (job.status == JobStatus.DONE) telemetry.log("job_done", mapOf("kind" to "booklet"))
        else telemetry.log("job_fail", mapOf("kind" to "booklet", "reason" to reasonValue("job_fail", job.lastError)))
        val r = privateData.value.bookletResult?.takeIf { p != null && it.sourceId == p.sourceId }
        telemetry.log("booklet_end", mapOf(
            "pages" to com.midknightltd.hybridkit.telemetry.capCount(p?.pages?.size ?: 0), "kept" to (r?.found ?: 0), "dropped" to (r?.dropped ?: 0),
            "state" to if (job.status == JobStatus.DONE && r != null && !r.failed) "done" else "failed",
        ))
        queue.remove(job.id)
    }
}

/** What web S11 BookletState shows, as data. The screen picks the words. */
sealed interface BookletStatus {
    /** Offline, or a job with nothing read yet: "Waiting for signal". */
    data object Signal : BookletStatus
    /** Every cloud model is out of its free quota: the time of the next try. */
    data class Quota(val nextTryAt: Long) : BookletStatus
    /** Reading part [a] of [b]. */
    data class Reading(val a: Int, val b: Int) : BookletStatus
    /** Sign in or App Check still refused after the one refresh (kit V48): "Sign in again" with Try now. */
    data class Blocked(val jobId: String) : BookletStatus
    /** R10: the app closed mid send; it may have reached the cloud. Held until Try now (no resend by itself). */
    data class Uncertain(val jobId: String) : BookletStatus
    /** The job failed, or no rule came back. [left] are the rules left out, each with its why. */
    data class Failed(val left: List<LeftCard>) : BookletStatus
    /** Finished: the result line, with the page counts when the source is this booklet. */
    data class Done(val result: BookletResult, val source: BookletSource?) : BookletStatus
}

/** Web BookletState: the newest booklet job first, then the saved result of the booklet now in use. Null shows nothing. */
fun Core.bookletStatus(jobs: List<CloudJob>, online: Boolean): BookletStatus? {
    val job = jobs.filter { it.kind == BOOKLET_JOB }.maxByOrNull { it.createdAt }
    // Still refused by sign in or App Check after the one refresh: not waiting, not failed; the person signs in again.
    if (job?.status == JobStatus.BLOCKED) return BookletStatus.Blocked(job.id)
    if (job?.status == JobStatus.FAILED && job.uncertain) return BookletStatus.Uncertain(job.id)
    if (job != null && job.status != JobStatus.DONE && job.status != JobStatus.FAILED) {
        if (!online) return BookletStatus.Signal
        if (job.status == JobStatus.WAITING_QUOTA) return BookletStatus.Quota(job.nextTryAt.takeIf { it > 0 } ?: env.clock.nowMs())
        val p = loadPayload(job.payloadRef) ?: return BookletStatus.Signal
        val done = env.store.getFile("work/${p.workId}/progress.json")
            ?.let { runCatching { StoreJson.decodeFromString(partsSerializer, it.toString(Charsets.UTF_8)) }.getOrNull() }.orEmpty().size
        val a = done + if (job.status == JobStatus.RUNNING) 1 else 0
        return BookletStatus.Reading(minOf(a, p.parts.size), p.parts.size)
    }
    val res = privateData.value.bookletResult
    val src = privateData.value.policySource
    if (job?.status == JobStatus.FAILED || res?.failed == true) return BookletStatus.Failed(res?.left.orEmpty())
    if (res != null && (src == null || src.sourceId == res.sourceId)) return BookletStatus.Done(res, src)
    return null
}

// ---------- prices, Send when connected (spec A "No signal", web S10 sendLater and jobs.ts prices) ----------

const val PRICES_JOB = "prices"

@Serializable
data class PriceJobRow(val id: String, val name: String, val category: String, val hash: String)

@Serializable
data class PricesPayload(
    @SerialName("work_id") val workId: String,
    val rows: List<PriceJobRow>,
    val country: String?,
    val currency: String,
)

/** The row as it was asked: a row renamed, recategorised or priced since keeps what the person did (web rowHash). */
internal fun rowHash(i: Item): String = sha256("${i.name}|${i.category}|${i.priceState}".toByteArray())

internal fun payloadSha(p: PricesPayload): String =
    sha256(StoreJson.encodeToString(PricesPayload.serializer(), p.copy(workId = "")).toByteArray())

/** With no signal and no phone model, "Suggest prices" becomes "Send when connected" (web S10: !online && noDevice). */
fun Core.pricesLater(): Boolean = !online && !gate.isReady

/**
 * Shows the first 20 rows on the What goes up sheet; on Send, records the yes for F8 and this job's exact content and
 * queues the job. Nothing goes up now: the queue sends it when the signal returns, after checking the yes again.
 */
suspend fun Core.sendPricesLater(rows: List<Item>): SendOut {
    val batch = rows.filter { it.priceState == "none" }.take(20)
    if (batch.isEmpty()) return SendOut.NotSent
    // As web S10 sendLater: the sheet opens even with the cloud closed, as it says why and offers Cloud help. Returning
    // here left the button doing nothing at all.
    val cl = claim
    val payload = PricesPayload(newId(), batch.map { PriceJobRow(it.id, it.name, it.category, rowHash(it)) }, cl?.country, cl?.currency ?: "USD")
    val prompt = pricePrompt(payload.rows.map { it.name to it.category }, payload.country, payload.currency)
    // A plain try block (not `val x = try`), so the wiring gate sees the ask before the enqueue.
    val decision: Decision
    try {
        decision = whatGoesUp.ask(Payload(FeatureIds.F8, prompt), alwaysAsk = true)
    } catch (e: PersonalDataLeak) {
        return SendOut.NotSent
    }
    if (decision != Decision.SEND) return SendOut.NotSent
    savePrivate { pd -> val c = pd.consent ?: Consent(updatedAt = now()); pd.copy(consent = c.copy(textFeatures = (c.textFeatures + FeatureIds.F8).distinct(), updatedAt = now())) }
    if (!cloudOpen()) return SendOut.Closed
    env.store.putFile("work/${payload.workId}/payload.json", StoreJson.encodeToString(PricesPayload.serializer(), payload).toByteArray())
    val g = FileGrant(payload.workId, payloadSha(payload), PROMPT_VERSION, now())
    savePrivate { pd -> val c = pd.consent ?: Consent(updatedAt = now()); pd.copy(consent = c.copy(fileGrants = c.fileGrants.filter { it.workId != payload.workId } + g)) }
    queue.enqueue(PRICES_JOB, payloadRef = "work/${payload.workId}/payload.json", id = payload.workId, approved = true)
    return SendOut.Queued
}

fun Core.registerPricesJob() {
    queue.register(PRICES_JOB) { job, model -> startingAt(FeatureIds.F8, model) { runPrices(job) } }
}

internal suspend fun Core.runPrices(job: CloudJob): HandlerResult {
    val p = job.payloadRef?.let { env.store.getFile(it) }
        ?.let { runCatching { StoreJson.decodeFromString(PricesPayload.serializer(), it.toString(Charsets.UTF_8)) }.getOrNull() }
        ?: return HandlerResult.Fail("payload_missing")
    val sha = payloadSha(p)
    if (!(cloudOpen() && consent.fileGrants.any { it.workId == p.workId && it.payloadSha256 == sha && it.promptVersion == PROMPT_VERSION })) {
        return HandlerResult.Fail("no_consent")
    }
    val prompt = pricePrompt(p.rows.map { it.name to it.category }, p.country, p.currency)
    return when (val r = router.obj(FeatureIds.F8, KitPrompt(prompt), priceSchema, Side.CLOUD)) {
        is RunResult.Ok -> {
            val places = claim?.currencyPlaces ?: 2
            val c = com.midknightltd.highwaterlist.logic.checkF8(
                p.rows.indices.map { it + 1 },
                r.reply.value.estimates.map { com.midknightltd.highwaterlist.logic.PriceEntry(it.n, it.low?.toLong(), it.high?.toLong()) },
                places,
            )
            if (c.ok) {
                for ((n, row) in p.rows.withIndex()) {
                    val item = workspace.value.items[row.id] ?: continue
                    val range = c.ranges[n + 1] ?: continue
                    if (item.priceState != "none" || rowHash(item) != row.hash) continue
                    saveItem(item.copy(priceState = "estimate", estLowMinor = range.low, estHighMinor = range.high,
                        priceOrigin = "cloud_estimate", updatedAt = now()))
                }
            }
            HandlerResult.Done()
        }
        is RunResult.Failed -> if (r.failure.kind == FailureKind.BAD_OUTPUT) HandlerResult.Done() else HandlerResult.Retry(r.failure)
    }
}

/** A finished prices job saved its ranges as it ran; the job and its payload are then removed (web clears it too). */
suspend fun Core.clearFinishedPrices() {
    for (job in env.jobStore.all().filter { it.kind == PRICES_JOB && (it.status == JobStatus.DONE || it.status == JobStatus.FAILED) }) {
        queue.remove(job.id)
    }
}
