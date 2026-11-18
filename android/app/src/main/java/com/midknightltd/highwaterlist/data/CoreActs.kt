package com.midknightltd.highwaterlist.data

import com.midknightltd.hybridkit.queue.JobStatus
import java.io.File
import com.midknightltd.highwaterlist.logic.CsvItem
import com.midknightltd.hybridkit.base.SignInState
import com.midknightltd.highwaterlist.logic.CsvRoom
import com.midknightltd.highwaterlist.logic.DueInput
import com.midknightltd.highwaterlist.logic.DueResult
import com.midknightltd.highwaterlist.logic.F2Row
import com.midknightltd.highwaterlist.logic.F8Result
import com.midknightltd.highwaterlist.logic.Labels
import com.midknightltd.highwaterlist.logic.LetterHead
import com.midknightltd.highwaterlist.logic.LineRow
import com.midknightltd.highwaterlist.logic.MergeRow
import com.midknightltd.highwaterlist.logic.MoneyResult
import com.midknightltd.highwaterlist.logic.OfferItem
import com.midknightltd.highwaterlist.logic.OfferSummaryResult
import com.midknightltd.highwaterlist.logic.Pill
import com.midknightltd.highwaterlist.logic.ReadyCheckResult
import com.midknightltd.highwaterlist.logic.RoomRef
import com.midknightltd.highwaterlist.logic.Shared
import com.midknightltd.highwaterlist.logic.TotalsResult
import com.midknightltd.highwaterlist.logic.addDays
import com.midknightltd.highwaterlist.logic.dueFor
import com.midknightltd.highwaterlist.logic.dueTone
import com.midknightltd.highwaterlist.logic.findPairs
import com.midknightltd.highwaterlist.logic.isRealDate
import com.midknightltd.highwaterlist.logic.mergeRows
import com.midknightltd.highwaterlist.logic.offerSummary
import kotlinx.coroutines.launch
import com.midknightltd.highwaterlist.logic.mid
import com.midknightltd.highwaterlist.logic.offerSummary
import com.midknightltd.highwaterlist.logic.parseMoney
import com.midknightltd.highwaterlist.logic.readyCheck
import com.midknightltd.highwaterlist.logic.startFor
import com.midknightltd.highwaterlist.logic.totals
import com.midknightltd.hybridkit.ai.KitPrompt
import com.midknightltd.hybridkit.ai.RunResult
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

// ---- Calculations and Display ----

val Core.totals: TotalsResult
    get() = totals(workspace.value.items.values.map { it.toPricedRow() })

val Core.currencyPlaces: Int
    get() = claim?.currencyPlaces ?: 2

val Core.currencyCode: String
    get() = claim?.currency ?: "USD"

fun Core.money(minor: Long): String =
    Format.money(minor, currencyCode, currencyPlaces)

fun Core.roomTotal(roomId: String): Long {
    var sum = 0L
    for (i in workspace.value.itemsIn(roomId)) {
        if (!i.confirmed) continue
        if (i.priceState == "confirmed" && i.unitPriceMinor != null) {
            sum += i.qty * i.unitPriceMinor
        } else if (i.priceState == "estimate" && i.estLowMinor != null && i.estHighMinor != null) {
            sum += i.qty * mid(i.estLowMinor, i.estHighMinor)
        }
    }
    return sum
}

fun Core.priceWords(i: Item): String = when (i.priceState) {
    "confirmed" -> i.unitPriceMinor?.let { money(it) } ?: "No price"
    "estimate" -> if (i.estLowMinor != null && i.estHighMinor != null) {
        "About " + money(mid(i.estLowMinor, i.estHighMinor))
    } else "No price"
    else -> "No price"
}

data class NextDue(val card: RuleCard, val result: DueResult)

val Core.nextDue: NextDue?
    get() {
        val cl = claim ?: return null
        var best: NextDue? = null
        for (card in cards.filter { it.kind == "deadline" && it.inUse }) {
            val start = startFor(card.countsFrom, card.startDate, cl.lossDate)
            val res = dueFor(DueInput(card.dateMode, start, card.days, card.exactDueDate), today())
            if (res.left != null) {
                if (best == null || (best.result.left != null && res.left < best.result.left!!)) {
                    best = NextDue(card, res)
                }
            }
        }
        return best
    }

val Core.pairs: List<Pair<Item, Item>>
    get() = findPairs(workspace.value.confirmedItems.map { it.toDoubleRow() }).mapNotNull { (da, db) ->
        val a = workspace.value.item(da.id)
        val b = workspace.value.item(db.id)
        if (a != null && b != null) a to b else null
    }

val Core.ready: ReadyCheckResult
    get() = readyCheck(workspace.value.items.values.map { it.toReadyItem() }, pairs.size)

fun Core.readyCheck(): ReadyCheckResult = ready

val Core.deviceReady: Boolean
    get() = gate.isReady

// ---- S2 Setup & Claim ----

fun Core.claimErrors(lossDate: String, currency: String, places: Int): Map<String, String> {
    val errs = mutableMapOf<String, String>()
    if (!isRealDate(lossDate) || lossDate > today()) {
        errs["date"] = "Pick a date that is today or earlier"
    }
    if (currency.length != 3 || !currency.all { it in 'A'..'Z' }) {
        errs["currency"] = "Use a 3 letter currency code"
    }
    if (places !in 0..3) {
        errs["places"] = "Pick 0 to 3 decimal places"
    }
    return errs
}

