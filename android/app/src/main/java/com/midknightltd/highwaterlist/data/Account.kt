package com.midknightltd.highwaterlist.data

import com.midknightltd.hybridkit.base.KitFirebase
import com.midknightltd.hybridkit.base.SignInState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

/** The other sign in's list, read for the choice: how many items, and when it was last saved (null when unknown). */
data class OtherList(val items: Int, val savedAt: String?)

/** Link Google, as the app sees it. [InUse.handle] is the other sign in (a Firebase credential in the real app). */
sealed interface LinkOut {
    data object Linked : LinkOut
    data class InUse(val handle: Any) : LinkOut
    data object Cancelled : LinkOut
    data object Failed : LinkOut
}

/** One claim's records as the cloud holds them, for "Use my account". */
data class CloudTree(val claim: JsonObject?, val rooms: List<JsonObject>, val items: List<JsonObject>, val cards: List<JsonObject>)

interface Account {
    val state: StateFlow<SignInState>
    suspend fun ensure(online: Boolean): SignInState
    suspend fun write(path: String, data: JsonObject): Boolean
    suspend fun delete(path: String): Boolean
    suspend fun listIds(collection: String): List<String>?
    suspend fun deleteUser(): Boolean
    /** Writes the deletion marker at [path] with the server time when the server does not have it yet (16.A4). */
    suspend fun markDeletion(path: String): Boolean
    /**
     * A fresh sign in token and a new connection to the database, as a new app run has. On the emulator on 18 Nov the
     * marker read was refused (PERMISSION_DENIED) for the rest of one app run, Try again included, and a new run passed.
     */
    suspend fun refreshSession() {}
    suspend fun signOut()
    suspend fun linkGoogle(idToken: String): LinkOut
    /** The other sign in's list at [claimPath]: its item count and last saved time (web: shown beside this device's). */
    suspend fun peekList(handle: Any, claimPath: String): OtherList?
    suspend fun useAccount(handle: Any): Boolean
    /** The claim at [base] (users/<uid>/claims/<id>) with its rooms, items and cards. Null when the read fails. */
    suspend fun readTree(base: String): CloudTree?
    /** One document as the server holds it now (never the cache), or null when it is not there or cannot be read. */
    suspend fun read(path: String): JsonObject? = null
}

class LocalOnlyAccount(initial: SignInState = SignInState.NeedsSignal, var acceptWrites: Boolean = false) : Account {
    private val s = MutableStateFlow(initial)
    override val state: StateFlow<SignInState> get() = s
    val written = mutableMapOf<String, JsonObject>()

    override suspend fun ensure(online: Boolean): SignInState = s.value

    override suspend fun read(path: String): JsonObject? = if (acceptWrites) written[path] else null

    override suspend fun write(path: String, data: JsonObject): Boolean {
        if (!acceptWrites) return false
        if (!rulesAllow(path, data)) return false
        written[path] = data
        return true
    }

    /**
     * The two checks of firebase/firestore.rules that a client can break by itself, so tests meet them as a phone does:
     * an update keeps id, schema_version and created_at and steps revision by exactly one (stepped), and a room, item
     * or card needs its claim, an item its room (existsAfter).
     */
    private fun rulesAllow(path: String, d: JsonObject): Boolean {
        val m = Regex("""^(users/[^/]+/claims/[^/]+)(?:/(rooms|items|cards)/[^/]+)?$""").matchEntire(path) ?: return true
        if ("${path.substringBefore("/claims/")}/deletion/marker" in written) return false // noMarker(uid)
        val claim = m.groupValues[1]
        val kind = m.groupValues[2]
        if (kind.isNotEmpty() && claim !in written) return false
        if (kind == "items") {
            val room = (d["room_id"] as? kotlinx.serialization.json.JsonPrimitive)?.content ?: return false
            if ("$claim/rooms/$room" !in written) return false
        }
        val old = written[path] ?: return true
        fun v(o: JsonObject, k: String) = o[k]?.toString()
        val step = (old["revision"] as? kotlinx.serialization.json.JsonPrimitive)?.content?.toIntOrNull()?.plus(1)?.toString()
        return v(d, "id") == v(old, "id") && v(d, "schema_version") == v(old, "schema_version") &&
            v(d, "created_at") == v(old, "created_at") && (d["revision"] as? kotlinx.serialization.json.JsonPrimitive)?.content == step
    }

