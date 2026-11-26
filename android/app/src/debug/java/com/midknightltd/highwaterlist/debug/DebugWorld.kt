package com.midknightltd.highwaterlist.debug

import com.midknightltd.highwaterlist.data.Core
import com.midknightltd.highwaterlist.data.Env
import com.midknightltd.highwaterlist.data.LocalOnlyAccount
import com.midknightltd.highwaterlist.data.MemoryStore
import com.midknightltd.hybridkit.ai.ModelEngine
import com.midknightltd.hybridkit.base.SignInState
import com.midknightltd.hybridkit.core.Clock
import com.midknightltd.hybridkit.core.DeviceOption
import com.midknightltd.hybridkit.core.FixedSignal
import com.midknightltd.hybridkit.core.MemoryKeyValueStore
import com.midknightltd.hybridkit.fake.FakeAnswer
import com.midknightltd.hybridkit.fake.FakeEngine
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.gate.DeviceModelControl
import com.midknightltd.hybridkit.gate.DeviceStatus
import com.midknightltd.hybridkit.gate.DownloadEvent
import com.midknightltd.hybridkit.ledger.MemoryLedgerStore
import com.midknightltd.hybridkit.queue.MemoryJobStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

class FakeDeviceControl(var status: DeviceStatus = DeviceStatus.UNAVAILABLE, var name: String? = "nano-v4-full") : DeviceModelControl {
    var downloadPercents: List<Int> = listOf(25, 60, 100)
    var failStatusCheck = false
    override suspend fun status(option: DeviceOption): DeviceStatus {
        check(!failStatusCheck)
        return if (option == DeviceOption.PREVIEW) status else DeviceStatus.UNAVAILABLE
    }
    override fun download(option: DeviceOption): Flow<DownloadEvent> = flow {
        emit(DownloadEvent.Started(100))
        for (p in downloadPercents) emit(DownloadEvent.Progress(p.toLong()))
        status = DeviceStatus.AVAILABLE
        emit(DownloadEvent.Completed)
    }
    override suspend fun warmUp(option: DeviceOption) {}
    override suspend fun modelName(option: DeviceOption): String? = name
}

class StepClock(var ms: Long = 1_794_945_600_000L) : Clock {
    override fun nowMs(): Long = ms++
}

class DebugWorld(
    val scope: CoroutineScope,
    val device: FakeDeviceControl = FakeDeviceControl(),
    val world: FakeWorld = FakeWorld(),
    answers: List<FakeAnswer> = emptyList(),
    val config: MutableMap<String, String> = mutableMapOf("cloud_enabled" to "true"),
    online: Boolean = true,
    signedIn: Boolean = false,
    today: String = "2026-11-17",
    /** Tests only: a real file store in place of the memory one (the damaged file tests). */
    deviceStore: com.midknightltd.highwaterlist.data.DeviceStore? = null,
    /** Tests only: stands in for the kit's Firestore offline cache, so a test can see Delete my data clear it. */
    localCache: com.midknightltd.hybridkit.core.LocalCache? = null,
    /** Tests only: a real job file in place of the memory queue store (the Delete my data test). */
    jobStore: com.midknightltd.hybridkit.queue.JobStore? = null,
    /** Tests only: the folder that stands in for the app's cache folder (shared PDFs, copies, camera shots). */
    shareDir: java.io.File? = null,
    /** Tests only: stands in for the App Check token refresh, so a test can count it. */
    refreshAppCheck: (suspend () -> Unit)? = null,
    /** Tests only: wraps the fake engine, to answer as a phone model does. */
    wrapEngine: (ModelEngine) -> ModelEngine = { it },
) {
    val engine = FakeEngine(world, answers)
    val signal = FixedSignal(online)
    val store = MemoryStore()
    val account = LocalOnlyAccount(if (signedIn) SignInState.SignedIn("uid-test", null) else SignInState.NeedsSignal, acceptWrites = signedIn)
    val clock = StepClock()
    val env = Env(
        store = deviceStore ?: store,
        localCache = localCache,
        refreshAppCheck = refreshAppCheck,
        account = account,
        engine = wrapEngine(engine),
        deviceControl = device,
        prefs = MemoryKeyValueStore(),
        signal = signal,
        configValue = { config[it] },
        refreshConfig = { signal.online.value },
        ledgerStore = MemoryLedgerStore(),
        jobStore = jobStore ?: MemoryJobStore(),
        shareDir = shareDir,
        clock = clock,
        deviceId = "debug-device",
        scope = scope,
        today = { today },
    )
    val core = Core(env)
    fun setOnline(on: Boolean) = signal.set(on)
}
