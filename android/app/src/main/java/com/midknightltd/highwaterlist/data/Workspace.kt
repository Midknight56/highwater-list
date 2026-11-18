package com.midknightltd.highwaterlist.data

import java.io.File
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class Workspace(
    val claim: Claim? = null,
    val rooms: Map<String, Room> = emptyMap(),
    val items: Map<String, Item> = emptyMap(),
    val ruleCards: Map<String, RuleCard> = emptyMap(),
    val photos: Map<String, PhotoRec> = emptyMap(),
    val sources: Map<String, PolicySource> = emptyMap(),
    val unsynced: Set<String> = emptySet(),
    val tourDone: Boolean = false,
) {
    fun room(id: String): Room? = rooms[id]
    fun item(id: String): Item? = items[id]
    fun card(id: String): RuleCard? = ruleCards[id]
    fun photo(id: String): PhotoRec? = photos[id]
    fun itemsIn(roomId: String): List<Item> = items.values.filter { it.roomId == roomId }.sortedBy { it.createdAt }
    val confirmedItems: List<Item> get() = items.values.filter { it.confirmed }.sortedBy { it.createdAt }
    val proposalItems: List<Item> get() = items.values.filter { !it.confirmed }.sortedBy { it.createdAt }
    val orderedRooms: List<Room> get() = rooms.values.sortedWith(compareBy({ it.order }, { it.id }))
}

@Serializable
data class PrivateData(
    val page: PersonalPage? = null,
    val letter: LetterRec? = null,
    val prefs: Prefs? = null,
    val consent: Consent? = null,
    val payloads: List<PayloadLogRec> = emptyList(),
    @SerialName("policy_source") val policySource: BookletSource? = null,
    @SerialName("booklet_result") val bookletResult: BookletResult? = null,
)

val StoreJson = Json {
    ignoreUnknownKeys = true
    explicitNulls = true
    encodeDefaults = true
}

interface DeviceStore {
    fun loadWorkspace(): Workspace
    fun saveWorkspace(w: Workspace)
    fun loadPrivate(): PrivateData
    fun savePrivate(p: PrivateData)
    fun clear()
    /** Photo files (photos/<id>.jpg) and job payloads (work/<id>/...). They stay on this device. */
    fun putFile(path: String, bytes: ByteArray)
    fun getFile(path: String): ByteArray?
    fun deleteFile(path: String)
}

class FileStore(private val dir: File) : DeviceStore {
    private val workspaceFile get() = File(dir, "local/workspace.json")
    private val privateFile get() = File(dir, "local/private.json")

    override fun loadWorkspace(): Workspace = read(workspaceFile)?.let {
        runCatching { StoreJson.decodeFromString(Workspace.serializer(), it) }.getOrNull()
    } ?: Workspace()

    override fun saveWorkspace(w: Workspace) = write(workspaceFile, StoreJson.encodeToString(Workspace.serializer(), w))

    override fun loadPrivate(): PrivateData = read(privateFile)?.let {
        runCatching { StoreJson.decodeFromString(PrivateData.serializer(), it) }.getOrNull()
    } ?: PrivateData()

    override fun savePrivate(p: PrivateData) = write(privateFile, StoreJson.encodeToString(PrivateData.serializer(), p))

    override fun clear() {
        workspaceFile.delete()
        privateFile.delete()
        File(dir, "photos").deleteRecursively()
        File(dir, "work").deleteRecursively()
    }

    private fun safe(path: String): File {
        val f = File(dir, path).canonicalFile
        require(listOf("photos", "work").any { f.path.startsWith(File(dir, it).canonicalPath) }) { "file path outside photos and work" }
        return f
    }

    override fun putFile(path: String, bytes: ByteArray) {
        val f = safe(path)
        f.parentFile?.mkdirs()
        f.writeBytes(bytes)
    }

    override fun getFile(path: String): ByteArray? = runCatching { safe(path).takeIf { it.exists() }?.readBytes() }.getOrNull()
    override fun deleteFile(path: String) { runCatching { safe(path).delete() } }

    private fun read(f: File): String? = runCatching { if (f.exists()) f.readText(Charsets.UTF_8) else null }.getOrNull()

    private fun write(f: File, text: String) {
        f.parentFile?.mkdirs()
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeText(text, Charsets.UTF_8)
        if (!tmp.renameTo(f)) {
            f.delete()
            check(tmp.renameTo(f)) { "could not save ${f.name}" }
        }
    }
}

class MemoryStore(
    var workspace: Workspace = Workspace(),
    var privateData: PrivateData = PrivateData(),
    var failWrites: Boolean = false,
) : DeviceStore {
    override fun loadWorkspace(): Workspace = workspace
    /** Tests only: runs inside each workspace write, before it lands, to hold a write open. */
    var onSave: ((Workspace) -> Unit)? = null
    override fun saveWorkspace(w: Workspace) {
        check(!failWrites) { "write failed" }
        onSave?.invoke(w)
        workspace = w
    }
    override fun loadPrivate(): PrivateData = privateData
    override fun savePrivate(p: PrivateData) {
        check(!failWrites) { "write failed" }
        privateData = p
    }
    val files = mutableMapOf<String, ByteArray>()
    override fun clear() {
        workspace = Workspace()
        privateData = PrivateData()
        files.clear()
    }
    override fun putFile(path: String, bytes: ByteArray) {
        check(!failWrites) { "write failed" }
        files[path] = bytes
    }
    override fun getFile(path: String): ByteArray? = files[path]
    override fun deleteFile(path: String) { files.remove(path) }
}
