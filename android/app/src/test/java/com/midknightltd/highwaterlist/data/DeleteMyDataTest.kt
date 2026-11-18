package com.midknightltd.highwaterlist.data

import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.logic.TestShared
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.BeforeTest
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Delete my data with the cloud copy (16.A4), the same steps in the same order as web (app/account.ts deleteData):
 * each claim's items, rooms, cards and jobs, read again from the server until none are left, then the claim, a read
 * that no claim is left, the sign in, and only then the phone copy. Before 18 Nov the phone cleared only itself while
 * the screen said "In your account: the synced list" would go too.
 */
@RunWith(RobolectricTestRunner::class)
class DeleteMyDataTest {
    @BeforeTest fun setUp() = TestShared.install()

    private suspend fun TestScope.synced(): DebugWorld {
        val w = DebugWorld(backgroundScope, signedIn = true)
        w.core.start()
        w.core.startClaim("2026-11-17", "flood", "USD", 2, "house")
        val room = w.core.workspace.value.orderedRooms.first().id
        w.core.saveItem(w.core.makeItem(room, "Leather sofa").copy(damageState = "damaged"))
        w.core.syncNow()
        assertTrue(w.account.written.keys.any { "/items/" in it }, "the account holds items before the delete")
        return w
    }

    @Test fun aRefusedMarkerGetsAFreshSessionAndOneMoreTry() = runTest {
        val w = synced()
        w.account.staleSession = true
        assertTrue(w.core.deleteMyData(cloud = true), "the delete heals in the same app run, with no restart")
        assertEquals(1, w.account.refreshes, "one fresh session, then the marker again")
        assertTrue(w.account.userDeleted)
        assertNull(w.core.workspace.value.claim)
    }

    @Test fun theCloudCopyGoesInWebsOrderThenTheSignInThenThePhone() = runTest {
        val w = synced()
        val before = w.account.log.size
        assertTrue(w.core.deleteMyData(cloud = true))
        assertEquals(setOf("users/uid-test/deletion/marker"), w.account.written.keys.filter { it.startsWith("users/uid-test/") }.toSet(), "only the marker is left in the account")
        assertTrue(w.account.userDeleted, "the sign in is deleted")
        assertNull(w.core.workspace.value.claim, "the phone copy is cleared")
        val kinds = w.account.log.drop(before).filter { it.op == "delete" }.map { it.path.split('/').let { p -> if (p.size == 4) "claim" else p[4] } }
        assertEquals(listOf("items", "rooms", "claim"), kinds.distinct(), "items, then rooms, then the claim")
    }

    @Test fun theMarkerIsTheFirstWriteOnceAndAfterItNoRecordCanBeWrittenBack() = runTest {
        val w = synced()
        val before = w.account.log.size
        w.account.refuseUserDelete = true
        assertFalse(w.core.deleteMyData(cloud = true), "the sign in delete is refused")
        val steps = w.account.log.drop(before)
        assertEquals("set users/uid-test/deletion/marker", steps.first().let { "${it.op} ${it.path}" }, "the marker goes first")
        // Another phone of the same account writes its claim back: the rules refuse it after the marker.
        assertFalse(w.account.write("users/uid-test/claims/${w.core.workspace.value.claim!!.id}", kotlinx.serialization.json.JsonObject(emptyMap())))
        w.account.refuseUserDelete = false
        val again = w.account.log.size
        assertTrue(w.core.deleteMyData(cloud = true))
        assertTrue(w.account.log.drop(again).none { it.path.endsWith("/deletion/marker") }, "the marker is made once")
        assertTrue(w.account.userDeleted)
    }

    @Test fun aFailedStepKeepsTheSignInAndThePhoneCopy() = runTest {
        val w = synced()
        w.account.acceptWrites = false
        assertFalse(w.core.deleteMyData(cloud = true))
        assertFalse(w.account.userDeleted)
        assertNotNull(w.core.workspace.value.claim, "the phone copy stays, so Try again can finish the job")
    }

    @Test fun withNoSignalTheCloudDeleteDoesNotStart() = runTest {
        val w = DebugWorld(backgroundScope, signedIn = true, online = false)
        w.core.start()
        w.core.startClaim("2026-11-17", "flood", "USD", 2, "house")
        assertFalse(w.core.deleteMyData(cloud = true))
        assertNotNull(w.core.workspace.value.claim)
        assertTrue(w.core.deleteMyData(cloud = false), "Delete local copy works with no signal")
        assertNull(w.core.workspace.value.claim)
    }
}
