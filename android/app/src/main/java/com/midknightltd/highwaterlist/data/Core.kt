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
    val today: () -> String = { "2026-11-17" },
)

class Core(val env: Env) {
    companion object {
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
    private val problemsFlow = MutableStateFlow<Map<String, List<String>>>(emptyMap())
    val syncProblems: StateFlow<Map<String, List<String>>> = problemsFlow.asStateFlow()

    data class MergeUndo(val keep: Item, val deleted: Item, val expiresMs: Long)
    var lastMerge: MergeUndo? = null

    val defaults: Map<String, String> = mapOf("cloud_enabled" to "false")
    val config = ModelConfig(env.configValue, defaults, setOf("gemini-3.5-flash-lite", "gemini-3.8-flash", "gemini-4-hydrogen"))

    val gate = ModelGate(env.deviceControl, env.prefs) { config.deviceOption() }
    val ledger = HybridLedger(env.ledgerStore, env.clock)

    val router = HybridRouter(
        engine = env.engine,
        gate = gate,
        signal = env.signal,
        cloud = CloudSwitch { cloudHelpPasses() },
        clock = env.clock,
        listener = ledger,
    )

    data class SheetRequest(val payload: com.midknightltd.hybridkit.preview.Payload, val answer: CompletableDeferred<com.midknightltd.hybridkit.preview.Decision>)
    val sheetFlow = MutableStateFlow<SheetRequest?>(null)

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
        presenter = PreviewPresenter { payload ->
            val req = SheetRequest(payload, CompletableDeferred())
            sheetFlow.value = req
            try { req.answer.await() } finally { sheetFlow.value = null }
        },
    )

    val queue = CloudQueue(
        store = env.jobStore,
        policy = ExponentialBackoff(),
        models = { listOf("gemini-4-hydrogen", "gemini-3.5-flash-lite") },
        deviceId = env.deviceId,
        clock = env.clock,
    )

    init {
        router.register(Feature("F1_photo", Mode.PREFER_ON_DEVICE, { listOf("gemini-3.5-flash-lite") }))
        router.register(Feature("F2_line", Mode.PREFER_ON_DEVICE, { listOf("gemini-3.5-flash-lite") }))
        router.register(Feature("F3_note", Mode.PREFER_ON_DEVICE, { listOf("gemini-3.5-flash-lite") }))
        router.register(Feature("F4_booklet", Mode.ONLY_IN_CLOUD, { listOf("gemini-4-hydrogen") }))
        router.register(Feature("F5_page", Mode.ONLY_ON_DEVICE, { emptyList() }))
        router.register(Feature("F6_letter", Mode.PREFER_ON_DEVICE, { listOf("gemini-3.5-flash-lite") }))
        router.register(Feature("F7_room", Mode.PREFER_ON_DEVICE, { listOf("gemini-3.5-flash-lite") }))
        router.register(Feature("F8_price", Mode.PREFER_IN_CLOUD, { listOf("gemini-3.5-flash-lite", "gemini-3.8-flash") }))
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
    val signalWords: String get() = if (online) "Online" else "0 bars"
    val syncWords: String get() = when {
        !consent.syncOn -> "Saved here"
        waitingCount > 0 -> "$waitingCount waiting"
        else -> "All synced"
    }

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
        return c.cloudHelpOn && c.adult == "yes" && (c.currentCountry?.let { it in cloudCountries } ?: false)
    }

    suspend fun start() {
        gate.refresh()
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
        queue.runDue(true)
    }

    fun save(change: (Workspace) -> Workspace, vararg dirty: String): Boolean {
        val current = ws.value
        val changed = change(current)
        val next = changed.copy(unsynced = changed.unsynced + dirty)
        return try {
            env.store.saveWorkspace(next)
            ws.value = next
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
        val next = change(priv.value)
        return try {
            env.store.savePrivate(next)
            priv.value = next
            true
        } catch (e: Exception) {
            false
        }
    }

    // ---- account sync ----

    private val syncLock = Mutex()

    suspend fun syncNow() = syncLock.withLock {
        val signed = env.account.state.value as? SignInState.SignedIn ?: return@withLock
        val w = ws.value
        val done = mutableSetOf<String>()
        val problems = mutableMapOf<String, List<String>>()
        val order = listOf("claim", "room", "item", "rule_card", "card")
        for (key in w.unsynced.sortedBy { order.indexOf(it.substringBefore('/')) }) {
            when (val r = cloudRecord(signed.uid, key, w)) {
                null -> done += key
                is CloudRecord.Bad -> problems[key] = r.problems
                is CloudRecord.Ok -> if (env.account.write(r.path, r.data)) done += key
            }
        }
        problemsFlow.value = problems
        if (done.isNotEmpty()) {
            val next = ws.value.copy(unsynced = ws.value.unsynced - done)
            runCatching { env.store.saveWorkspace(next) }
            ws.value = next
        }
    }

    sealed interface CloudRecord {
        data class Ok(val path: String, val data: JsonObject) : CloudRecord
        data class Bad(val problems: List<String>) : CloudRecord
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