private fun Core.startClaim0(lossDate: String, cause: String, currency: String, places: Int, home: String): Boolean {
    if (claim != null) return false
    if (claimErrors(lossDate, currency, places).isNotEmpty()) return false
    val t = now()
    val c = Claim(
        id = Core.CLAIM_ID,
        lossDate = lossDate,
        cause = cause,
        currency = currency,
        currencyPlaces = places,
        homeKind = home,
        createdAt = t,
        updatedAt = t,
    )
    val roomMap = Core.DEFAULT_ROOMS.mapIndexed { idx, (rName, rKind) ->
        val rid = newId()
        rid to Room(id = rid, name = rName, kind = rKind, order = idx, createdAt = t, updatedAt = t)
    }.toMap()

    val dirtyKeys = listOf("claim") + roomMap.keys.map { "room/$it" }
    val ok = save({ it.copy(claim = c, rooms = it.rooms + roomMap, tourDone = true) }, *dirtyKeys.toTypedArray())
    if (ok) {
        savePrivate { it.copy(prefs = (it.prefs ?: Prefs(deviceId = env.deviceId)).copy(tourDone = true)) }
        telemetry.log("claim_create", mapOf("cause" to cause, "home_kind" to home))
    }
    return ok
}

private fun Core.updateClaim0(lossDate: String, cause: String, homeKind: String): Boolean {
    val c = claim ?: return false
    val updated = c.copy(lossDate = lossDate, cause = cause, homeKind = homeKind, revision = c.revision + 1, updatedAt = now())
    return save({ it.copy(claim = updated) }, "claim")
}

data class DueDifference(val title: String, val before: String, val after: String)

fun Core.dueChange(newLossDate: String): List<DueDifference> {
    val cl = claim ?: return emptyList()
    return cards.filter { it.kind == "deadline" && it.inUse && it.dateMode == "calendar_days" && it.countsFrom == "loss_date" }
        .map { card ->
            val before = dueFor(DueInput(card.dateMode, cl.lossDate, card.days, null), today()).due ?: "none"
            val after = dueFor(DueInput(card.dateMode, newLossDate, card.days, null), today()).due ?: "none"
            DueDifference(card.title, Format.date(before), Format.date(after))
        }
}

// ---- S3 / S4 Rooms ----

private fun Core.addRoom0(name: String, kind: String = "other"): Room? {
    val clean = name.trim()
    if (clean.isEmpty() || clean.length > 40 || claim == null) return null
    val t = now()
    val nextOrder = (workspace.value.rooms.values.maxOfOrNull { it.order } ?: -1) + 1
    val r = Room(id = newId(), name = clean, kind = kind, order = nextOrder, createdAt = t, updatedAt = t)
    val ok = save({ it.copy(rooms = it.rooms + (r.id to r)) }, "room/${r.id}")
    if (ok) telemetry.log("room_add", mapOf("kind" to kind))
    return if (ok) r else null
}

private fun Core.renameRoom0(roomId: String, newName: String): Boolean {
    val clean = newName.trim()
    if (clean.isEmpty() || clean.length > 40) return false
    val r = workspace.value.room(roomId) ?: return false
    val updated = r.copy(name = clean, revision = r.revision + 1, updatedAt = now())
    return save({ it.copy(rooms = it.rooms + (r.id to updated)) }, "room/${r.id}")
}

private fun Core.deleteRoom0(roomId: String): String? {
    val r = workspace.value.room(roomId) ?: return null
    val itemsInRoom = workspace.value.itemsIn(roomId)
    if (itemsInRoom.isNotEmpty()) {
        val n = itemsInRoom.size
        return "Move or delete its $n ${if (n == 1) "item" else "items"} first"
    }
    save({ it.copy(rooms = it.rooms - roomId) }, "room/$roomId")
    return null
}

private fun Core.moveRoom0(roomId: String, step: Int) {
    val ordered = workspace.value.orderedRooms.toMutableList()
    val idx = ordered.indexOfFirst { it.id == roomId }
    if (idx < 0 || idx + step !in ordered.indices) return
    val targetIdx = idx + step
    val a = ordered[idx]
    val b = ordered[targetIdx]
    val t = now()
    val updatedA = a.copy(order = b.order, revision = a.revision + 1, updatedAt = t)
    val updatedB = b.copy(order = a.order, revision = b.revision + 1, updatedAt = t)
    save({
        it.copy(rooms = it.rooms + mapOf(a.id to updatedA, b.id to updatedB))
    }, "room/${a.id}", "room/${b.id}")
}

// ---- S7 Items ----

fun Core.makeItem(
    roomId: String,
    name: String = "",
    qty: Long = 1L,
    category: String = "other",
    source: String = "typed",
    madeBy: String = "manual",
    confirmed: Boolean = true,
    ageYears: Int? = null,
    photoIds: List<String> = emptyList(),
    originalWords: String = "",
): Item {
    val t = now()
    return Item(
        id = newId(),
        roomId = roomId,
        name = name,
        qty = qty,
        category = category,
        ageYears = ageYears,
        source = source,
        madeBy = madeBy,
        confirmed = confirmed,
        photoIds = photoIds,
        originalWords = originalWords,
        createdAt = t,
        updatedAt = t,
    )
}