    override suspend fun delete(path: String): Boolean {
        written.remove(path)
        if (acceptWrites) log += Logged("delete", path, null)
        return acceptWrites
    }

    /** Every delete, in order (tests save it for the rules replay). */
    data class Logged(val op: String, val path: String, val data: Map<String, Any?>?)
    val log = mutableListOf<Logged>()

    override suspend fun listIds(collection: String): List<String>? =
        if (!acceptWrites) null else written.keys.filter {
            it.startsWith("$collection/") && it.removePrefix("$collection/").none { c -> c == '/' }
        }.map { it.substringAfterLast('/') }

    /** Test hook: this app run's session is refused until [refreshSession] (the emulator fault of 18 Nov). */
    var staleSession = false
    var refreshes = 0
    override suspend fun refreshSession() { refreshes++; staleSession = false }

    override suspend fun markDeletion(path: String): Boolean {
        if (!acceptWrites || staleSession) return false
        if (path !in written) {
            written[path] = JsonObject(mapOf("schema_version" to kotlinx.serialization.json.JsonPrimitive(1)))
            log += Logged("set", path, deletionFields())
        }
        return true
    }

    var userDeleted = false
    /** Test hook: the sign in cannot be deleted (Firebase "requires recent login"). */
    var refuseUserDelete = false
    override suspend fun deleteUser(): Boolean {
        if (!acceptWrites || refuseUserDelete) return false
        userDeleted = true
        s.value = SignInState.Unknown
        return true
    }

    override suspend fun signOut() {
        s.value = SignInState.Unknown
    }

    /** Test hook: another person signs in on this device (R26). */
    fun signInAs(uid: String, email: String? = null) { s.value = SignInState.SignedIn(uid, email) }

    /** Tests set what Link Google answers, the other account's list, and the trees the cloud holds. */
    var linkAnswer: LinkOut = LinkOut.Failed
    var otherItems: Int? = 0
    /** The other list's claim updated_at, as ISO text; null when it has none. */
    var otherSaved: String? = null
    val trees = mutableMapOf<String, CloudTree>()

    override suspend fun linkGoogle(idToken: String): LinkOut = linkAnswer.also {
        if (it == LinkOut.Linked) s.value = SignInState.SignedIn((s.value as? SignInState.SignedIn)?.uid ?: "uid-test", "person@gmail.com")
    }
    override suspend fun peekList(handle: Any, claimPath: String): OtherList? = otherItems?.let { OtherList(it, otherSaved) }
    override suspend fun useAccount(handle: Any): Boolean {
        s.value = SignInState.SignedIn("uid-other", "person@gmail.com")
        return true
    }
    override suspend fun readTree(base: String): CloudTree? = trees[base]
}

class FirestoreAccount(private val kit: KitFirebase) : Account {
    override val state: StateFlow<SignInState> get() = kit.signInState
    override suspend fun ensure(online: Boolean): SignInState = kit.ensureSignedIn(online)

    override suspend fun write(path: String, data: JsonObject): Boolean = runCatching {
        kit.firestore.document(path).set(cloudMap(data)).await()
        true
    }.getOrDefault(false)

    override suspend fun delete(path: String): Boolean = runCatching {
        kit.firestore.document(path).delete().await()
        true
    }.getOrDefault(false)

    /** From the server, never the cache: Delete my data must see what the account really holds (web getDocsFromServer). */
    override suspend fun listIds(collection: String): List<String>? = runCatching {
        kit.firestore.collection(collection).get(com.google.firebase.firestore.Source.SERVER).await().documents.map { it.id }
    }.getOrNull()

    override suspend fun markDeletion(path: String): Boolean = runCatching {
        val ref = kit.firestore.document(path)
        if (!ref.get(com.google.firebase.firestore.Source.SERVER).await().exists()) ref.set(deletionFields()).await()
        true
    }.getOrDefault(false)

    override suspend fun refreshSession() {
        runCatching { kit.auth.currentUser?.getIdToken(true)?.await() }
        runCatching { kit.firestore.disableNetwork().await() }
        runCatching { kit.firestore.enableNetwork().await() }
    }

