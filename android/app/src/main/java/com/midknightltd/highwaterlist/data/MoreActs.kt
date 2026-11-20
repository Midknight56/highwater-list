package com.midknightltd.highwaterlist.data

import com.midknightltd.highwaterlist.logic.Shared
import com.midknightltd.hybridkit.base.GoogleToken
import com.midknightltd.hybridkit.base.SignInState
import kotlinx.coroutines.launch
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

/**
 * S19 Sign out. R26: the list, the private data and the cloud jobs of the person signing out wait on this device under
 * their user id (web keeps one store per owner, accounts/<uid>), and the phone starts empty. The next person to sign in
 * sees none of it, and none of it goes up under them. The same person signing in again gets it back ([unparkOwner]).
 */
suspend fun Core.signOutAccount() {
    telemetry.log("sign_out_start")
    (env.account.state.value as? SignInState.SignedIn)?.uid?.let { parkOwner(it) }
    env.account.signOut()
    telemetry.log("sign_out_end", mapOf("ok" to "1"))
}

/** Where a signed out person's data waits: a folder under archive/, never listed as an older list (archiveLists). */
internal fun ownerPark(uid: String) = "archive/owner-${uid.filter { it.isLetterOrDigit() || it == '-' || it == '_' }}"

private val jobRows = ListSerializer(JobRow.serializer())

internal suspend fun Core.parkOwner(uid: String) {
    val base = ownerPark(uid)
    val w = workspace.value
    val p = privateData.value
    val jobs = env.jobStore.all()
    env.store.putFile("$base/workspace.json", StoreJson.encodeToString(Workspace.serializer(), w).toByteArray())
    env.store.putFile("$base/private.json", StoreJson.encodeToString(PrivateData.serializer(), p.copy(prefs = null)).toByteArray())
    env.store.putFile("$base/jobs.json", StoreJson.encodeToString(jobRows, jobs.map { it.toRow() }).toByteArray())
    jobs.forEach { env.jobStore.remove(it.id) }
    replaceWorkspace(Workspace(tourDone = w.tourDone))
    // Prefs (language, text size) belong to the phone; everything else belongs to the person.
    savePrivate { PrivateData(prefs = it.prefs) }
}

/**
 * R26: [uid] signed in and has data waiting on this device: it comes back, before anything is sent. A list made here
 * since then is kept as an older list, so nothing is lost or merged.
 */
internal suspend fun Core.unparkOwner(uid: String) {
    val base = ownerPark(uid)
    val parked = env.store.getFile("$base/workspace.json")
        ?.let { runCatching { StoreJson.decodeFromString(Workspace.serializer(), String(it, Charsets.UTF_8)) }.getOrNull() } ?: return
    val now = workspace.value
    if (now.claim != null || now.unsynced.isNotEmpty())
        env.store.putFile("archive/list-${env.clock.nowMs()}.json", StoreJson.encodeToString(Workspace.serializer(), now).toByteArray())
    replaceWorkspace(parked)
    env.store.getFile("$base/private.json")
        ?.let { runCatching { StoreJson.decodeFromString(PrivateData.serializer(), String(it, Charsets.UTF_8)) }.getOrNull() }
        ?.let { back -> savePrivate { back.copy(prefs = it.prefs) } }
    env.store.getFile("$base/jobs.json")
        ?.let { runCatching { StoreJson.decodeFromString(jobRows, String(it, Charsets.UTF_8)) }.getOrNull() }
        ?.forEach { env.jobStore.put(it.toJob()) }
    listOf("workspace.json", "private.json", "jobs.json").forEach { env.store.deleteFile("$base/$it") }
}

/** S19 "Ask before each text send": every per feature yes is taken back. */
fun Core.askAgain() {
    savePrivate { it.copy(consent = (it.consent ?: Consent(updatedAt = now())).copy(textFeatures = emptyList(), updatedAt = now())) }
}

/** The copy's file name, as web: highwater-list-copy-<today>.json. */
fun Core.copyName(): String = "highwater-list-copy-${today()}.json"

