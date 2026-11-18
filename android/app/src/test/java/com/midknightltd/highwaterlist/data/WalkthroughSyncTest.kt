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
 * Judge walk H0 (web fix bb51f54): "Start my list" makes the claim and it syncs; the Walkthrough claim then goes over it
 * at the same id. The rules take that update only with the same created_at and revision plus one, so the walkthrough
 * claim keeps both, and its rooms and items reach the account too.
 */
@RunWith(RobolectricTestRunner::class)
class WalkthroughSyncTest {
    @BeforeTest fun setUp() = TestShared.install()

    @Test fun theWalkthroughOverASyncedClaimSyncs() = runTest {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val w = DebugWorld(scope, signedIn = true)
        try {
            w.core.start()
            w.core.startClaim("2026-11-17", "flood", "USD", 2, "house")
            w.core.syncNow()
            assertEquals(emptySet(), w.core.workspace.value.unsynced, "the first claim reaches the account")
            val first = w.core.workspace.value.claim!!
            assertTrue(w.core.loadWalkthrough(), "the walkthrough loads on an empty list")
            w.core.syncNow()
            val left = w.core.workspace.value.unsynced.map { it + " " + (w.core.syncProblems.value[it] ?: "") }.toSet()
            assertEquals(emptySet(), left, "every walkthrough row reaches the account")
            val c = w.core.workspace.value.claim!!
            assertEquals(first.createdAt, c.createdAt, "created_at never changes on an update")
            assertEquals(first.revision + 1, c.revision, "revision steps by one")
        } finally { scope.cancel() }
    }

    @Test fun theFakeAccountRefusesABadStep() = runTest {
        val a = LocalOnlyAccount(acceptWrites = true)
        val p = "users/u/claims/c"
        fun claim(rev: Int, created: String) = kotlinx.serialization.json.buildJsonObject {
            put("id", kotlinx.serialization.json.JsonPrimitive("c")); put("schema_version", kotlinx.serialization.json.JsonPrimitive(1))
            put("created_at", kotlinx.serialization.json.JsonPrimitive(created)); put("revision", kotlinx.serialization.json.JsonPrimitive(rev))
        }
        assertTrue(a.write(p, claim(1, "t1")))
        assertEquals(false, a.write(p, claim(1, "t2")), "a new created_at at revision 1 is refused (the H0 case)")
        assertEquals(false, a.write(p, claim(3, "t1")), "a jump of two is refused")
        assertTrue(a.write(p, claim(2, "t1")))
        assertEquals(false, a.write("users/u/claims/x/rooms/r", claim(1, "t1")), "a room with no claim is refused")
    }

    @Test fun roomsTheWalkthroughReplacedLeaveTheAccount() = runTest {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val w = DebugWorld(scope, signedIn = true)
        try {
            w.core.start()
            w.core.startClaim("2026-11-17", "flood", "USD", 2, "house")
            w.core.syncNow()
            assertTrue(w.core.loadWalkthrough())
            w.core.syncNow()
            val base = "users/uid-test/claims/${w.core.workspace.value.claim!!.id}"
            val cloudRooms = w.account.written.keys.filter { it.startsWith("$base/rooms/") }.map { it.substringAfterLast('/') }.toSet()
            assertEquals(w.core.workspace.value.rooms.keys, cloudRooms, "the account holds the rooms the phone holds, as web")
        } finally { scope.cancel() }
    }
}
