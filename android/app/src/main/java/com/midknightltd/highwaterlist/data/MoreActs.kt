package com.midknightltd.highwaterlist.data

import com.midknightltd.highwaterlist.logic.Shared
import com.midknightltd.hybridkit.base.SignInState
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** S19 account words, as web: "google" when linked, "anonymous" when signed in with no name, else "none". */
fun Core.accountKind(): String = when (val s = env.account.state.value) {
    is SignInState.SignedIn -> if (s.linkedEmail != null) "google" else "anonymous"
    else -> "none"
}

/** Changes made here that the account does not have yet (web pendingCount). */
fun Core.pendingChanges(): Int = workspace.value.unsynced.size

/** S19 Sign out, as web: the account signs out; the list stays on this device. */
suspend fun Core.signOutAccount() {
    telemetry.log("sign_out_start")
    env.account.signOut()
    telemetry.log("sign_out_end", mapOf("ok" to "1"))
}

/** S19 "Ask before each text send": every per feature yes is taken back. */
fun Core.askAgain() {
    savePrivate { it.copy(consent = (it.consent ?: Consent(updatedAt = now())).copy(textFeatures = emptyList(), updatedAt = now())) }
}

/** The copy's file name, as web: highwater-list-copy-<today>.json. */
fun Core.copyName(): String = "highwater-list-copy-${today()}.json"

private val CopyJson = Json { prettyPrint = true; prettyPrintIndent = "  "; encodeDefaults = true; explicitNulls = true }

/**
 * S19 "Save a copy" (16.A8), as web exportCopy: a local file with the records and the private fields. Photos stay here.
 * Logs save_copy_end.
 */
fun Core.copyArchive(): ByteArray = logged("archive", mapOf("action" to "save"), { _: ByteArray -> "success" }) { copyArchive0() }

private fun Core.copyArchive0(): ByteArray {
    telemetry.log("save_copy_start")
    val ws = workspace.value
    val p = privateData.value
    val c = consent
    val o = buildJsonObject {
        put("format", "highwater-list-copy")
        put("version", 1)
        put("app_version", Shared.json("tables/app.json")["version"]?.jsonPrimitive?.content ?: "0")
        put("made_on", today())
        put("claim", ws.claim?.let { StoreJson.encodeToJsonElement(Claim.serializer(), it) } ?: JsonNull)
        put("rooms", StoreJson.encodeToJsonElement(ListSerializer(Room.serializer()), ws.rooms.values.sortedBy { it.order }))
        put("items", StoreJson.encodeToJsonElement(ListSerializer(Item.serializer()), ws.items.values.toList()))
        put("cards", StoreJson.encodeToJsonElement(ListSerializer(RuleCard.serializer()), ws.ruleCards.values.toList()))
        put("personal", p.page?.let { StoreJson.encodeToJsonElement(PersonalPage.serializer(), it) } ?: JsonNull)
        put("consent", buildJsonObject {
            put("adult", c.adult)
            put("current_country", c.currentCountry?.let { JsonPrimitive(it) } ?: JsonNull)
        })
    }
    telemetry.log("save_copy_end", mapOf("ok" to "1"))
    return CopyJson.encodeToString(kotlinx.serialization.json.JsonObject.serializer(), o).toByteArray()
}

/** Web proofDue: the earliest proof of loss due date of the cards in use, for this loss date. Null when none. */
fun Core.proofDueOn(lossDate: String): String? = cards
    .filter { it.kind == "deadline" && it.inUse && it.deadlineTask == "proof_of_loss" }
    .mapNotNull { c ->
        com.midknightltd.highwaterlist.logic.dueFor(
            com.midknightltd.highwaterlist.logic.DueInput(c.dateMode, com.midknightltd.highwaterlist.logic.startFor(c.countsFrom, c.startDate, lossDate), c.days, c.exactDueDate),
            today(),
        ).due
    }
    .minOrNull()

/** What the S19 account card shows after Link Google. */
sealed interface LinkView {
    data object Linked : LinkView
    /** That Google account already has its own list: [theirs] items there, the person picks. */
    data class Clash(val handle: Any, val theirs: Int) : LinkView
    data object Cancelled : LinkView
    data object Failed : LinkView
}

private val claimPath get() = "claims/${Core.CLAIM_ID}"

/** S19 Link Google, as web linkGoogle. [idToken] is null when the person closed the Google picker. */
suspend fun Core.linkGoogle(idToken: String?): LinkView {
    telemetry.log("link_start", mapOf("provider" to "google"))
    if (idToken == null) return LinkView.Cancelled
    if (env.account.state.value !is SignInState.SignedIn) env.account.ensure(online)
    return when (val r = env.account.linkGoogle(idToken)) {
        LinkOut.Linked -> LinkView.Linked.also { telemetry.log("link_end", mapOf("provider" to "google", "ok" to "1", "choice" to "this")) }
        is LinkOut.InUse -> env.account.peekItems(r.handle, claimPath)?.let { LinkView.Clash(r.handle, it) } ?: LinkView.Failed
        LinkOut.Cancelled -> LinkView.Cancelled
        LinkOut.Failed -> LinkView.Failed
    }
}

/** "Keep this list": this device stays as it is, on its own sign in. */
fun Core.keepThisList() {
    telemetry.log("link_end", mapOf("provider" to "google", "ok" to "0", "choice" to "this"))
}

/**
 * "Use my account", as web useAccountList: switch to the other sign in and load its list from the cloud. The list
 * that was on this device is kept as a file (archive/), not deleted. False when the switch or the read fails.
 */
suspend fun Core.useAccountList(handle: Any): Boolean {
    if (!env.account.useAccount(handle)) return false
    val uid = (env.account.state.value as? SignInState.SignedIn)?.uid ?: return false
    val tree = env.account.readTree("users/$uid/$claimPath") ?: return false
    val old = workspace.value
    if (old.claim != null) env.store.putFile("archive/list-${env.clock.nowMs()}.json", StoreJson.encodeToString(Workspace.serializer(), old).toByteArray())
    fun <T> dec(s: kotlinx.serialization.KSerializer<T>, o: kotlinx.serialization.json.JsonObject) = runCatching { StoreJson.decodeFromJsonElement(s, o) }.getOrNull()
    val next = Workspace(
        claim = tree.claim?.let { dec(Claim.serializer(), it) },
        rooms = tree.rooms.mapNotNull { dec(Room.serializer(), it) }.associateBy { it.id },
        items = tree.items.mapNotNull { dec(Item.serializer(), it) }.associateBy { it.id },
        ruleCards = tree.cards.mapNotNull { dec(RuleCard.serializer(), it) }.associateBy { it.id },
        photos = old.photos,
        sources = old.sources,
        tourDone = old.tourDone,
    )
    replaceWorkspace(next)
    telemetry.log("link_end", mapOf("provider" to "google", "ok" to "1", "choice" to "account"))
    return true
}
