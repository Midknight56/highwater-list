package com.midknightltd.highwaterlist.data

import com.midknightltd.highwaterlist.logic.DueInput
import com.midknightltd.highwaterlist.logic.DueResult
import com.midknightltd.highwaterlist.logic.MergeRow
import com.midknightltd.highwaterlist.logic.PersonalValues
import com.midknightltd.highwaterlist.logic.PricedRow
import com.midknightltd.highwaterlist.logic.ReadyCheckResult
import com.midknightltd.highwaterlist.logic.Shared
import com.midknightltd.highwaterlist.logic.TotalsResult
import com.midknightltd.hybridkit.ai.CloudSwitch
import com.midknightltd.hybridkit.ai.Feature
import com.midknightltd.hybridkit.ai.HybridRouter
import com.midknightltd.hybridkit.ai.KitPrompt
import com.midknightltd.hybridkit.ai.ModelEngine
import com.midknightltd.hybridkit.ai.RunResult
import com.midknightltd.hybridkit.base.CloudState
import com.midknightltd.hybridkit.base.ModelConfig
import com.midknightltd.hybridkit.base.SignInState
import com.midknightltd.hybridkit.core.Clock
import com.midknightltd.hybridkit.core.Ids
import com.midknightltd.hybridkit.core.KeyValueStore
import com.midknightltd.hybridkit.core.Mode
import com.midknightltd.hybridkit.core.SignalSource
import com.midknightltd.hybridkit.gate.DeviceModelControl
import com.midknightltd.hybridkit.gate.ModelGate
import com.midknightltd.hybridkit.ledger.HybridLedger
import com.midknightltd.hybridkit.ledger.LedgerStore
import com.midknightltd.hybridkit.preview.DenyList
import com.midknightltd.hybridkit.preview.DenyRule
import com.midknightltd.hybridkit.preview.PayloadLog
import com.midknightltd.hybridkit.preview.PreviewPresenter
import com.midknightltd.hybridkit.preview.WhatGoesUp
import com.midknightltd.hybridkit.queue.CloudQueue
import com.midknightltd.hybridkit.queue.ExponentialBackoff
import com.midknightltd.hybridkit.queue.JobStore
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class Env(
    val store: DeviceStore,
    val account: Account,
    val engine: ModelEngine,
    val deviceControl: DeviceModelControl,
    val prefs: KeyValueStore,
    val signal: SignalSource,
    val configValue: (String) -> String?,
    val refreshConfig: suspend () -> Boolean,
    val ledgerStore: LedgerStore,
    val jobStore: JobStore,
    val clock: Clock,
    val deviceId: String,
    val scope: CoroutineScope,
    val today: () -> String = { java.time.LocalDate.now().toString() },
    /** Debug builds and tests refuse an event or value not in shared/tables/events.json; a release drops it. */
    val strictEvents: Boolean = true,
    /** The app's cache folder: export/ (shared PDFs, saved copies, photos) and camera/ (the last shot) live here. */
    val shareDir: java.io.File? = null,
    /** The kit's cloud cache on this device (Firestore's offline cache); Delete my data clears it. */
    val localCache: com.midknightltd.hybridkit.core.LocalCache? = null,
    /** Gets a fresh App Check token (kit V48: one refresh, then the job is tried once more). */
    val refreshAppCheck: (suspend () -> Unit)? = null,
)

class Core(val env: Env) {
    companion object {
        /** The in app Remote Config defaults: the same values as firebase/remoteconfig.template.json (a test holds them equal). */
        val remoteDefaults: Map<String, String> = mapOf(
            "cloud_enabled" to "false",
            "cloud_allowed_countries" to Shared.json("rules/cloud-regions.json").getValue("codes").toString(),
            "cloud_policy_version" to "2",
            "cloud_models_light" to "gemini-3.5-flash-lite,gemini-3.8-flash",
            "cloud_models_heavy" to "gemini-3.5-flash-lite,gemini-4-hydrogen,gemini-3.8-flash",
            "android_model_option" to "PREVIEW",
            "photo_rows_max" to "8",
            "price_batch_cloud" to "20",
            "price_batch_device" to "5",
            "queue_min_gap_ms" to "4000",
        )

        /** The models the app may name: shared/tables/model-allowlist.json. */
        val allowList: Set<String> by lazy {
            Json.parseToJsonElement(Shared.text("tables/model-allowlist.json")).jsonArray.map { it.jsonPrimitive.content }.toSet()
        }
        const val CLAIM_ID = "00000000-0000-4000-8000-000000000001"
        val DEFAULT_ROOMS = listOf(
            "Living room" to "living_room",
            "Kitchen" to "kitchen",
            "Bedroom" to "bedroom",
            "Bathroom" to "bathroom",
            "Garage" to "garage",
            "Other" to "other",
        )
    }

