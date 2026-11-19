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
    /** R43: the user id this list belongs to, set on its first sync. Another user signed in never gets it or sends it. */
    @SerialName("owner_uid") val ownerUid: String? = null,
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
    /** "workspace" or "private" when that saved file exists but could not be read; null when all is well. */
    val loadProblem: String? get() = null
    /** Photo files (photos/<id>.jpg) and job payloads (work/<id>/...). They stay on this device. */
    fun putFile(path: String, bytes: ByteArray)
    fun getFile(path: String): ByteArray?
    fun deleteFile(path: String)
    /** Older lists kept on this device (archive/, "Use my account"); Delete my data names and removes them. */
    fun archiveCount(): Int = archiveLists().size
    /** The older lists' names (archive/<name>.json; their photos and personal page sit in archive/<name>/). */
    fun archiveLists(): List<String> = emptyList()
}

/** The only folders a store keeps files in. FileStore and the tests' MemoryStore both use this rule, so a test can
 *  never pass a save the phone refuses (StoreParityTest). */
/** originals/, photos/ and thumbs/ are the shared photo schema's folders (local/photo.schema.json). */
val FILE_FOLDERS = listOf("originals", "photos", "thumbs", "work", "archive")

/** True when [path] is a relative path inside one of [FILE_FOLDERS], with no way out of it. */
fun fileAllowed(path: String): Boolean {
    val p = java.nio.file.Paths.get(path)
    if (p.isAbsolute) return false
    val n = p.normalize()
    return n.nameCount >= 2 && n.getName(0).toString() in FILE_FOLDERS && n.joinToString("/") == path
}

class FileStore(private val dir: File) : DeviceStore {
    private val workspaceFile get() = File(dir, "local/workspace.json")
    private val privateFile get() = File(dir, "local/private.json")

    // A file that exists but cannot be read is never treated as empty and never written over: a copy goes beside it
    // first (<name>.damaged), the problem is reported, and every save to it is refused until a read works (the
    // Signed First data loss bug: the empty list replaced every record on the next save).
    private val broken = mutableSetOf<String>()
    override val loadProblem: String? get() = when {
        "workspace" in broken -> "workspace"
        "private" in broken -> "private"
        else -> null
    }

    private fun <T> load(f: File, kind: String, empty: T, decode: (String) -> T): T {
        if (!f.exists()) { broken -= kind; return empty }
        val text = read(f)
        val value = text?.let { runCatching { decode(it) }.getOrNull() }
        if (value != null) { broken -= kind; return value }
        keepCopy(f)
        broken += kind
        return empty
    }

    private fun keepCopy(f: File) {
        val first = File(f.parentFile, f.name + ".damaged")
        val to = if (!first.exists()) first else File(f.parentFile, f.name + ".damaged-" + System.currentTimeMillis())
        runCatching { f.copyTo(to, overwrite = false) }
    }

    override fun loadWorkspace(): Workspace = load(workspaceFile, "workspace", Workspace()) { StoreJson.decodeFromString(Workspace.serializer(), it) }

    override fun saveWorkspace(w: Workspace) {
        check("workspace" !in broken) { "the saved list could not be read; nothing is written over it" }
        write(workspaceFile, StoreJson.encodeToString(Workspace.serializer(), w))
    }

    override fun loadPrivate(): PrivateData = load(privateFile, "private", PrivateData()) { StoreJson.decodeFromString(PrivateData.serializer(), it) }

    override fun savePrivate(p: PrivateData) {
        check("private" !in broken) { "the saved settings could not be read; nothing is written over them" }
        write(privateFile, StoreJson.encodeToString(PrivateData.serializer(), p))
    }

    override fun clear() {
        // Delete my data removes everything on this device, the damaged copies too.
        broken.clear()
        File(dir, "local").listFiles()?.filter { it.name.contains(".damaged") }?.forEach { it.delete() }
        workspaceFile.delete()
        privateFile.delete()
        File(dir, "originals").deleteRecursively()
        File(dir, "photos").deleteRecursively()
        File(dir, "thumbs").deleteRecursively()
        File(dir, "work").deleteRecursively()
        File(dir, "archive").deleteRecursively()
    }

    override fun archiveLists(): List<String> =
        File(dir, "archive").listFiles()?.filter { it.isFile && it.name.endsWith(".json") }?.map { it.name.removeSuffix(".json") }?.sorted().orEmpty()

    private fun safe(path: String): File {
        val f = File(dir, path).canonicalFile
        require(fileAllowed(path) && FILE_FOLDERS.any { f.path.startsWith(File(dir, it).canonicalPath) }) { "file path outside photos, work and archive" }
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
        require(fileAllowed(path)) { "file path outside photos, work and archive" }
        check(!failWrites) { "write failed" }
        files[path] = bytes
    }
    override fun getFile(path: String): ByteArray? = files[path]
    override fun deleteFile(path: String) { files.remove(path) }
    override fun archiveLists(): List<String> =
        files.keys.mapNotNull { Regex("""^archive/([^/]+)\.json$""").find(it)?.groupValues?.get(1) }.sorted()
}
