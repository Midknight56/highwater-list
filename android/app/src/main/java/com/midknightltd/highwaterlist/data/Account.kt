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

interface Account {
    val state: StateFlow<SignInState>
    suspend fun ensure(online: Boolean): SignInState
    suspend fun write(path: String, data: JsonObject): Boolean
    suspend fun delete(path: String): Boolean
    suspend fun listIds(collection: String): List<String>?
    suspend fun deleteUser(): Boolean
    suspend fun signOut()
}

class LocalOnlyAccount(initial: SignInState = SignInState.NeedsSignal, var acceptWrites: Boolean = false) : Account {
    private val s = MutableStateFlow(initial)
    override val state: StateFlow<SignInState> get() = s
    val written = mutableMapOf<String, JsonObject>()

    override suspend fun ensure(online: Boolean): SignInState = s.value

    override suspend fun write(path: String, data: JsonObject): Boolean {
        if (!acceptWrites) return false
        written[path] = data
        return true
    }

    override suspend fun delete(path: String): Boolean {
        written.remove(path)
        return acceptWrites
    }

    override suspend fun listIds(collection: String): List<String>? =
        if (!acceptWrites) null else written.keys.filter {
            it.startsWith("$collection/") && it.removePrefix("$collection/").none { c -> c == '/' }
        }.map { it.substringAfterLast('/') }

    var userDeleted = false
    override suspend fun deleteUser(): Boolean {
        if (!acceptWrites) return false
        userDeleted = true
        s.value = SignInState.Unknown
        return true
    }

    override suspend fun signOut() {
        s.value = SignInState.Unknown
    }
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

    override suspend fun listIds(collection: String): List<String>? = runCatching {
        kit.firestore.collection(collection).get().await().documents.map { it.id }
    }.getOrNull()

    override suspend fun deleteUser(): Boolean = runCatching {
        kit.auth.currentUser?.delete()?.await()
        true
    }.getOrDefault(false)

    override suspend fun signOut() = kit.signOut()

    private fun cloudMap(o: JsonObject): Map<String, Any?> = o.mapValues { (k, v) ->
        if (k in CloudShape.TIME_KEYS && v is JsonPrimitive && v.isString) {
            com.google.firebase.Timestamp(java.util.Date.from(java.time.Instant.parse(v.content)))
        } else {
            plain(v)
        }
    }

    private fun toMap(o: JsonObject): Map<String, Any?> = o.mapValues { plain(it.value) }

    private fun plain(e: JsonElement): Any? = when (e) {
        is JsonNull -> null
        is JsonObject -> toMap(e)
        is JsonArray -> e.map { plain(it) }
        is JsonPrimitive -> when {
            e.isString -> e.content
            e.booleanOrNull != null -> e.booleanOrNull
            e.longOrNull != null -> e.longOrNull
            e.doubleOrNull != null -> e.doubleOrNull
            else -> e.content
        }
    }
}