    private val ws = MutableStateFlow(env.store.loadWorkspace())
    val workspace: StateFlow<Workspace> = ws.asStateFlow()

    private val priv = MutableStateFlow(env.store.loadPrivate())
    val privateData: StateFlow<PrivateData> = priv.asStateFlow()

    val writeError = MutableStateFlow<String?>(null)

    /** Set when a saved file exists but could not be read: nothing is saved until [reload] reads it (FileStore). */
    val loadProblem = MutableStateFlow(env.store.loadProblem)

    /** "Try again" on the load error: read the saved files again. */
    fun reload() = synchronized(wsLock) {
        ws.value = env.store.loadWorkspace()
        priv.value = env.store.loadPrivate()
        loadProblem.value = env.store.loadProblem
    }
    private val problemsFlow = MutableStateFlow<Map<String, List<String>>>(emptyMap())
    val syncProblems: StateFlow<Map<String, List<String>>> = problemsFlow.asStateFlow()

    /** R27: rows changed here and on another device since the last sync. Both versions are kept until the person picks. */
    private val conflictsFlow = MutableStateFlow<Set<String>>(emptySet())
    val conflicts: StateFlow<Set<String>> = conflictsFlow.asStateFlow()

    /** The phone model's own words after its last try (spec A 11): busy, or its battery share used. Null after an answer. */
    internal val deviceNoteFlow = MutableStateFlow<String?>(null)
    val deviceNote: StateFlow<String?> = deviceNoteFlow.asStateFlow()

    /** True while the app is the top foreground app. MainActivity sets it on start and stop (spec A 11, BACKGROUND_USE_BLOCKED). */
    val inFront = MutableStateFlow(true)

    /**
     * S19 Link Google: its answer and whether it is out. Kept in the core, not the screen, so an activity made again while
     * the Google picker is up (a restart) still gets the answer and shows it.
     */
    val link = MutableStateFlow<LinkView?>(null)
    val linkBusy = MutableStateFlow(false)

    /** The screen stack (ui NavState), kept here for the same reason: a restart stays on the screen it was on. */
    var navHolder: Any? = null

    /** "Use this version": this device's record goes up over the account one (web journal.ts keepLocal). */
    suspend fun keepMine(key: String) {
        val signed = env.account.state.value as? SignInState.SignedIn ?: return
        val path = (cloudRecord(signed.uid, key) as? CloudRecord.Ok)?.path ?: return
        val cloudRev = revisionOf(env.account.read(path)) ?: return
        val t = now()
        val id = key.substringAfter('/')
        save({ w ->
            when (key.substringBefore('/')) {
                "claim" -> w.copy(claim = w.claim?.copy(revision = cloudRev + 1, updatedAt = t))
                "room" -> w.rooms[id]?.let { w.copy(rooms = w.rooms + (id to it.copy(revision = cloudRev + 1, updatedAt = t))) } ?: w
                "item" -> w.items[id]?.let { w.copy(items = w.items + (id to it.copy(revision = cloudRev + 1, updatedAt = t))) } ?: w
                "rule_card", "card" -> w.ruleCards[id]?.let { w.copy(ruleCards = w.ruleCards + (id to it.copy(revision = cloudRev + 1, updatedAt = t))) } ?: w
                else -> w
            }
        }, key)
        conflictsFlow.value = conflictsFlow.value - key
    }

    /** "Use account version": the account record replaces this device's one and the change stops waiting (web takeCloud). */
    suspend fun takeCloud(key: String) {
        val signed = env.account.state.value as? SignInState.SignedIn ?: return
        val path = (cloudRecord(signed.uid, key) as? CloudRecord.Ok)?.path ?: return
        val cloud = env.account.read(path) ?: return
        val id = key.substringAfter('/')
        synchronized(wsLock) {
            val w = ws.value
            val replaced = when (key.substringBefore('/')) {
                "claim" -> w.copy(claim = StoreJson.decodeFromJsonElement(Claim.serializer(), cloud))
                "room" -> w.copy(rooms = w.rooms + (id to StoreJson.decodeFromJsonElement(Room.serializer(), cloud)))
                "item" -> w.copy(items = w.items + (id to StoreJson.decodeFromJsonElement(Item.serializer(), cloud)))
                "rule_card", "card" -> w.copy(ruleCards = w.ruleCards + (id to StoreJson.decodeFromJsonElement(RuleCard.serializer(), cloud)))
                else -> w
            }
            val next = replaced.copy(unsynced = replaced.unsynced - key)
            env.store.saveWorkspace(next)
            ws.value = next
        }
        conflictsFlow.value = conflictsFlow.value - key
    }

