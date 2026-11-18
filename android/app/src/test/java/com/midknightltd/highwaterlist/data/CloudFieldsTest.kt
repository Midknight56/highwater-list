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
 * What goes to Firestore must pass firebase/firestore.rules. Seen on the emulator, 18 Nov: times went up as Timestamps,
 * the rules' ts(v) needs "v is string", and every claim, room and item write was refused while the chip said
 * "All synced".
 */
@RunWith(RobolectricTestRunner::class)
class CloudFieldsTest {
    @BeforeTest fun setUp() = TestShared.install()

    private val ts = Regex("""^[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}[.][0-9]{3}Z$""")

    @Test fun timesGoUpAsTheTextTheRulesCheck() = runTest {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val w = DebugWorld(scope, signedIn = true)
        try {
            w.core.start()
            w.core.startClaim("2026-11-17", "flood", "USD", 2, "house")
            assertTrue(w.core.saveItem(w.core.makeItem(w.core.workspace.value.orderedRooms.first().id, "Chair", confirmed = false)), "the Chair is saved")
            val keys = w.core.workspace.value.unsynced.toList()
            assertTrue(keys.any { it.startsWith("item/") } && keys.size >= 3, "a claim, rooms and an item: $keys")
            for (k in keys) {
                val r = w.core.cloudRecord("uid", k) as Core.CloudRecord.Ok
                val f = cloudFields(r.data)
                for (t in listOf("created_at", "updated_at")) {
                    val v = f[t]
                    assertTrue(v is String && ts.matches(v), "$k $t must be ISO text, was ${v?.javaClass?.simpleName} $v")
                }
                assertTrue(f["revision"] is Long, "$k revision stays a whole number")
                assertTrue(f["schema_version"] is Long, "$k schema_version stays a whole number")
            }
        } finally { scope.cancel() }
    }

    @Test fun theChipFollowsTheUnsentRowsAsWeb() {
        TestShared.install()
        assertEquals("All synced", syncChipWords(syncOn = true, signedIn = true, waiting = 0))
        assertEquals("7 waiting", syncChipWords(syncOn = true, signedIn = true, waiting = 7), "a refused write is not synced")
        assertEquals("3 waiting", syncChipWords(syncOn = true, signedIn = false, waiting = 3))
        assertEquals("Saved here", syncChipWords(syncOn = true, signedIn = false, waiting = 0))
        assertEquals("Saved here", syncChipWords(syncOn = false, signedIn = true, waiting = 5))
    }

    @Test fun refusedWritesKeepTheChipWaiting() = runTest {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val w = DebugWorld(scope, signedIn = true)
        try {
            w.core.start()
            w.account.acceptWrites = false
            w.core.startClaim("2026-11-17", "flood", "USD", 2, "house")
            w.core.syncNow()
            assertTrue(w.core.syncWords.endsWith("waiting"), "refused rows wait: ${w.core.syncWords}")
        } finally { scope.cancel() }
    }
}