fun Core.itemErrors(i: Item, priceText: String? = null): Map<String, String> {
    val errs = mutableMapOf<String, String>()
    val n = i.name.trim()
    if (n.isEmpty()) errs["name"] = "Add a name"
    else if (n.length > 80) errs["name"] = "The name is up to 80 letters"
    if (i.qty !in 1L..999L) errs["qty"] = "Quantity is 1 to 999"
    if (i.confirmed && i.damageState == null) errs["state"] = "Pick what happened"
    if (i.ageYears != null && i.ageYears !in 0..99) errs["age"] = "Age is 0 to 99 years"
    if (i.damageNote.length > 200) errs["note"] = "The note is up to 200 letters"
    if (!priceText.isNullOrBlank()) {
        when (val res = parseMoney(priceText, currencyPlaces)) {
            is MoneyResult.Fail -> {
                errs["price"] = when (res.reason) {
                    "cap" -> "Price is up to ${money(99_999_999L)}"
                    "decimals" -> "Use up to $currencyPlaces decimal places"
                    else -> "Price is more than 0"
                }
            }
            is MoneyResult.Ok -> Unit
        }
    }
    return errs
}

fun Core.saveItem(item: Item): Boolean {
    if (itemErrors(item).isNotEmpty()) return false
    val existing = workspace.value.item(item.id)
    val t = now()
    val updated = item.copy(
        name = item.name.trim(),
        revision = if (existing == null) 1 else existing.revision + 1,
        updatedAt = t,
    )
    return save({ it.copy(items = it.items + (updated.id to updated)) }, "item/${updated.id}")
}

private fun Core.deleteItem0(item: Item): Boolean {
    val existed = workspace.value.item(item.id) != null
    val affectedCards = cards.filter { item.id in it.itemIds }.map { c ->
        c.copy(itemIds = c.itemIds - item.id, revision = c.revision + 1, updatedAt = now())
    }.associateBy { it.id }

    val dirtyKeys = listOf("item/${item.id}") + affectedCards.keys.map { "rule_card/$it" }
    return save({
        it.copy(
            items = it.items - item.id,
            ruleCards = it.ruleCards + affectedCards,
        )
    }, *dirtyKeys.toTypedArray()).also { ok -> if (ok && existed) telemetry.log("item_delete", mapOf("made_by" to item.madeBy)) }
}

fun Core.setTypedPrice(item: Item, minor: Long): Item = item.copy(
    unitPriceMinor = minor,
    priceState = "confirmed",
    priceOrigin = "typed",
    priceChecked = true,
    estLowMinor = null,
    estHighMinor = null,
)

fun Core.acceptEstimate(item: Item): Item {
    val lo = item.estLowMinor ?: return item
    val hi = item.estHighMinor ?: return item
    return item.copy(
        unitPriceMinor = mid(lo, hi),
        priceState = "confirmed",
        priceChecked = false,
    )
}

fun Core.markChecked(item: Item): Item {
    return if (item.priceState == "confirmed") item.copy(priceChecked = true) else item
}

// ---- S5 Photos ----

private fun Core.addPhoto0(
    bytes: ByteArray,
    roomId: String,
    mime: String = "image/jpeg",
    width: Int = 640,
    height: Int = 480,
): PhotoRec {
    val id = newId()
    val t = now()
    val md = java.security.MessageDigest.getInstance("SHA-256")
    val sha = md.digest(bytes).joinToString("") { "%02x".format(it) }
    val p = PhotoRec(
        id = id,
        roomId = roomId,
        originalFile = "",
        originalMime = mime,
        originalBytes = bytes.size.toLong(),
        originalSha256 = sha,
        file = "",
        thumbFile = "",
        width = width,
        height = height,
        takenAt = t,
        sharedCrop = false,
    ).schemaNamed()
    env.store.putFile(p.originalFile, bytes)
    env.store.putFile(p.file, bytes)
    thumbOf(bytes)?.let { env.store.putFile(p.thumbFile, it) }
    save({ it.copy(photos = it.photos + (id to p)) }, "photo/$id")
    return p
}

/** S24 Delete photo, as web: every link to it goes, then its files and its record. */
private fun Core.deletePhoto0(photoId: String): Boolean {
    val p = workspace.value.photos[photoId] ?: return false
    val t = now()
    val unlinked = workspace.value.items.values.filter { photoId in it.photoIds }
        .associate { it.id to it.copy(photoIds = it.photoIds - photoId, updatedAt = t) }
    val ok = save({ it.copy(items = it.items + unlinked, photos = it.photos - photoId) }, "photo/$photoId", *unlinked.keys.map { "item/$it" }.toTypedArray())
    if (ok) listOf(p.originalFile, p.file, p.thumbFile).distinct().forEach { env.store.deleteFile(it) }
    return ok
}

/** S24 "Add it here", as web addMissingOriginal: only a file whose hash matches the missing original is taken. */
fun Core.addMissingOriginal(p: PhotoRec, bytes: ByteArray): Boolean {
    val sha = java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    if (sha != p.originalSha256) return false
    env.store.putFile(p.originalFile, bytes)
    if (p.file != p.originalFile) env.store.putFile(p.file, bytes)
    thumbOf(bytes)?.let { env.store.putFile(p.thumbFile, it) }
    return true
}