    private fun revisionOf(o: JsonObject?): Int? = (o?.get("revision") as? kotlinx.serialization.json.JsonPrimitive)?.content?.toIntOrNull()

    data class MergeUndo(val keep: Item, val deleted: Item, val expiresMs: Long)
    var lastMerge: MergeUndo? = null

    val defaults: Map<String, String> = remoteDefaults

    /** The app's events, as web logs them: kept in memory on this device only, cleared by Delete my data. */
    val telemetry = com.midknightltd.hybridkit.telemetry.Telemetry(
        com.midknightltd.hybridkit.telemetry.parseEventsTable(Shared.text("tables/events.json")),
        strict = env.strictEvents,
    )
    val config = ModelConfig(env.configValue, defaults, allowList)

    /** A number from Remote Config, or its in app default. */
    fun configNumber(key: String): Double? = (env.configValue(key) ?: defaults[key])?.toDoubleOrNull()

    /** Checks a model answer against its shared schema file (bounds included). */
    val guard = com.midknightltd.hybridkit.guard.SchemaGuard { path -> Shared.text("schemas/$path") }

    val gate = ModelGate(env.deviceControl, env.prefs) { config.deviceOption() }
    val ledger = HybridLedger(env.ledgerStore, env.clock)

    val router = HybridRouter(
        engine = env.engine,
        gate = gate,
        signal = env.signal,
        cloud = CloudSwitch { config.cloudOn(cloudHelpPasses()) },
        clock = env.clock,
        listener = object : com.midknightltd.hybridkit.ai.RunListener {
            override suspend fun onRun(record: com.midknightltd.hybridkit.ai.RunRecord) { ledger.onRun(record); logReject(record) }
        },
    )

    data class SheetRequest(val payload: com.midknightltd.hybridkit.preview.Payload, val answer: CompletableDeferred<com.midknightltd.hybridkit.preview.Decision>)
    val sheetFlow = MutableStateFlow<SheetRequest?>(null)
    /** One What goes up sheet at a time: a second ask waits its turn (a second sheet overwrote the first, which waited forever). */
    private val sheetTurn = kotlinx.coroutines.sync.Mutex()

    val whatGoesUp = WhatGoesUp(
        prefs = env.prefs,
        deny = DenyList(
            listOf(
                DenyRule("email", Regex("""[\w.+-]+@[\w-]+\.[\w.]+""")),
                DenyRule("phone", Regex("""\+?\d[\d ()-]{7,}\d""")),
            ),
        ),
        log = PayloadLog(env.prefs),
        clock = env.clock,
        presenter = PreviewPresenter { payload -> sheetTurn.withLock {
            val req = SheetRequest(payload, CompletableDeferred())
            sheetFlow.value = req
            try {
                req.answer.await().also { d ->
                    val kind = when (payload.attachments.firstOrNull()?.kind) { "image" -> "photo"; "pdf" -> "pdf"; else -> "text" }
                    telemetry.log(if (d == com.midknightltd.hybridkit.preview.Decision.SEND) "preview_send" else "preview_not_now",
                        mapOf("feature" to featureCode(payload.feature), "kind" to kind))
                }
            } finally { sheetFlow.value = null }
        } },
    )

    val queue = CloudQueue(
        store = env.jobStore,
        // R39: attempt 20 is the last automatic one; attempt 21 needs Try now (runNow). Web sets maxAttempts 20 too.
        policy = ExponentialBackoff(failAfterTries = 20),
        // R10: a run that lapsed with no saved answer may have reached the cloud: held as uncertain until Try now.
        holdLapsed = true,
        // Each job kind steps down its own feature's list: prices the light one, the booklet the heavy one.
        models = { kind -> config.models(if (kind == PRICES_JOB) "cloud_models_light" else "cloud_models_heavy") },
        deviceId = env.deviceId,
        clock = env.clock,
        // 16.A2: the booklet asks every time (alwaysAsk), so no saved yes covers a booklet job; only its Send does.
        hasStandingYes = { false },
        // Kit V48: after an App Check or sign in failure, a fresh App Check token and sign in, then one more try.
        refreshAuth = { runCatching { env.refreshAppCheck?.invoke() }; env.account.ensure(true) },
    )

