package com.midknightltd.highwaterlist.ui

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.midknightltd.highwaterlist.data.addPhoto
import com.midknightltd.highwaterlist.data.saveItem
import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.debug.FakeDeviceControl
import com.midknightltd.highwaterlist.logic.TestShared
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.gate.DeviceStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayOutputStream
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Photos are real on Android as on web: the stored picture is shown, its date is its own, delete and share do their job. */
@RunWith(RobolectricTestRunner::class)
class PhotoTest {
    @get:Rule val rule = createComposeRule()

    @Before fun setUp() { TestShared.install() }

    private fun world(): DebugWorld {
        val w = DebugWorld(
            CoroutineScope(SupervisorJob() + Dispatchers.Main),
            device = FakeDeviceControl(DeviceStatus.AVAILABLE),
            world = FakeWorld(deviceAvailable = true),
        )
        runBlocking { w.core.start() }
        Seed.populated(w.core)
        return w
    }

    private fun jpeg(wide: Int = 800, high: Int = 600): ByteArray =
        ByteArrayOutputStream().also { Bitmap.createBitmap(wide, high, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()

    private fun show(w: DebugWorld, screen: Screen, share: ((Intent) -> Unit)? = null, original: (() -> ByteArray?)? = null) {
        rule.setContent {
            CompositionLocalProvider(
                LocalPhotoSource provides { toPicked(Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888)) },
                LocalShareHook provides share,
                LocalOriginalSource provides original,
                LocalShareUri provides { ctx, f -> android.net.Uri.parse("content://${ctx.packageName}.camera/export/${f.name}") },
            ) { HighwaterListApp(core = w.core, initialScreen = screen) }
        }
        rule.waitForIdle()
    }

    private fun tap(tag: String) {
        rule.onNodeWithTag(tag, useUnmergedTree = true).scrollToIfScrolls().performClick()
        rule.waitForIdle()
    }

    /** One seeded item linked to a new photo taken on a known day. */
    private fun linked(w: DebugWorld): Pair<String, String> {
        val item = w.core.workspace.value.items.values.first { it.confirmed }
        val p = w.core.addPhoto(jpeg(), item.roomId)
        val dated = p.copy(takenAt = "2026-03-05T10:00:00.000Z")
        w.core.save({ it.copy(photos = it.photos + (p.id to dated)) })
        w.core.saveItem(item.copy(photoIds = listOf(p.id)))
        return item.id to p.id
    }

    @Test fun addPhotoWritesTheWebThumbnail() {
        val w = world()
        val p = w.core.addPhoto(jpeg(800, 600), w.core.workspace.value.rooms.keys.first())
        val thumb = assertNotNull(w.core.env.store.getFile(p.thumbFile), "a thumbnail file is written")
        val bm = BitmapFactory.decodeByteArray(thumb, 0, thumb.size)
        assertEquals(240, maxOf(bm.width, bm.height), "longest side 240 px, as web")
    }

    @Test fun theRoomRowShowsTheStoredPhoto() {
        val w = world()
        val (itemId, _) = linked(w)
        val roomId = w.core.workspace.value.items.getValue(itemId).roomId
        show(w, Screen.RoomDetail(roomId))
        rule.waitUntil(3000) { rule.onAllNodesWithTag("thumb-photo", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithTag("thumb-photo", useUnmergedTree = true).assertCountEquals(1)
    }

    @Test fun theItemScreenAddsAPhotoAndSavesTheLink() {
        val w = world()
        val item = w.core.workspace.value.items.values.first { it.confirmed && it.photoIds.isEmpty() }
        show(w, Screen.ItemDetail(item.id))
        tap("item-add-photo")
        rule.waitUntil(3000) { rule.onAllNodesWithTag("thumb-photo", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("item-photos", useUnmergedTree = true).performScrollTo()
        tap("item-save")
        assertEquals(1, w.core.workspace.value.items.getValue(item.id).photoIds.size, "the photo link is saved")
    }

    @Test fun theViewerShowsThePhotoAndItsOwnDate() {
        val w = world()
        val (_, photoId) = linked(w)
        show(w, Screen.PhotoScreen(photoId))
        rule.onNodeWithTag("photo-image", useUnmergedTree = true).assertExists()
        rule.onNodeWithTag("photo-added", useUnmergedTree = true).assertTextEquals(S("viewer.added", "date" to photoDate("2026-03-05")))
    }

    @Test fun deleteRemovesTheLinksTheFilesAndTheRecord() {
        val w = world()
        val (itemId, photoId) = linked(w)
        val p = w.core.workspace.value.photos.getValue(photoId)
        show(w, Screen.PhotoScreen(photoId))
        tap("photo-delete")
        tap("photo-delete-yes")
        assertNull(w.core.workspace.value.photos[photoId], "the record is gone")
        assertFalse(photoId in w.core.workspace.value.items.getValue(itemId).photoIds, "the item link is gone")
        assertNull(w.core.env.store.getFile(p.file), "the file is gone")
        assertNull(w.core.env.store.getFile(p.thumbFile), "the thumbnail is gone")
    }

    @Test fun exportSharesTheOriginalThroughTheFileProvider() {
        val w = world()
        val (_, photoId) = linked(w)
        var sent: Intent? = null
        show(w, Screen.PhotoScreen(photoId), share = { sent = it })
        tap("photo-export")
        val i = assertNotNull(sent, "a share intent is made")
        assertEquals(Intent.ACTION_SEND, i.action)
        @Suppress("DEPRECATION") val uri = assertNotNull(i.getParcelableExtra<android.net.Uri>(Intent.EXTRA_STREAM))
        assertEquals("content", uri.scheme)
        assertTrue(i.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        val p = w.core.workspace.value.photos.getValue(photoId)
        val made = java.io.File(java.io.File(androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir, "export"), uri.lastPathSegment!!)
        assertTrue(made.readBytes().contentEquals(w.core.env.store.getFile(p.originalFile)), "the shared file is the original, byte for byte")
    }

    @Test fun addItHereTakesOnlyTheMatchingOriginal() {
        val w = world()
        val (_, photoId) = linked(w)
        val p = w.core.workspace.value.photos.getValue(photoId)
        val right = w.core.env.store.getFile(p.originalFile)!!
        w.core.env.store.deleteFile(p.originalFile)
        w.core.env.store.deleteFile(p.file)
        var offer: ByteArray? = jpeg(10, 10)
        show(w, Screen.PhotoScreen(photoId), original = { offer })
        tap("photo-add-here")
        rule.onNodeWithTag("photo-elsewhere", useUnmergedTree = true).assertExists()
        assertNull(w.core.env.store.getFile(p.originalFile), "a file with another hash is refused")
        offer = right
        tap("photo-add-here")
        rule.waitUntil(3000) { rule.onAllNodesWithTag("photo-image", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        assertNotNull(w.core.env.store.getFile(p.originalFile))
    }
}
