package com.midknightltd.highwaterlist.data

import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.logic.TestShared
import com.midknightltd.hybridkit.telemetry.LoggedEvent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Android logs the same events as web, with web's values, kept on this device only and cleared by Delete my data.
 * The world is strict: an event or value not in shared/tables/events.json throws, so every test here also checks values.
 */
@RunWith(RobolectricTestRunner::class)
class EventsTest {
    @BeforeTest fun setUp() = TestShared.install()

    private fun DebugWorld.names() = core.telemetry.events.value.map { it.name }
    private fun DebugWorld.last(name: String): LoggedEvent = core.telemetry.events.value.last { it.name == name }

    @Test fun startingAClaimAndAddingARoomLogTheirEvents() = runTest {
        val w = DebugWorld(backgroundScope)
        assertTrue(w.core.startClaim("2026-11-17", "flood", "USD", 2, "apartment"))
        assertEquals(mapOf<String, Any>("cause" to "flood", "home_kind" to "apartment"), w.last("claim_create").params)
        w.core.addRoom("Attic", "storage")
        assertEquals(mapOf<String, Any>("kind" to "storage"), w.last("room_add").params)
    }

    @Test fun keepDropAndDeleteLogWhoMadeTheItem() = runTest {
        val w = DebugWorld(backgroundScope)
        w.core.startClaim("2026-11-17", "flood", "USD", 2, "house")
        val room = w.core.workspace.value.rooms.keys.first()
        val a = w.core.makeItem(room, "Lamp").copy(id = w.core.newId(), madeBy = "line", damageState = "damaged")
        val b = w.core.makeItem(room, "Rug").copy(id = w.core.newId(), madeBy = "photo", damageState = "damaged")
        val c = w.core.makeItem(room, "Desk").copy(id = w.core.newId(), madeBy = "manual", confirmed = true, damageState = "damaged")
        listOf(a, b, c).forEach { assertTrue(w.core.saveItem(it), "saved ${it.name}: ${w.core.itemErrors(it)}") }
        w.core.keep(listOf(a.id))
        w.core.drop(listOf(b.id))
        w.core.deleteItem(c)
        assertEquals("line", w.last("item_keep").params["made_by"])
        assertEquals("photo", w.last("item_drop").params["made_by"])
        assertEquals("manual", w.last("item_delete").params["made_by"])
    }

    @Test fun theSwitchesAndTheWalkthroughLogTheirEvents() = runTest {
        val w = DebugWorld(backgroundScope)
        w.core.setCloudHelp(true)
        w.core.setSync(false)
        assertTrue(w.core.loadWalkthrough())
        // The 16.A9 pairs (sync_change, walkthrough) are checked in ActionEventsTest.
        assertEquals(listOf("cloud_switch", "sync_switch", "walkthrough_load_end"), w.names().filter { !it.endsWith("_start") && !it.startsWith("sync_change") && !it.startsWith("walkthrough_end") && it != "walkthrough_end" })
        assertEquals("1", w.last("cloud_switch").params["on"])
        assertEquals("0", w.last("sync_switch").params["on"])
    }

    @Test fun deleteMyDataClearsTheKeptEvents() = runTest {
        val w = DebugWorld(backgroundScope)
        w.core.startClaim("2026-11-17", "flood", "USD", 2, "house")
        assertTrue(w.names().isNotEmpty())
        w.core.deleteAllData()
        assertTrue(w.core.telemetry.events.value.isEmpty(), "nothing is kept after Delete my data")
    }

    /** Every event in the shared table is logged somewhere in the Android app (16.A9 pairs count through logged()). */
    @Test fun everyEventInTheTableIsLogged() {
        val events = Json.parseToJsonElement(com.midknightltd.highwaterlist.logic.Shared.text("tables/events.json")).jsonObject.keys
        val src = File("src/main/java").walkTopDown().filter { it.extension == "kt" }.joinToString(" ") { it.readText() }
        val literal = Regex("\"([a-z_]+)\"").findAll(src).map { it.groupValues[1] }.toSet()
        val pairs = Regex("""logged\(\s*"([a-z_]+)"""").findAll(src).flatMap { listOf(it.groupValues[1] + "_start", it.groupValues[1] + "_end") }.toSet()
        // restore_start and restore_end come with the restore of a saved copy (16.A8), the next branch.
        val missing = events - literal - pairs - setOf("restore_start", "restore_end")
        assertEquals(emptySet(), missing, "events the Android app never logs")
    }

    @Test fun androidLogsOnlyEventsWebLogs() {
        val events = Json.parseToJsonElement(com.midknightltd.highwaterlist.logic.Shared.text("tables/events.json")).jsonObject.keys
        val logged = Regex("""telemetry\.log\(\s*"([a-z_]+)"""")
        val ternary = Regex("""telemetry\.log\(\s*if \([^)]*\)\s*"([a-z_]+)"\s*else\s*"([a-z_]+)"""")
        fun names(dir: File, exts: Set<String>, re: List<Regex>) = dir.walkTopDown().filter { it.extension in exts }
            .flatMap { f -> re.flatMap { r -> r.findAll(f.readText()).flatMap { m -> m.groupValues.drop(1) } } }.toSet()
        // 16.A9 helpers name the base once and log base_start and base_end.
        fun pairs(dir: File, exts: Set<String>, r: Regex) = dir.walkTopDown().filter { it.extension in exts }
            .flatMap { f -> r.findAll(f.readText()).flatMap { m -> listOf(m.groupValues[1] + "_start", m.groupValues[1] + "_end") } }.toSet()
        val android = names(File("src/main/java"), setOf("kt"), listOf(logged, ternary)) + pairs(File("src/main/java"), setOf("kt"), Regex("""logged\(\s*"([a-z_]+)""""))
        val web = names(File("../../web/src"), setOf("ts", "tsx"), listOf(
            Regex("""telemetry\.log\('([a-z_]+)'"""),
            Regex("""telemetry\.log\([^?]*\?\s*'([a-z_]+)'\s*:\s*'([a-z_]+)'"""),
        ))
        val webAll = web + pairs(File("../../web/src"), setOf("ts", "tsx"), Regex("""\bact\('([a-z_]+)'"""))
        assertTrue(android.isNotEmpty() && web.isNotEmpty())
        assertEquals(emptySet(), android - events, "every Android event is in the shared table")
        assertEquals(emptySet(), android - webAll, "Android logs no event web does not log")
        assertEquals(emptySet(), (webAll - android).filter { it.contains("_change_") || it.startsWith("claim_") || it.startsWith("archive_") || it.startsWith("walkthrough_") || it.startsWith("job_action_") || it.startsWith("photo_action_") }.toSet(), "web logs no 16.A9 event Android does not log")
    }
}