    init {
        // "Do not ask again" for typed text only (typed lines, notes, reminders, prices, the letter), never for a photo
        // or a PDF: the app's design.
        whatGoesUp.canRememberFor = { it in setOf(FeatureIds.F2, FeatureIds.F3, FeatureIds.F6, FeatureIds.F7, FeatureIds.F8) }
        // F2, F3, F6 and F7 start device only (spec A "Consent before the instance"): PREFER_ON_DEVICE falls back to the
        // cloud inside the SDK, so it is set only for a call that has the text yes (Features.kt textCall).
        val light = { config.models("cloud_models_light") }
        router.register(Feature(FeatureIds.F1, Mode.PREFER_ON_DEVICE, light))
        router.register(Feature(FeatureIds.F2, Mode.ONLY_ON_DEVICE, light))
        router.register(Feature(FeatureIds.F3, Mode.ONLY_ON_DEVICE, light))
        router.register(Feature(FeatureIds.F4, Mode.ONLY_IN_CLOUD, { config.models("cloud_models_heavy") }, cloudTimeoutMs = 120_000))
        router.register(Feature(FeatureIds.F5, Mode.ONLY_ON_DEVICE, { emptyList() }))
        router.register(Feature(FeatureIds.F6, Mode.ONLY_ON_DEVICE, light))
        router.register(Feature(FeatureIds.F7, Mode.ONLY_ON_DEVICE, light))
        router.register(Feature(FeatureIds.F8, Mode.PREFER_IN_CLOUD, light))
        registerBookletJob()
        registerPricesJob()
    }

    val claim: Claim? get() = ws.value.claim
    val rooms: List<Room> get() = ws.value.orderedRooms
    val items: List<Item> get() = ws.value.items.values.toList()
    val confirmedItems: List<Item> get() = ws.value.confirmedItems
    val cards: List<RuleCard> get() = ws.value.ruleCards.values.toList()
    val page: PersonalPage? get() = priv.value.page
    val letter: LetterRec? get() = priv.value.letter
    val prefs: Prefs get() = priv.value.prefs ?: Prefs(deviceId = env.deviceId)
    val consent: Consent get() = priv.value.consent ?: Consent(updatedAt = now())

    val online: Boolean get() = env.signal.online.value
    val waitingCount: Int get() = ws.value.unsynced.size
    val syncWords: String get() = syncChipWords(consent.syncOn, env.account.state.value is SignInState.SignedIn, waitingCount)

    private val stampFormatter = java.time.format.DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(java.time.ZoneOffset.UTC)
    fun now(): String = stampFormatter.format(Instant.ofEpochMilli(env.clock.nowMs()))
    fun today(): String = env.today()
    fun newId(): String = UUID.randomUUID().toString().lowercase()

    val cloudCountries: List<String> by lazy {
        runCatching {
            val root = Shared.json("rules/cloud-regions.json")
            root["codes"]?.jsonArray?.map { it.jsonPrimitive.content } ?: emptyList()
        }.getOrDefault(emptyList())
    }

    fun cloudHelpPasses(): Boolean {
        val c = consent
        return c.cloudHelpOn && c.adult == "yes" && (c.currentCountry?.let { it in cloudCountries } ?: false) && allowedListMatches()
    }

    /**
     * T38: the fetched `cloud_allowed_countries` must be the same list as shared rules/cloud-regions.json. A list that
     * differs or does not parse keeps every cloud path closed (as web consent.ts cloudClosed, reason allowed_list).
     */
    fun allowedListMatches(): Boolean {
        val raw = env.configValue("cloud_allowed_countries") ?: defaults["cloud_allowed_countries"] ?: return false
        val arr = runCatching { kotlinx.serialization.json.Json.parseToJsonElement(raw) as? kotlinx.serialization.json.JsonArray }.getOrNull() ?: return false
        val codes = arr.map { (it as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { p -> p.isString }?.content?.uppercase() ?: return false }
        return codes.sorted() == cloudCountries.map { it.uppercase() }.sorted()
    }

    private val startJob = java.util.concurrent.atomic.AtomicReference<kotlinx.coroutines.Job?>(null)

    /**
     * The launch start, once per core, in the core's own scope: an activity made again while it runs does not stop it
     * (20 Nov emulator: "settings fetch failed: ForgottenCoroutineScopeException"). The screen calls this, not [start].
     */
    fun launchStart(): kotlinx.coroutines.Job {
        startJob.get()?.let { return it }
        val job = env.scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) { start() }
        return if (startJob.compareAndSet(null, job)) job.also { it.start() } else { job.cancel(); startJob.get()!! }
    }

