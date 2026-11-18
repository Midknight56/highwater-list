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
 * As web (web/src/ai/consent.ts: a new consent has sync_on true): a new list syncs to the person's own account, which
 * the tour promises ("Your list is saved to your account."). Turning it off stays in More.
 */
@RunWith(RobolectricTestRunner::class)
class SyncDefaultTest {
    @BeforeTest fun setUp() = TestShared.install()

    @Test fun aNewListSyncsToTheAccount() = runTest {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val w = DebugWorld(scope, signedIn = true)
        try {
            w.core.start()
            assertTrue(w.core.consent.syncOn, "a new install has Sync my list on, as web")
            assertEquals(true, w.core.privateData.value.consent?.syncOn, "the saved record the screens read says on too")
            w.core.startClaim("2026-11-17", "flood", "USD", 2, "house")
            val room = w.core.workspace.value.orderedRooms.first().id
            assertTrue(w.core.saveItem(w.core.makeItem(room, "Chair", confirmed = false)), "the Chair is saved")
            val chair = w.core.items.single { it.name == "Chair" }
            w.core.syncNow()
            assertEquals(emptySet(), w.core.workspace.value.unsynced.map { it.substringBefore("/") + " " + (w.core.syncProblems.value[it] ?: "") }.toSet(), "the rows reach the account")
            assertEquals("All synced", w.core.syncWords)
            assertTrue(w.account.written.keys.any { it.endsWith("/items/${chair.id}") }, "the Chair reaches the account")
        } finally { scope.cancel() }
    }

    @Test fun offStaysOff() = runTest {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val w = DebugWorld(scope)
        try {
            w.core.start()
            w.core.setSync(false)
            w.core.startClaim("2026-11-17", "flood", "USD", 2, "house")
            assertEquals("Saved here", w.core.syncWords)
            assertTrue(w.core.waitingCount > 0, "with sync off nothing is sent")
        } finally { scope.cancel() }
    }
}