/** The same thumbnail as web (web/src/data/photos.ts): longest side 240 px, JPEG quality 75. Null when the bytes do not decode. */
fun thumbOf(bytes: ByteArray, side: Int = 240): ByteArray? = runCatching {
    val src = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
    val k = side.toFloat() / maxOf(src.width, src.height)
    val bm = if (k < 1f) android.graphics.Bitmap.createScaledBitmap(src, maxOf(1, (src.width * k).toInt()), maxOf(1, (src.height * k).toInt()), true) else src
    java.io.ByteArrayOutputStream().also { bm.compress(android.graphics.Bitmap.CompressFormat.JPEG, 75, it) }.toByteArray()
}.getOrNull()

fun Core.addProposals(
    rows: List<LineRow>,
    roomId: String,
    source: String,
    madeBy: String,
    photoIds: List<String> = emptyList(),
    originalWords: String = "",
): List<Item> {
    if (rows.isEmpty()) return emptyList()
    val t = now()
    val newItems = rows.map { r ->
        Item(
            id = newId(),
            roomId = roomId,
            name = r.name.take(80),
            qty = r.qty,
            category = r.cat,
            ageYears = r.age_years,
            source = source,
            madeBy = madeBy,
            confirmed = false,
            photoIds = photoIds,
            originalWords = originalWords,
            priceOrigin = "none",
            createdAt = t,
            updatedAt = t,
        )
    }
    save({ it.copy(items = it.items + newItems.associateBy { i -> i.id }) })
    return newItems
}

private fun Core.keep0(ids: List<String>, damageState: String? = null): Boolean {
    val t = now()
    val updated = ids.mapNotNull { id ->
        val item = workspace.value.item(id) ?: return@mapNotNull null
        item.copy(
            confirmed = true,
            damageState = damageState ?: item.damageState,
            revision = item.revision + 1,
            updatedAt = t,
        )
    }.associateBy { it.id }

    val dirty = updated.keys.map { "item/$it" }
    val ok = save({ it.copy(items = it.items + updated) }, *dirty.toTypedArray())
    if (ok) updated.values.forEach { telemetry.log("item_keep", mapOf("made_by" to it.madeBy)) }
    return ok
}

private fun Core.drop0(ids: List<String>): Boolean {
    val toRemove = ids.toSet()
    val dirty = toRemove.map { "item/$it" }
    val gone = toRemove.mapNotNull { workspace.value.item(it) }
    val ok = save({ it.copy(items = it.items.filterKeys { k -> k !in toRemove }) }, *dirty.toTypedArray())
    if (ok) gone.forEach { telemetry.log("item_drop", mapOf("made_by" to it.madeBy)) }
    return ok
}

// ---- S8 Doubles ----

fun Core.mergeDoubles(a: Item, b: Item) {
    fun toMergeRow(i: Item) = MergeRow(
        id = i.id,
        created_at = i.createdAt,
        qty = i.qty,
        photo_ids = i.photoIds,
        price_state = i.priceState,
        unit_price_minor = i.unitPriceMinor,
        est_low_minor = i.estLowMinor,
        est_high_minor = i.estHighMinor,
        price_origin = i.priceOrigin,
        price_checked = i.priceChecked,
        age_years = i.ageYears,
        condition = i.condition,
        brand_model = i.brandModel,
        damage_note = i.damageNote,
    )

    val res = mergeRows(toMergeRow(a), toMergeRow(b))
    val keptItem = if (res.keep.id == a.id) a else b
    val deletedItem = if (res.deleteId == a.id) a else b
    val t = now()
    val updatedKept = keptItem.copy(
        qty = res.keep.qty,
        photoIds = res.keep.photo_ids,
        priceState = res.keep.price_state,
        unitPriceMinor = res.keep.unit_price_minor,
        estLowMinor = res.keep.est_low_minor,
        estHighMinor = res.keep.est_high_minor,
        priceOrigin = res.keep.price_origin,
        priceChecked = res.keep.price_checked,
        ageYears = res.keep.age_years,
        condition = res.keep.condition,
        brandModel = res.keep.brand_model,
        damageNote = res.keep.damage_note,
        revision = keptItem.revision + 1,
        updatedAt = t,
    )

    lastMerge = Core.MergeUndo(keep = keptItem, deleted = deletedItem, expiresMs = env.clock.nowMs() + 10_000L)
    save({
        it.copy(
            items = (it.items - deletedItem.id) + (updatedKept.id to updatedKept),
        )
    }, "item/${updatedKept.id}", "item/${deletedItem.id}")
}

fun Core.undoMerge() {
    val m = lastMerge ?: return
    if (env.clock.nowMs() > m.expiresMs) {
        lastMerge = null
        return
    }
    save({
        it.copy(items = it.items + mapOf(m.keep.id to m.keep, m.deleted.id to m.deleted))
    }, "item/${m.keep.id}", "item/${m.deleted.id}")
    lastMerge = null
}

fun Core.keepBoth(a: Item, b: Item) {
    val t = now()
    val upA = a.copy(notDoubleOf = (a.notDoubleOf + b.id).distinct(), revision = a.revision + 1, updatedAt = t)
    val upB = b.copy(notDoubleOf = (b.notDoubleOf + a.id).distinct(), revision = b.revision + 1, updatedAt = t)
    save({ it.copy(items = it.items + mapOf(upA.id to upA, upB.id to upB)) }, "item/${upA.id}", "item/${upB.id}")
}

// ---- S11 / S14 Policy & Rules ----