    override suspend fun deleteUser(): Boolean = runCatching {
        kit.auth.currentUser?.delete()?.await()
        true
    }.getOrDefault(false)

    override suspend fun signOut() = kit.signOut()

    override suspend fun linkGoogle(idToken: String): LinkOut = when (val r = kit.linkGoogle(idToken)) {
        is com.midknightltd.hybridkit.base.LinkResult.Linked -> LinkOut.Linked
        is com.midknightltd.hybridkit.base.LinkResult.InUse -> LinkOut.InUse(r.credential)
        com.midknightltd.hybridkit.base.LinkResult.Cancelled -> LinkOut.Cancelled
        is com.midknightltd.hybridkit.base.LinkResult.Failed -> LinkOut.Failed
    }

    override suspend fun peekList(handle: Any, claimPath: String): OtherList? =
        kit.peek(handle as com.google.firebase.auth.AuthCredential) { db, uid ->
            val base = "users/$uid/$claimPath"
            val claim = db.document(base).get().await()
            if (!claim.exists()) OtherList(0, null)
            else OtherList(db.collection("$base/items").get().await().size(), savedAt(claim.get("updated_at")))
        }

    /** updated_at as ISO text: the app writes text; a Firestore time is read as its ISO text too. */
    private fun savedAt(v: Any?): String? = when (v) {
        is String -> v.ifEmpty { null }
        is com.google.firebase.Timestamp -> v.toDate().toInstant().toString()
        else -> null
    }

    override suspend fun useAccount(handle: Any): Boolean =
        kit.signInWith(handle as com.google.firebase.auth.AuthCredential) is SignInState.SignedIn

    override suspend fun read(path: String): JsonObject? = runCatching {
        kit.firestore.document(path).get(com.google.firebase.firestore.Source.SERVER).await().data?.let { json(it) }
    }.getOrNull()

    override suspend fun readTree(base: String): CloudTree? = runCatching {
        val claim = kit.firestore.document(base).get().await()
        suspend fun all(c: String) = kit.firestore.collection("$base/$c").get().await().documents.mapNotNull { d -> d.data?.let { json(it) } }
        CloudTree(claim.data?.let { json(it) }, all("rooms"), all("items"), all("cards"))
    }.getOrNull()

    /** A Firestore document as the app's JSON: a time becomes its ISO text, as the app stores it. */
    private fun json(m: Map<String, Any?>): JsonObject = JsonObject(m.mapValues { (_, v) -> element(v) })

    private fun element(v: Any?): JsonElement = when (v) {
        null -> JsonNull
        is com.google.firebase.Timestamp -> JsonPrimitive(v.toDate().toInstant().toString())
        is String -> JsonPrimitive(v)
        is Boolean -> JsonPrimitive(v)
        is Number -> JsonPrimitive(v)
        is Map<*, *> -> JsonObject(v.entries.associate { (k, x) -> k.toString() to element(x) })
        is List<*> -> JsonArray(v.map { element(it) })
        else -> JsonPrimitive(v.toString())
    }

    private fun cloudMap(o: JsonObject): Map<String, Any?> = cloudFields(o)
}

/**
 * A record as Firestore fields. Times stay the ISO text the app stores: firebase/firestore.rules checks them with
 * ts(v), which needs "v is string", so a Timestamp is refused (PERMISSION_DENIED on every claim, room and item).
 * Whole numbers stay whole, for the rules' "is int".
 */
internal fun cloudFields(o: JsonObject): Map<String, Any?> = o.mapValues { plainField(it.value) }

private fun plainField(e: JsonElement): Any? = when (e) {
    is JsonNull -> null
    is JsonObject -> cloudFields(e)
    is JsonArray -> e.map { plainField(it) }
    is JsonPrimitive -> when {
        e.isString -> e.content
        e.booleanOrNull != null -> e.booleanOrNull
        e.longOrNull != null -> e.longOrNull
        e.doubleOrNull != null -> e.doubleOrNull
        else -> e.content
    }
}

/** The deletion marker as the rules want it: schema_version 1 and started_at equal to the server's request time. */
internal fun deletionFields(): Map<String, Any?> =
    mapOf("schema_version" to 1, "started_at" to com.google.firebase.firestore.FieldValue.serverTimestamp())
