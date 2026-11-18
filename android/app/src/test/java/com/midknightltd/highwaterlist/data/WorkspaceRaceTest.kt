package com.midknightltd.highwaterlist.data

import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.logic.TestShared
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * The sync runs on a background thread (Dispatchers.Default) and the screens save on theirs. A room saved while the
 * sync writes its last step must not be lost, in memory or in the device file (same fault as Chalk, found by its lane).
 */
@RunWith(RobolectricTestRunner::class)
class WorkspaceRaceTest {
    @BeforeTest fun setUp() = TestShared.install()

    @Test fun aRoomSavedDuringTheSyncWriteIsKept() = runTest {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val w = DebugWorld(scope, signedIn = true)
        try {
            w.core.start()
            w.core.setSync(false)
            w.core.startClaim("2026-11-17", "flood", "USD", 2, "house")
            val before = w.core.workspace.value.unsynced.size
            var other: Thread? = null
            var otherError: Throwable? = null
            var saved: Any? = null
            w.store.onSave = { next ->
                if (other == null && next.unsynced.size < before) {
                    other = Thread { saved = runCatching { w.core.addRoom("Saved meanwhile") }.onFailure { otherError = it }.getOrNull() }.also { it.start() }
                    Thread.sleep(500)
                }
            }
            w.core.syncNow()
            other!!.join(5000)
            w.store.onSave = null
            assertTrue(otherError == null, "the other save threw: $otherError")
            val names = w.core.workspace.value.rooms.values.map { it.name }
            assertTrue("Saved meanwhile" in names, "in memory: $names (save answered $saved)")
            assertTrue(w.store.workspace.rooms.values.any { it.name == "Saved meanwhile" }, "in the device file")
        } finally { scope.cancel() }
    }
}