fun Core.saveRuleCard(card: RuleCard): Boolean {
    val existing = workspace.value.card(card.id)
    val t = now()
    val updated = card.copy(
        revision = if (existing == null) 1 else existing.revision + 1,
        updatedAt = t,
    )
    return save({ it.copy(ruleCards = it.ruleCards + (updated.id to updated)) }, "rule_card/${updated.id}")
}

private fun Core.useRule0(card: RuleCard): Boolean {
    return saveRuleCard(card.copy(inUse = true, scopeConfirmed = true))
}

private fun Core.notMine0(card: RuleCard): Boolean {
    return saveRuleCard(card.copy(inUse = false))
}

fun Core.deleteCard(card: RuleCard): Boolean {
    return save({ it.copy(ruleCards = it.ruleCards - card.id) }, "rule_card/${card.id}")
}

// ---- S12 Personal Page ----

fun Core.savePage(p: PersonalPage): Boolean {
    val t = now()
    val updated = p.copy(updatedAt = t)
    return savePrivate { it.copy(page = updated) }
}

// ---- S16 Letter ----

fun Core.saveLetter(body: String, asks: List<String>, origin: String = "builtin", model: String? = null, edited: Boolean = false): Boolean {
    val t = now()
    val l = LetterRec(
        body = body,
        asks = asks,
        origin = origin,
        model = model,
        edited = edited,
        updatedAt = t,
    )
    return savePrivate { it.copy(letter = l) }
}

fun Core.slotValues(): Map<String, String> {
    val cl = claim
    val t = totals
    return buildMap {
        put("LOSS_DATE", cl?.lossDate?.let { Format.date(it) } ?: "")
        put("ITEM_COUNT", t.items.toString())
        put("ROOM_COUNT", rooms.size.toString())
        put("TOTAL_CONFIRMED", money(t.documented))
        put("TOTAL_ESTIMATED", if (t.estimates > 0) money(t.estimated) else "")
        put("POLICY_NUMBER", page?.policyNumber ?: "")
        put("PROOF_DUE_DATE", nextDue?.let { Format.date(it.result.due ?: "") } ?: "")
    }
}

// ---- S18 Offer Check ----

val Core.offerCheckSummary: OfferSummaryResult
    get() = offerSummary(workspace.value.items.values.map { it.toOfferItem() })

// ---- Consent & Settings ----

fun Core.setTourDone(done: Boolean) {
    save({ it.copy(tourDone = done) })
    savePrivate { it.copy(prefs = (it.prefs ?: Prefs(deviceId = env.deviceId)).copy(tourDone = done)) }
}

fun Core.savePaper(paper: String) {
    savePrivate { it.copy(prefs = (it.prefs ?: Prefs(deviceId = env.deviceId)).copy(paper = paper)) }
}

fun Core.merge(a: Item, b: Item) = mergeDoubles(a, b)

private fun Core.setSync0(on: Boolean) {
    telemetry.log("sync_switch", mapOf("on" to if (on) "1" else "0"))
    savePrivate { it.copy(consent = (it.consent ?: Consent(updatedAt = now())).copy(syncOn = on, updatedAt = now())) }
    if (on) {
        env.scope.launch { syncNow() }
    }
}

fun Core.setCloudHelp(on: Boolean) {
    telemetry.log("cloud_switch", mapOf("on" to if (on) "1" else "0"))
    // Off takes back every Send for queued work, and work not yet sent is cancelled (16.A2): a later yes revives none.
    if (!on) env.scope.launch { for (j in env.jobStore.all()) if (j.status == JobStatus.WAITING || j.status == JobStatus.WAITING_QUOTA) env.jobStore.remove(j.id) }
    savePrivate { it.copy(consent = (it.consent ?: Consent(updatedAt = now())).copy(cloudHelpOn = on, fileGrants = if (on) it.consent?.fileGrants.orEmpty() else emptyList(), updatedAt = now())) }
}

fun Core.answerEligibility(adult: Boolean, country: String?) {
    savePrivate {
        it.copy(
            consent = (it.consent ?: Consent(updatedAt = now())).copy(
                adult = if (adult) "yes" else "no",
                currentCountry = country,
                updatedAt = now(),
            ),
        )
    }
}

/** As web: the walkthrough loads only while the list is empty; it replaces the claim and the rooms that are there. */
private fun Core.loadWalkthrough0(): Boolean {
    telemetry.log("walkthrough_load_start")
    if (workspace.value.items.isNotEmpty()) return false
    val oldRooms = workspace.value.rooms.keys
    return runCatching {
        val text = Shared.text("fixtures/walkthrough/claim.json")
        val root = Json.parseToJsonElement(text).jsonObject
        val claimJson = root.getValue("claim")
        val roomsArray = root.getValue("rooms").jsonArray
        val itemsArray = root.getValue("items").jsonArray

        // As web walkthroughRecords (bb51f54): over a record already made at the same id, keep its created_at and step
        // its revision, or the rules refuse the update and the sync holds it for good.
        val ws = workspace.value
        val c = StoreJson.decodeFromJsonElement(Claim.serializer(), claimJson).let { f ->
            ws.claim?.takeIf { it.id == f.id }?.let { old -> f.copy(createdAt = old.createdAt, revision = old.revision + 1) } ?: f
        }
        val rMap = roomsArray.map { StoreJson.decodeFromJsonElement(Room.serializer(), it) }
            .map { f -> ws.rooms[f.id]?.let { old -> f.copy(createdAt = old.createdAt, revision = old.revision + 1) } ?: f }
            .associateBy { it.id }
        val iMap = itemsArray.map { StoreJson.decodeFromJsonElement(Item.serializer(), it) }.associateBy { it.id }

        val dirty = listOf("claim") + (oldRooms + rMap.keys).map { "room/$it" } + iMap.keys.map { "item/$it" }
        save({ it.copy(claim = c, rooms = rMap, items = iMap, tourDone = true) }, *dirty.toTypedArray())
    }.getOrDefault(false).also { ok -> if (ok) telemetry.log("walkthrough_load_end", mapOf("ok" to "1")) }
}

