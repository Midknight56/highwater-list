package com.midknightltd.highwaterlist.data

import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.logic.TestShared
import com.midknightltd.hybridkit.telemetry.LoggedEvent
import kotlinx.coroutines.test.runTest
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Spec A 16.A9: each action logs <name>_start, then exactly one <name>_end with result success, failed, cancelled or
 * blocked, and only the listed parameters. The test world is strict: a name or value not in events.json throws.
 */
@RunWith(RobolectricTestRunner::class)
class ActionEventsTest {
    @BeforeTest fun setUp() = TestShared.install()

    private fun DebugWorld.pair(base: String): Pair<LoggedEvent, LoggedEvent> {
        val ev = core.telemetry.events.value
        val end = ev.last { it.name == "${base}_end" }
        val start = ev.last { it.name == "${base}_start" }
        assertTrue(ev.indexOf(start) < ev.indexOf(end), "$base: start comes before end")
        return start to end
    }

    private fun DebugWorld.result(base: String) = pair(base).second.params["result"]

    private fun DebugWorld.count(name: String) = core.telemetry.events.value.count { it.name == name }

    @Test fun claimCreateAndEdit() = runTest {
        val w = DebugWorld(backgroundScope)
        assertTrue(w.core.startClaim("2026-11-17", "flood", "USD", 2, "house"))
        assertEquals("success", w.result("claim_create"))
        assertEquals(1, w.count("claim_create_start"))
        assertTrue(w.core.updateClaim("2026-11-10", "wind", "apartment"))
        assertEquals("success", w.result("claim_edit"))
        // A second claim is refused: its end says so.
        assertTrue(!w.core.startClaim("2026-11-17", "flood", "USD", 2, "house"))
        assertEquals("failed", w.result("claim_create"))
        assertEquals(w.count("claim_create_start"), w.count("claim_create_end"), "every start has one end")
    }

    @Test fun roomChangeAddRenameMoveDelete() = runTest {
        val w = DebugWorld(backgroundScope)
        w.core.startClaim("2026-11-17", "flood", "USD", 2, "house")
        val attic = w.core.addRoom("Attic", "storage")!!
        assertEquals(mapOf<String, Any>("action" to "add", "result" to "success"), w.pair("room_change").second.params)
        assertEquals(mapOf<String, Any>("action" to "add"), w.pair("room_change").first.params)
        w.core.renameRoom(attic.id, "Loft")
        assertEquals("rename", w.pair("room_change").second.params["action"])
        w.core.moveRoom(attic.id, -1)
        assertEquals(mapOf<String, Any>("action" to "move", "result" to "success"), w.pair("room_change").second.params)
        val withItem = w.core.workspace.value.orderedRooms.first()
        w.core.saveItem(w.core.makeItem(withItem.id, "Lamp").copy(confirmed = true, damageState = "damaged"))
        w.core.deleteRoom(withItem.id)
        assertEquals(mapOf<String, Any>("action" to "delete", "result" to "blocked"), w.pair("room_change").second.params, "a room with items is refused")
        w.core.deleteRoom(attic.id)
        assertEquals("success", w.result("room_change"))
        assertEquals(w.count("room_change_start"), w.count("room_change_end"))
    }

    @Test fun itemChangeKeepDropDelete() = runTest {
        val w = DebugWorld(backgroundScope)
        w.core.startClaim("2026-11-17", "flood", "USD", 2, "house")
        val room = w.core.workspace.value.rooms.keys.first()
        val a = w.core.makeItem(room, "Lamp").copy(id = w.core.newId(), madeBy = "line", damageState = "damaged")
        val b = w.core.makeItem(room, "Rug").copy(id = w.core.newId(), madeBy = "photo", damageState = "damaged")
        w.core.saveItem(a); w.core.saveItem(b)
        w.core.keep(listOf(a.id))
        assertEquals(mapOf<String, Any>("action" to "keep", "made_by" to "line", "result" to "success"), w.pair("item_change").second.params)
        w.core.drop(listOf(b.id))
        assertEquals(mapOf<String, Any>("action" to "drop", "made_by" to "photo", "result" to "success"), w.pair("item_change").second.params)
        w.core.deleteItem(w.core.workspace.value.item(a.id)!!)
        assertEquals(mapOf<String, Any>("action" to "delete", "made_by" to "line", "result" to "success"), w.pair("item_change").second.params)
        // Old row events stay (spec 7d).
        assertEquals(1, w.count("item_keep"))
    }

    @Test fun photoAttachAndRemove() = runTest {
        val w = DebugWorld(backgroundScope)
        w.core.startClaim("2026-11-17", "flood", "USD", 2, "house")
        val room = w.core.workspace.value.rooms.keys.first()
        val p = w.core.addPhoto(ByteArray(64) { 1 }, room)
        assertEquals(mapOf<String, Any>("action" to "attach", "result" to "success"), w.pair("photo_action").second.params)
        w.core.deletePhoto(p.id)
        assertEquals(mapOf<String, Any>("action" to "remove", "result" to "success"), w.pair("photo_action").second.params)
    }

    @Test fun ruleActivateAndDeactivate() = runTest {
        val w = DebugWorld(backgroundScope)
        w.core.startClaim("2026-11-17", "flood", "USD", 2, "house")
        val card = RuleCard(id = w.core.newId(), kind = "deductible", title = "Deductible", quote = "Deductible 1000", createdAt = "x", updatedAt = "x")
        w.core.useRule(card)
        assertEquals(mapOf<String, Any>("action" to "activate", "kind" to "deductible"), w.pair("rule_change").first.params)
        w.core.notMine(w.core.cards.firstOrNull { it.id == card.id } ?: card)
        assertEquals("deactivate", w.pair("rule_change").second.params["action"])
        assertEquals(w.count("rule_change_start"), w.count("rule_change_end"))
    }

    @Test fun syncArchiveAndWalkthrough() = runTest {
        val w = DebugWorld(backgroundScope)
        w.core.setSync(true)
        assertEquals(mapOf<String, Any>("on" to "1", "result" to "success"), w.pair("sync_change").second.params)
        assertTrue(w.core.loadWalkthrough())
        assertEquals(mapOf<String, Any>("result" to "success"), w.pair("walkthrough").second.params)
        w.core.copyArchive()
        assertEquals(mapOf<String, Any>("action" to "save", "result" to "success"), w.pair("archive").second.params)
    }
}