private val CopyJson = Json { prettyPrint = true; prettyPrintIndent = "  "; encodeDefaults = true; explicitNulls = true }

/**
 * S19 "Save a copy" (16.A8), as web exportCopy: a local file with the records, the personal page and the photos (Lists.kt).
 * Logs save_copy_end.
 */
fun Core.copyArchive(): ByteArray = logged("archive", mapOf("action" to "save"), { _: ByteArray -> "success" }) { copyArchive0() }

private fun Core.copyArchive0(): ByteArray {
    telemetry.log("save_copy_start")
    return buildCopy().also { telemetry.log("save_copy_end", mapOf("ok" to "1")) }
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

/** S3 due line, as web proofDue: the earliest proof of loss due date, its words ("in 41 days") and its tone. */
data class ProofDue(val words: String, val tone: String, val due: String)

fun Core.proofDue(): ProofDue? {
    val c = claim ?: return null
    val due = proofDueOn(c.lossDate) ?: return null
    val l = com.midknightltd.highwaterlist.logic.dayNumber(due) - com.midknightltd.highwaterlist.logic.dayNumber(today())
    val words = when {
        l >= 2 -> "in $l days"
        l == 1L -> "in 1 day"
        l == 0L -> "today"
        l == -1L -> "1 day ago"
        else -> "${-l} days ago"
    }
    return ProofDue(words, com.midknightltd.highwaterlist.logic.dueTone(l), due)
}

/** What the S19 account card shows after Link Google. */
sealed interface LinkView {
    data object Linked : LinkView
    /** That Google account already has its own list: [theirs] items there, last saved [theirSaved]; the person picks. */
    data class Clash(val handle: Any, val theirs: Int, val theirSaved: String? = null) : LinkView
    data object Cancelled : LinkView
    data object Failed : LinkView
}

private val claimPath get() = "claims/${Core.CLAIM_ID}"

/**
 * S19 Link Google, as web linkGoogle, from what the Google picker gave. A closed picker is [LinkView.Cancelled]; a picker
 * or link that did not work is [LinkView.Failed]. link_end carries the reason (cancelled or failed) only; the error code
 * stays in logcat (kit GoogleSignIn).
 */
suspend fun Core.linkGoogle(token: GoogleToken): LinkView {
    telemetry.log("link_start", mapOf("provider" to "google"))
    val idToken = when (token) {
        is GoogleToken.Token -> token.idToken
        is GoogleToken.Cancelled -> return linkCancelled()
        is GoogleToken.Failed -> return linkFailed()
    }
    if (env.account.state.value !is SignInState.SignedIn) env.account.ensure(online)
    return when (val r = env.account.linkGoogle(idToken)) {
        LinkOut.Linked -> LinkView.Linked.also { telemetry.log("link_end", mapOf("provider" to "google", "ok" to "1", "choice" to "this")) }
        is LinkOut.InUse -> env.account.peekList(r.handle, claimPath)?.let { LinkView.Clash(r.handle, it.items, it.savedAt) } ?: linkFailed()
        LinkOut.Cancelled -> linkCancelled()
        LinkOut.Failed -> linkFailed()
    }
}

private fun Core.linkCancelled(): LinkView = LinkView.Cancelled.also { telemetry.log("link_end", mapOf("provider" to "google", "ok" to "0", "reason" to "cancelled")) }
private fun Core.linkFailed(): LinkView = LinkView.Failed.also { telemetry.log("link_end", mapOf("provider" to "google", "ok" to "0", "reason" to "failed")) }

/**
 * Starts Link Google in the core's scope: the answer goes to [Core.link] even when the screen that asked is made again
 * while the picker is up. One link at a time.
 */
fun Core.startLink(token: suspend () -> GoogleToken) {
    if (linkBusy.value) return
    linkBusy.value = true
    link.value = null
    env.scope.launch {
        try {
            link.value = try { linkGoogle(token()) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { linkFailed() }
        } finally {
            linkBusy.value = false
        }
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