fun Core.card(cardId: String): RuleCard? = workspace.value.card(cardId)

fun Core.builtinRoomReminders(roomKind: String): List<com.midknightltd.highwaterlist.logic.BuiltinReminder> {
    return when (roomKind.lowercase().trim().replace(" ", "_")) {
        "living_room" -> listOf(
            com.midknightltd.highwaterlist.logic.BuiltinReminder("curtains", "bedding_linens"),
            com.midknightltd.highwaterlist.logic.BuiltinReminder("rugs", "furniture"),
            com.midknightltd.highwaterlist.logic.BuiltinReminder("lamps", "furniture"),
            com.midknightltd.highwaterlist.logic.BuiltinReminder("cushions", "bedding_linens"),
            com.midknightltd.highwaterlist.logic.BuiltinReminder("remote controls", "electronics"),
            com.midknightltd.highwaterlist.logic.BuiltinReminder("game console", "electronics"),
            com.midknightltd.highwaterlist.logic.BuiltinReminder("speakers", "electronics"),
            com.midknightltd.highwaterlist.logic.BuiltinReminder("books", "books_media_software"),
            com.midknightltd.highwaterlist.logic.BuiltinReminder("picture frames", "art_antiques"),
            com.midknightltd.highwaterlist.logic.BuiltinReminder("fans", "appliances"),
        )
        "kitchen" -> listOf(
            com.midknightltd.highwaterlist.logic.BuiltinReminder("pots and pans", "kitchenware"),
            com.midknightltd.highwaterlist.logic.BuiltinReminder("dishes", "kitchenware"),
            com.midknightltd.highwaterlist.logic.BuiltinReminder("cutlery", "kitchenware"),
            com.midknightltd.highwaterlist.logic.BuiltinReminder("toaster", "appliances"),
            com.midknightltd.highwaterlist.logic.BuiltinReminder("coffee maker", "appliances"),
            com.midknightltd.highwaterlist.logic.BuiltinReminder("blender", "appliances"),
            com.midknightltd.highwaterlist.logic.BuiltinReminder("microwave", "appliances"),
            com.midknightltd.highwaterlist.logic.BuiltinReminder("spices", "groceries"),
            com.midknightltd.highwaterlist.logic.BuiltinReminder("dishtowels", "bedding_linens"),
            com.midknightltd.highwaterlist.logic.BuiltinReminder("cutting board", "kitchenware"),
        )
        "bedroom" -> listOf(
            com.midknightltd.highwaterlist.logic.BuiltinReminder("mattress", "bedding_linens"),
            com.midknightltd.highwaterlist.logic.BuiltinReminder("sheets", "bedding_linens"),
            com.midknightltd.highwaterlist.logic.BuiltinReminder("pillows", "bedding_linens"),
            com.midknightltd.highwaterlist.logic.BuiltinReminder("blankets", "bedding_linens"),
            com.midknightltd.highwaterlist.logic.BuiltinReminder("clothes", "clothing_shoes_accessories"),
            com.midknightltd.highwaterlist.logic.BuiltinReminder("shoes", "clothing_shoes_accessories"),
            com.midknightltd.highwaterlist.logic.BuiltinReminder("dresser", "furniture"),
            com.midknightltd.highwaterlist.logic.BuiltinReminder("nightstand", "furniture"),
            com.midknightltd.highwaterlist.logic.BuiltinReminder("alarm clock", "electronics"),
            com.midknightltd.highwaterlist.logic.BuiltinReminder("hangers", "storage_organization"),
        )
        "bathroom" -> listOf(
            com.midknightltd.highwaterlist.logic.BuiltinReminder("towels", "bedding_linens"),
            com.midknightltd.highwaterlist.logic.BuiltinReminder("bath mat", "bedding_linens"),
            com.midknightltd.highwaterlist.logic.BuiltinReminder("hair dryer", "appliances"),
            com.midknightltd.highwaterlist.logic.BuiltinReminder("toiletries", "personal_care"),
            com.midknightltd.highwaterlist.logic.BuiltinReminder("shower curtain", "bedding_linens"),
            com.midknightltd.highwaterlist.logic.BuiltinReminder("scale", "appliances"),
            com.midknightltd.highwaterlist.logic.BuiltinReminder("mirror", "furniture"),
            com.midknightltd.highwaterlist.logic.BuiltinReminder("hamper", "storage_organization"),
        )
        "garage" -> listOf(
            com.midknightltd.highwaterlist.logic.BuiltinReminder("lawn mower", "outdoor_tools"),
            com.midknightltd.highwaterlist.logic.BuiltinReminder("garden hose", "outdoor_tools"),
            com.midknightltd.highwaterlist.logic.BuiltinReminder("rake", "outdoor_tools"),
            com.midknightltd.highwaterlist.logic.BuiltinReminder("shovel", "outdoor_tools"),
            com.midknightltd.highwaterlist.logic.BuiltinReminder("tool box", "tools"),
            com.midknightltd.highwaterlist.logic.BuiltinReminder("power drill", "tools"),
            com.midknightltd.highwaterlist.logic.BuiltinReminder("ladder", "tools"),
            com.midknightltd.highwaterlist.logic.BuiltinReminder("extension cords", "tools"),
            com.midknightltd.highwaterlist.logic.BuiltinReminder("workbench", "furniture"),
            com.midknightltd.highwaterlist.logic.BuiltinReminder("storage bins", "storage_organization"),
        )
        else -> listOf(
            com.midknightltd.highwaterlist.logic.BuiltinReminder("storage boxes", "storage_organization"),
            com.midknightltd.highwaterlist.logic.BuiltinReminder("vacuum cleaner", "appliances"),
            com.midknightltd.highwaterlist.logic.BuiltinReminder("iron", "appliances"),
            com.midknightltd.highwaterlist.logic.BuiltinReminder("ironing board", "furniture"),
            com.midknightltd.highwaterlist.logic.BuiltinReminder("luggage", "luggage_bags"),
            com.midknightltd.highwaterlist.logic.BuiltinReminder("flashlights", "tools"),
            com.midknightltd.highwaterlist.logic.BuiltinReminder("batteries", "tools"),
            com.midknightltd.highwaterlist.logic.BuiltinReminder("board games", "toys_games"),
            com.midknightltd.highwaterlist.logic.BuiltinReminder("umbrella", "clothing_shoes_accessories"),
        )
    }
}

