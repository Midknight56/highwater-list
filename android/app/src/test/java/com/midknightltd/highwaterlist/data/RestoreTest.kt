package com.midknightltd.highwaterlist.data

import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.logic.TestShared
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayInputStream
import java.io.InputStream
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * 16.A8 "Save a copy" and "Open a saved copy", as web restore.test.ts: the copy carries the records, the personal
 * page and the photos with their hashes; it lands as a new older list; opening it keeps the list in use as an older
 * list; a changed, foreign or too big file changes nothing; consent stays with the device. The real file store is used.
 */
@RunWith(RobolectricTestRunner::class)
class RestoreTest {
    @get:Rule val tmp = TemporaryFolder()

    @BeforeTest fun setUp() = TestShared.install()

    private val photo = ByteArray(300) { (it % 7).toByte() }

    private suspend fun world(): DebugWorld {
        val w = DebugWorld(kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined), deviceStore = FileStore(tmp.newFolder()))
        w.core.start()
        assertTrue(w.core.startClaim("2026-11-01", "flood", "USD", 2, "house"))
        val room = w.core.workspace.value.orderedRooms.first()
        w.core.saveItem(w.core.makeItem(room.id, "Lamp").copy(confirmed = true, damageState = "damaged"))
        w.core.saveItem(w.core.makeItem(room.id, "Chair").copy(confirmed = true, damageState = "destroyed"))
        w.core.addPhoto(photo, room.id)
        return w
    }

    private fun DebugWorld.restore(bytes: ByteArray) = core.restoreCopy(bytes.size.toLong()) { ByteArrayInputStream(bytes) }
    private fun DebugWorld.names() = core.workspace.value.items.values.map { it.name }.sorted()

    @Test fun roundTripSaveDeleteRestoreOpenGivesTheSameRecordsAndPhotos() = runTest {
        val w = world()
        val before = w.core.workspace.value
        val copy = w.core.copyArchive()
        val json = Json.parseToJsonElement(String(copy)).jsonObject
        assertFalse("consent" in json, "a copy never holds a yes")
        assertEquals(1, json.getValue("photos").jsonArray.size)

        assertTrue(w.core.deleteMyData(cloud = false))
        assertEquals(emptyList(), w.names())
        w.core.grantText(FeatureIds.F2)

        val r = w.restore(copy)
        assertIs<RestoreOut.Ready>(r)
        assertEquals(2, r.items)
        assertEquals(mapOf("ok" to "1"), w.core.telemetry.events.value.last { it.name == "restore_end" }.params)
        assertEquals(emptyList(), w.names(), "it lands as an older list; the list in use is not touched")
        assertTrue(w.core.olderLists().any { it.name == r.name })

        assertTrue(w.core.openOlderList(r.name))
        val after = w.core.workspace.value
        assertEquals(before.items, after.items)
        assertEquals(before.rooms.values.map { it.name }, after.rooms.values.map { it.name })
        assertEquals(before.claim?.lossDate, after.claim?.lossDate)
        val p = after.photos.values.single()
        assertContentEquals(photo, w.env.store.getFile(p.originalFile))
        assertTrue(FeatureIds.F2 in w.core.consent.textFeatures, "the device's yes stays")
        assertTrue(w.core.olderLists().any { it.items == 0 }, "the emptied list in use was kept, not overwritten")
    }

    @Test fun openingAnOlderListKeepsTheListInUse() = runTest {
        val w = world()
        val r = w.restore(w.core.copyArchive()) as RestoreOut.Ready
        w.core.saveItem(w.core.makeItem(w.core.workspace.value.orderedRooms.first().id, "Rug").copy(confirmed = true, damageState = "missing"))
        val now = w.names()
        assertTrue(w.core.openOlderList(r.name))
        assertEquals(listOf("Chair", "Lamp"), w.names())
        val kept = w.core.olderLists().single { it.items == now.size }
        assertTrue(w.core.openOlderList(kept.name))
        assertEquals(now, w.names())
    }

    @Test fun aChangedPhotoAPathTrickAForeignFileAndATooBigFileChangeNothing() = runTest {
        val w = world()
        val good = Json.parseToJsonElement(String(w.core.copyArchive())).jsonObject
        fun withPhoto(change: (JsonObject) -> JsonObject): ByteArray {
            val ph = good.getValue("photos").jsonArray.first().jsonObject
            return JsonObject(good + ("photos" to kotlinx.serialization.json.JsonArray(listOf(change(ph))))).toString().toByteArray()
        }
        val changed = withPhoto { JsonObject(it + ("original" to JsonPrimitive(android.util.Base64.encodeToString("other".toByteArray(), android.util.Base64.NO_WRAP)))) }
        val trick = withPhoto { ph ->
            val meta = ph.getValue("meta").jsonObject
            JsonObject(ph + ("meta" to JsonObject(meta + ("thumb_file" to JsonPrimitive("thumbs/../../local/private.jpg")))))
        }
        val oldVersion = JsonObject(good + ("version" to JsonPrimitive(1))).toString().toByteArray()
        val before = w.core.olderLists().size
        val files = w.env.store.let { (it as FileStore) }.archiveLists()
        for (bad in listOf(changed, trick, oldVersion, """{"format":"something-else"}""".toByteArray(), "{not json".toByteArray())) {
            assertEquals(RestoreOut.Bad, w.restore(bad))
        }
        var opened = false
        val huge = w.core.restoreCopy(COPY_MAX_BYTES + 1) { opened = true; InputStream.nullInputStream() }
        assertEquals(RestoreOut.TooBig, huge)
        assertFalse(opened, "a too big file is never opened")
        assertEquals(before, w.core.olderLists().size)
        assertEquals(files, (w.env.store as FileStore).archiveLists())
        assertEquals(mapOf("ok" to "0"), w.core.telemetry.events.value.last { it.name == "restore_end" }.params)
    }
}
