package com.midknightltd.highwaterlist.data

import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.logic.TestShared
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Spec A R27, as web t15-offline-first.test.ts: the same item changed on two devices. Both versions are kept, nothing
 * is overwritten silently, and the person picks one (web Conflicts.tsx: Use this version, Use account version).
 */
@RunWith(RobolectricTestRunner::class)
class ConflictTest {
    @BeforeTest fun setUp() = TestShared.install()

    private class Setup(val w: DebugWorld, val key: String, val path: String)

    /** One synced Kettle; then the other phone renames it in the account and this phone renames it here. */
    private suspend fun TestScope.twoEdits(block: suspend (Setup) -> Unit) {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val w = DebugWorld(scope, online = true, signedIn = true)
        try {
            w.core.start()
            w.core.startClaim("2026-11-10", "hurricane", "USD", 2, "house")
            val room = w.core.rooms.first()
            val kettle = w.core.makeItem(room.id, "Kettle", confirmed = false)
            assertTrue(w.core.saveItem(kettle))
            w.core.syncNow()
            val path = w.account.written.keys.single { it.endsWith("/items/${kettle.id}") }
            val synced = w.account.written.getValue(path)
            val rev = synced.getValue("revision").jsonPrimitive.int
            w.account.written[path] = JsonObject(synced + mapOf("name" to JsonPrimitive("Kettle (other phone)"), "revision" to JsonPrimitive(rev + 1), "updated_at" to JsonPrimitive("2026-11-18T10:00:00.000Z")))
            assertTrue(w.core.saveItem(w.core.workspace.value.items.getValue(kettle.id).copy(name = "Kettle (this phone)")))
            w.core.syncNow()
            block(Setup(w, "item/${kettle.id}", path))
        } finally { scope.cancel() }
    }

    private fun name(o: JsonObject?) = o?.get("name")?.jsonPrimitive?.content

    @Test fun r27BothVersionsAreKeptAndTheConflictIsShown() = runTest {
        twoEdits { s ->
            assertEquals(setOf(s.key), s.w.core.conflicts.value, "the change is a conflict, not a silent wait")
            assertEquals("Kettle (other phone)", name(s.w.account.written[s.path]), "the account keeps the other phone's edit")
            assertEquals("Kettle (this phone)", s.w.core.workspace.value.items.values.single().name, "this phone keeps its edit")
        }
    }

    @Test fun r27UseThisVersionSendsThisPhonesEditOverTheAccountOne() = runTest {
        twoEdits { s ->
            val cloudRev = s.w.account.written.getValue(s.path).getValue("revision").jsonPrimitive.int
            s.w.core.keepMine(s.key)
            s.w.core.syncNow()
            assertEquals("Kettle (this phone)", name(s.w.account.written[s.path]))
            assertEquals(cloudRev + 1, s.w.account.written.getValue(s.path).getValue("revision").jsonPrimitive.int)
            assertEquals(emptySet(), s.w.core.conflicts.value)
            assertTrue(s.key !in s.w.core.workspace.value.unsynced, "nothing waits")
        }
    }

    @Test fun r27UseAccountVersionReplacesThisPhonesEdit() = runTest {
        twoEdits { s ->
            s.w.core.takeCloud(s.key)
            assertEquals("Kettle (other phone)", s.w.core.workspace.value.items.values.single().name)
            assertEquals(emptySet(), s.w.core.conflicts.value)
            assertTrue(s.key !in s.w.core.workspace.value.unsynced, "nothing waits")
            assertEquals("Kettle (other phone)", name(s.w.account.written[s.path]), "the account is unchanged")
        }
    }
}