fun Core.roomPills(roomId: String): List<com.midknightltd.highwaterlist.logic.Pill> {
    val r = workspace.value.room(roomId) ?: return emptyList()
    val onList = workspace.value.itemsIn(roomId).map { it.name }
    val builtin = builtinRoomReminders(r.kind)
    return com.midknightltd.highwaterlist.logic.builtinPills(
        onList = onList,
        shown = emptyList(),
        builtin = builtin,
    )
}

fun Core.unconfirmedPriceItems(roomId: String? = null): List<Item> {
    val all = workspace.value.confirmedItems
    val filtered = if (roomId != null) all.filter { it.roomId == roomId } else all
    return filtered.filter { it.priceState != "confirmed" || !it.priceChecked }
}

fun Core.builtinLetterBody(asks: List<String>): String {
    val template = runCatching { Shared.text("tables/letter_builtin.txt") }.getOrNull()
        ?: "I am writing about the loss at my home on {{LOSS_DATE}}.\n\nThe list has {{ITEM_COUNT}} items from {{ROOM_COUNT}} rooms. The replacement cost of the items I have priced so far is {{TOTAL_CONFIRMED}}.[estimates: A further {{TOTAL_ESTIMATED}} is estimated, and I will confirm those prices as I can.]\n\n[advance: Please tell me how to receive an advance payment on my contents claim. ][adjuster_visit: Please let me know when an adjuster can visit. ][more_time: Because of the conditions here, I ask for more time to finish my list and my proof of loss.]\n\nPlease confirm that you received this letter and the list, and tell me if you need anything else from me."
    return com.midknightltd.highwaterlist.logic.builtinBody(
        template = template,
        estimates = totals.estimates > 0,
        asks = asks,
    )
}

/**
 * Delete my data (16.A4). With [cloud] (signed in with sync on), the same steps in the same order as web
 * (app/account.ts deleteData): the deletion marker once, each claim's items, rooms, cards and jobs, read again from the server until none are
 * left, then the claim, a read that no claim is left, the sign in, and only then the phone copy. False when a step
 * fails or there is no signal: the sign in and the phone copy stay, and Try again runs it again from the top (every
 * step can run twice). Without [cloud] only the phone copy goes.
 */
suspend fun Core.deleteMyData(cloud: Boolean): Boolean {
    telemetry.log("delete_data_start")
    if (cloud) {
        val acc = env.account
        if (!online) return false
        val uid = (acc.ensure(true) as? SignInState.SignedIn)?.uid ?: return false
        val claims = "users/$uid/claims"
        // The marker first, once: after it the rules refuse every record write from any device (16.A4).
        // A refused marker gets a fresh session and one more try (18 Nov emulator: refused for the rest of the app run).
        val marker = "users/$uid/deletion/marker"
        if (!acc.markDeletion(marker)) {
            acc.refreshSession()
            if (!acc.markDeletion(marker)) return false
        }
        for (claim in acc.listIds(claims) ?: return false) {
            for (sub in listOf("items", "rooms", "cards", "jobs")) {
                while (true) {
                    val ids = acc.listIds("$claims/$claim/$sub") ?: return false
                    if (ids.isEmpty()) break
                    for (id in ids) if (!acc.delete("$claims/$claim/$sub/$id")) return false
                }
            }
            if (!acc.delete("$claims/$claim")) return false
        }
        if (acc.listIds(claims)?.isEmpty() != true) return false
        if (!acc.deleteUser()) return false
    }
    // The kit's stores on this device: the queue's jobs (they hold the exact text that would go up), the ledger file,
    // every key value pref (the device id among them) and Firestore's offline cache. Every step runs even when one
    // fails; the app's own files go either way, and a failed step makes the delete report false.
    val kitDone = runCatching {
        com.midknightltd.hybridkit.core.deleteDeviceData(stores = listOf(env.prefs), ledger = env.ledgerStore, queue = queue, cache = env.localCache)
    }.isSuccess
    deleteAllData()
    // Shared copies the app made (PDFs, saved copies, exported photos, the last camera shot).
    env.shareDir?.let { dir -> listOf("export", "camera").forEach { File(dir, it).deleteRecursively() } }
    return kitDone
}

