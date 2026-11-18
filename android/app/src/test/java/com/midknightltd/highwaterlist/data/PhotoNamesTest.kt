package com.midknightltd.highwaterlist.data

import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.logic.TestShared
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Photo file names follow the shared contract (local/photo.schema.json): originals/<id>.<ext>, photos/<id>.jpg,
 * thumbs/<id>.jpg, as web and iPhone. Photos saved under the old names (photos/<id>.jpg, photos/<id>_thumb.jpg) move
 * once at start, crash safe, with equal bytes. The real file store is used.
 */
@RunWith(RobolectricTestRunner::class)
class PhotoNamesTest {
    @get:Rule val tmp = TemporaryFolder()

    @BeforeTest fun setUp() = TestShared.install()

    private val bytes = ByteArray(200) { (it % 11).toByte() }
    private val thumb = byteArrayOf(4, 5, 6)

    private suspend fun world(dir: java.io.File = tmp.newFolder()): DebugWorld {
        val w = DebugWorld(CoroutineScope(Dispatchers.Unconfined), deviceStore = FileStore(dir))
        w.core.start()
        if (w.core.workspace.value.claim == null) assertTrue(w.core.startClaim("2026-11-01", "flood", "USD", 2, "house"))
        return w
    }

    private fun DebugWorld.schemaOk(p: PhotoRec) = core.guard.check("local/photo.schema.json", StoreJson.encodeToJsonElement(PhotoRec.serializer(), p))

    /** A photo as this app saved it before 18 Nov 2026. */
    private fun DebugWorld.plantOld(): PhotoRec {
        val room = core.workspace.value.orderedRooms.first()
        val sha = java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        val p = PhotoRec(id = java.util.UUID.randomUUID().toString(), roomId = room.id, originalFile = "", originalMime = "image/jpeg", originalBytes = bytes.size.toLong(),
            originalSha256 = sha, file = "", thumbFile = "", width = 4, height = 4, takenAt = "2026-11-18T10:00:00.000Z", sharedCrop = false).oldNamed()
        env.store.putFile(p.file, bytes)
        env.store.putFile(p.thumbFile, thumb)
        assertTrue(core.save({ it.copy(photos = it.photos + (p.id to p)) }, "photo/${p.id}"))
        return p
    }

    @Test fun aNewPhotoRowPassesTheSharedPhotoSchema() = runTest {
        val w = world()
        val p = w.core.addPhoto(bytes, w.core.workspace.value.orderedRooms.first().id, mime = "image/png")
        assertEquals(emptyList(), w.schemaOk(p).errors)
        assertEquals(listOf("originals/${p.id}.png", "photos/${p.id}.jpg", "thumbs/${p.id}.jpg"), listOf(p.originalFile, p.file, p.thumbFile))
        assertContentEquals(bytes, w.env.store.getFile(p.originalFile))
        assertTrue(w.core.workspace.value.photos.values.all { w.schemaOk(it).errors.isEmpty() })
    }

    @Test fun oldNamesMoveAtStartWithEqualBytesAndTheOldFilesGo() = runTest {
        val dir = tmp.newFolder()
        val w = world(dir)
        val old = w.plantOld()
        // The next start of the app on the same folder.
        val w2 = world(dir)
        val p = w2.core.workspace.value.photos.getValue(old.id)
        assertEquals(listOf("originals/${p.id}.jpg", "photos/${p.id}.jpg", "thumbs/${p.id}.jpg"), listOf(p.originalFile, p.file, p.thumbFile))
        assertEquals(emptyList(), w2.schemaOk(p).errors)
        assertContentEquals(bytes, w2.env.store.getFile(p.originalFile))
        assertContentEquals(bytes, w2.env.store.getFile(p.file))
        assertContentEquals(thumb, w2.env.store.getFile(p.thumbFile))
        assertNull(w2.env.store.getFile(old.thumbFile))
        assertEquals(0, w2.core.movePhotoNames())
    }

    @Test fun aMoveCutShortFinishesOnTheNextStart() = runTest {
        val w = world()
        val old = w.plantOld()
        // Cut after the first copy: one new file written, the row still old.
        w.env.store.putFile("originals/${old.id}.jpg", bytes)
        assertEquals(1, w.core.movePhotoNames())
        val p = w.core.workspace.value.photos.getValue(old.id)
        assertContentEquals(thumb, w.env.store.getFile(p.thumbFile))
        assertNull(w.env.store.getFile(old.thumbFile))

        // Cut after the row changed, before the old file went: the old file is removed next time.
        w.env.store.putFile(old.thumbFile, thumb)
        assertEquals(0, w.core.movePhotoNames())
        assertNull(w.env.store.getFile(old.thumbFile))
        assertContentEquals(thumb, w.env.store.getFile(p.thumbFile))
    }
}