    /**
     * Signal seen by the screen: [onSignal] in the core's scope, after the launch start, so a launch with signal fetches
     * the settings once (it fetched twice, 27 ms apart, in 5 of 5 release starts on 20 Nov).
     */
    fun launchOnSignal(): kotlinx.coroutines.Job = env.scope.launch { launchStart().join(); onSignal() }

    suspend fun start() {
        movePhotoNames()
        // As web (consent.ts makes the record at first start): the screens read the saved record, so it must exist.
        if (priv.value.consent == null) savePrivate { it.copy(consent = Consent(updatedAt = now())) }
        gate.refresh()
        // R09: a result saved before the app died is applied now, once, from the stored result, signal or not.
        applyFinishedBooklets()
        if (online) {
            if (env.refreshConfig()) config.markFresh()
            val s = env.account.ensure(true)
            if (s is SignInState.SignedIn) syncNow()
        }
    }

    suspend fun onSignal() {
        if (!online) return
        if (!config.freshThisSession && env.refreshConfig()) config.markFresh()
        if (env.account.ensure(true) is SignInState.SignedIn) syncNow()
        // A signal coming back runs queued work only while the cloud is open (16.A2); each send checks its grant too.
        if (cloudOpen()) queue.runDue(true)
        applyFinishedBooklets()
        clearFinishedPrices()
    }

    /**
     * One lock around every read, change and write of the list: the sync runs on a background thread and the screens
     * save on theirs, and a save made during the sync's last write was lost (WorkspaceRaceTest).
     */
    private val wsLock = Any()

    fun save(change: (Workspace) -> Workspace, vararg dirty: String): Boolean {
        if (loadProblem.value != null) return false
        return try {
            synchronized(wsLock) {
                val changed = change(ws.value)
                val next = changed.copy(unsynced = changed.unsynced + dirty)
                env.store.saveWorkspace(next)
                ws.value = next
            }
            writeError.value = null
            if (dirty.isNotEmpty() && consent.syncOn) {
                env.scope.launch { syncNow() }
            }
            true
        } catch (e: Exception) {
            writeError.value = e.message ?: "write failed"
            false
        }
    }

    fun savePrivate(change: (PrivateData) -> PrivateData): Boolean {
        if (loadProblem.value != null) return false
        return try {
            synchronized(wsLock) {
                val next = change(priv.value)
                env.store.savePrivate(next)
                priv.value = next
            }
            true
        } catch (e: Exception) {
            false
        }
    }

    /** Replaces the whole list ("Use my account"). Nothing is marked to send: it came from the account. */
    fun replaceWorkspace(next: Workspace) = synchronized(wsLock) {
        runCatching { env.store.saveWorkspace(next) }
        ws.value = next
    }

    // ---- account sync ----

    private val syncLock = Mutex()

