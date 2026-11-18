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
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Spec A T15, offline first run: with no network make a claim, 2 rooms and 5 rows; go online; the app is killed after
 * the cloud writes land and before the journal is cleared on the device; start again. The account holds exactly
 * 1 claim, 2 rooms and 5 rows, the journal shows 0 waiting, and no row is doubled.
 */
@RunWith(RobolectricTestRunner::class)
class OfflineFirstRunTest {
    @BeforeTest fun setUp() = TestShared.install()

    @Test fun t15OneClaimTwoRoomsFiveRowsReachTheAccountOnceAndAKillAfterTheWriteDoublesNothing() = runTest {
        val disk = MemoryStore()
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val first = DebugWorld(scope, online = false, signedIn = true, deviceStore = disk)
        val cloud: Map<String, kotlinx.serialization.json.JsonObject>
        try {
            first.core.start()
            first.core.startClaim("2026-11-10", "hurricane", "USD", 2, "house")
            // A new claim starts with the default rooms; the person keeps two.
            for (r in first.core.rooms.drop(2)) first.core.deleteRoom(r.id)
            assertEquals(2, first.core.rooms.size)
            val (k, b) = first.core.rooms
            for (n in listOf("Kettle", "Toaster", "Plate")) assertTrue(first.core.saveItem(first.core.makeItem(k.id, n, confirmed = false)))
            for (n in listOf("Lamp", "Bed")) assertTrue(first.core.saveItem(first.core.makeItem(b.id, n, confirmed = false)))
            assertEquals(0, first.account.written.size, "nothing goes up offline")
            val waiting = disk.workspace.unsynced.size
            assertTrue(waiting >= 8, "the claim, 2 rooms and 5 rows wait in the journal: ${disk.workspace.unsynced} rooms=${first.core.rooms.map { it.name }} items=${first.core.items.size}")

            first.setOnline(true)
            // The kill: every cloud write lands, then the journal clear never reaches the disk.
            disk.failWrites = true
            first.core.syncNow()
            disk.failWrites = false
            assertEquals(8, first.account.written.size, "all 8 writes landed")
            assertEquals(waiting, disk.workspace.unsynced.size, "the journal on disk still holds every row")
            cloud = first.account.written.toMap()
        } finally { scope.cancel() }

        // Start again from the same disk; the account still holds what was written.
        val scope2 = CoroutineScope(coroutineContext + SupervisorJob())
        val again = DebugWorld(scope2, online = true, signedIn = true, deviceStore = disk)
        try {
            again.account.written.putAll(cloud)
            again.core.start()
            again.core.syncNow()
            val kinds = again.account.written.keys.map { it.split('/').getOrNull(4) ?: "claim" }
            assertEquals(1, kinds.count { it == "claim" }, "1 claim: ${again.account.written.keys}")
            assertEquals(2, kinds.count { it == "rooms" }, "2 rooms")
            assertEquals(5, kinds.count { it == "items" }, "5 rows")
            assertEquals(emptySet(), again.core.workspace.value.unsynced.map { "$it ${again.core.syncProblems.value[it] ?: ""}" }.toSet(), "the journal shows 0 waiting")
            assertEquals(emptySet(), disk.workspace.unsynced, "and on disk")
            assertEquals(cloud, again.account.written, "no row changed or doubled")
        } finally { scope2.cancel() }
    }
}