fun Core.deleteAllData() {
    env.store.clear()
    // As web: the event is logged, then the kept events go with everything else (web reloads the page).
    telemetry.log("delete_data_end", mapOf("ok" to "1"))
    telemetry.clear()
    lastMerge = null
    save({ Workspace() })
    savePrivate { PrivateData() }
}


// ---- Spec A 16.A9: every action logs <name>_start, then exactly one <name>_end with its result ----

/** Logs base_start with [params], runs [block], then base_end with the same params and result (success, failed,
 *  cancelled, blocked). A throw logs failed and goes on. */
internal inline fun <T> Core.logged(base: String, params: Map<String, Any> = emptyMap(), result: (T) -> String, block: () -> T): T {
    telemetry.log("${base}_start", params)
    val out = try { block() } catch (e: Throwable) { telemetry.log("${base}_end", params + ("result" to "failed")); throw e }
    telemetry.log("${base}_end", params + ("result" to result(out)))
    return out
}

private fun ok(b: Boolean) = if (b) "success" else "failed"

fun Core.startClaim(lossDate: String, cause: String, currency: String, places: Int, home: String): Boolean =
    logged("claim_create", result = ::ok) { startClaim0(lossDate, cause, currency, places, home) }

fun Core.updateClaim(lossDate: String, cause: String, homeKind: String): Boolean =
    logged("claim_edit", result = ::ok) { updateClaim0(lossDate, cause, homeKind) }

fun Core.addRoom(name: String, kind: String = "other"): Room? =
    logged("room_change", mapOf("action" to "add"), { r: Room? -> ok(r != null) }) { addRoom0(name, kind) }

fun Core.renameRoom(roomId: String, newName: String): Boolean =
    logged("room_change", mapOf("action" to "rename"), ::ok) { renameRoom0(roomId, newName) }

/** Null when the room is gone; a refusal line when it still holds items (blocked). */
fun Core.deleteRoom(roomId: String): String? =
    logged("room_change", mapOf("action" to "delete"), { why: String? -> if (why == null) "success" else "blocked" }) { deleteRoom0(roomId) }

fun Core.moveRoom(roomId: String, step: Int) =
    logged("room_change", mapOf("action" to "move"), { _: Unit -> "success" }) { moveRoom0(roomId, step) }

private inline fun Core.itemAct(action: String, made: List<String>, ok: () -> Boolean): Boolean {
    made.forEach { telemetry.log("item_change_start", mapOf("action" to action, "made_by" to it)) }
    val done = try { ok() } catch (e: Throwable) {
        made.forEach { telemetry.log("item_change_end", mapOf("action" to action, "made_by" to it, "result" to "failed")) }; throw e
    }
    made.forEach { telemetry.log("item_change_end", mapOf("action" to action, "made_by" to it, "result" to ok(done))) }
    return done
}

private fun Core.madeBy(ids: Collection<String>) = ids.mapNotNull { workspace.value.item(it)?.madeBy }

fun Core.keep(ids: List<String>, damageState: String? = null): Boolean = itemAct("keep", madeBy(ids)) { keep0(ids, damageState) }

fun Core.drop(ids: List<String>): Boolean = itemAct("drop", madeBy(ids.toSet())) { drop0(ids) }

fun Core.deleteItem(item: Item): Boolean = itemAct("delete", listOf(item.madeBy)) { deleteItem0(item) }

/** S7 Save: a new row is "manual", an old row is "edit" (as item_edit). */
fun Core.saveItemLogged(item: Item, isNew: Boolean): Boolean =
    itemAct(if (isNew) "manual" else "edit", listOf(if (isNew) "manual" else item.madeBy)) { saveItem(item) }

fun Core.addPhoto(bytes: ByteArray, roomId: String, mime: String = "image/jpeg", width: Int = 640, height: Int = 480): PhotoRec =
    logged("photo_action", mapOf("action" to "attach"), { p: PhotoRec -> ok(workspace.value.photos.containsKey(p.id)) }) { addPhoto0(bytes, roomId, mime, width, height) }

fun Core.deletePhoto(photoId: String): Boolean =
    logged("photo_action", mapOf("action" to "remove"), ::ok) { deletePhoto0(photoId) }

fun Core.useRule(card: RuleCard): Boolean =
    logged("rule_change", mapOf("action" to "activate", "kind" to card.kind), ::ok) { useRule0(card) }

fun Core.notMine(card: RuleCard): Boolean =
    logged("rule_change", mapOf("action" to "deactivate", "kind" to card.kind), ::ok) { notMine0(card) }

fun Core.setSync(on: Boolean) =
    logged("sync_change", mapOf("on" to if (on) "1" else "0"), { _: Unit -> "success" }) { setSync0(on) }

fun Core.loadWalkthrough(): Boolean = logged("walkthrough", result = ::ok) { loadWalkthrough0() }