    suspend fun syncNow() = syncLock.withLock {
        val signed = env.account.state.value as? SignInState.SignedIn ?: return@withLock
        // R43: a list that belongs to another user (deleted elsewhere, so a new anonymous user arrived with no sign out
        // here) is put aside under its owner, never sent under this user.
        ws.value.ownerUid?.takeIf { it != signed.uid }?.let { parkOwner(it) }
        // R26: this person's own list comes back first, if it waits on this phone; nothing of another person is sent.
        unparkOwner(signed.uid)
        if (ws.value.ownerUid == null) replaceWorkspace(ws.value.copy(ownerUid = signed.uid))
        val w = ws.value
        val done = mutableSetOf<String>()
        val problems = mutableMapOf<String, List<String>>()
        val conflicted = mutableSetOf<String>()
        val order = listOf("claim", "room", "item", "rule_card", "card")
        for (key in w.unsynced.sortedBy { order.indexOf(it.substringBefore('/')) }) {
            when (val r = cloudRecord(signed.uid, key, w)) {
                // Gone on this device (a replaced room, a removed item): the account drops it too, as web does.
                null -> { val gone = cloudPath(signed.uid, key, w); if (gone == null || env.account.delete(gone)) done += key }
                is CloudRecord.Bad -> problems[key] = r.problems
                // T15: a kill after the write and before the journal clear leaves the row waiting. The rules refuse
                // the same revision twice, so a refused write whose record the account already holds is done (web "same").
                is CloudRecord.Ok -> {
                    if (env.account.write(r.path, r.data)) { done += key; continue }
                    val have = env.account.read(r.path)
                    // R27: the account moved on from the revision this edit was made on (another device saved first).
                    // Both versions stay; the person picks one on the conflict sheet. Nothing is written over.
                    val haveRev = revisionOf(have)
                    val wantRev = revisionOf(r.data)
                    if (sameRecord(have, r.data)) done += key
                    else if (haveRev != null && wantRev != null && haveRev >= wantRev) conflicted += key
                }
            }
        }
        conflictsFlow.value = (conflictsFlow.value - done) + conflicted
        problemsFlow.value = problems
        if (done.isNotEmpty()) synchronized(wsLock) {
            val next = ws.value.copy(unsynced = ws.value.unsynced - done)
            runCatching { env.store.saveWorkspace(next) }
            ws.value = next
        }
    }

    private fun sameRecord(have: JsonObject?, want: JsonObject): Boolean {
        if (have == null) return false
        fun v(o: JsonObject, k: String) = (o[k] as? kotlinx.serialization.json.JsonPrimitive)?.content
        return listOf("id", "revision", "updated_at").all { v(have, it) != null && v(have, it) == v(want, it) }
    }

    sealed interface CloudRecord {
        data class Ok(val path: String, val data: JsonObject) : CloudRecord
        data class Bad(val problems: List<String>) : CloudRecord
    }

    /** Where a row the device no longer holds lives in the account. Null for the claim or a key with no claim. */
    private fun cloudPath(uid: String, key: String, w: Workspace): String? {
        val claimId = w.claim?.id ?: return null
        val p = key.split('/')
        if (p.size < 2) return null
        val sub = when (p[0]) { "room" -> "rooms"; "item" -> "items"; "rule_card", "card" -> "cards"; else -> return null }
        val present = when (sub) { "rooms" -> p[1] in w.rooms; "items" -> p[1] in w.items; else -> p[1] in w.ruleCards }
        return if (present) null else "users/$uid/claims/$claimId/$sub/${p[1]}"
    }

    fun cloudRecord(uid: String, key: String, w: Workspace = ws.value): CloudRecord? {
        val claimId = w.claim?.id ?: return null
        val base = "users/$uid/claims/$claimId"
        val p = key.split('/')
        fun <T> enc(s: kotlinx.serialization.KSerializer<T>, v: T) = StoreJson.encodeToJsonElement(s, v).jsonObject
        val (path, raw) = when (p[0]) {
            "claim" -> w.claim?.let { base to enc(Claim.serializer(), it) }
            "room" -> w.rooms[p[1]]?.let { "$base/rooms/${it.id}" to enc(Room.serializer(), it) }
            "item" -> w.items[p[1]]?.let { "$base/items/${it.id}" to enc(Item.serializer(), it) }
            "rule_card", "card" -> w.ruleCards[p[1]]?.let { "$base/cards/${it.id}" to enc(RuleCard.serializer(), it) }
            else -> null
        } ?: return null
        return when (val r = CloudShape.shape(p[0], raw)) {
            is CloudShape.Result.Ok -> CloudRecord.Ok(path, r.data)
            is CloudShape.Result.Bad -> CloudRecord.Bad(r.problems)
        }
    }
}

/**
 * The sync chip, as web App.tsx: with sync on, unsent rows show "{n} waiting"; with none waiting it says "All synced"
 * only while an account holds the list, else "Saved here". Read from the unsent list, never from the switch alone.
 */
fun syncChipWords(syncOn: Boolean, signedIn: Boolean, waiting: Int): String = when {
    syncOn && waiting > 0 -> com.midknightltd.highwaterlist.ui.S("chip.waiting", "n" to waiting)
    !syncOn || !signedIn -> com.midknightltd.highwaterlist.ui.S("chip.saved_here")
    else -> com.midknightltd.highwaterlist.ui.S("chip.synced")
}
