package com.midknightltd.highwaterlist

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.Intents.intended
import androidx.test.espresso.intent.Intents.intending
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.midknightltd.highwaterlist.data.makeItem
import com.midknightltd.highwaterlist.data.saveItem
import com.midknightltd.highwaterlist.data.startClaim
import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.debug.FakeDeviceControl
import com.midknightltd.highwaterlist.ui.HighwaterListApp
import com.midknightltd.highwaterlist.ui.Screen
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.gate.DeviceStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Spec A E-A, Android instrumented: the system photo picker (MediaStore.ACTION_PICK_IMAGES, what PickVisualMedia
 * starts) answered with a fixture photo, and export through the share sheet to a test receiver (the chooser request is
 * caught, and its file is read back as a real PDF).
 */
@RunWith(AndroidJUnit4::class)
class EaPickerShareTest {
    @get:Rule val rule = createComposeRule()

    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext

    @Before fun setUp() = Intents.init()
    @After fun tearDown() = Intents.release()

    private fun world(): DebugWorld {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main), device = FakeDeviceControl(DeviceStatus.UNAVAILABLE), world = FakeWorld(deviceAvailable = false))
        runBlocking { w.core.start() }
        w.core.startClaim("2026-11-10", "hurricane", "USD", 2, "house")
        return w
    }

    @Test fun theSystemPhotoPickerFedAFixturePhotoSavesIt() {
        val fixture = File(ctx.cacheDir, "fixture.jpg")
        Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(120, 90, 60)) }
            .compress(Bitmap.CompressFormat.JPEG, 90, fixture.outputStream())
        intending(hasAction(MediaStore.ACTION_PICK_IMAGES))
            .respondWith(Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(Uri.fromFile(fixture))))
        val w = world()
        val room = w.core.workspace.value.orderedRooms.first().id
        rule.setContent { HighwaterListApp(core = w.core, initialScreen = Screen.PhotoReview(room)) }
        rule.onNodeWithTag("photo-pick", useUnmergedTree = true).performScrollTo().performClick()
        rule.waitUntil(10_000) { w.core.workspace.value.photos.isNotEmpty() }
        intended(hasAction(MediaStore.ACTION_PICK_IMAGES))
        val photo = w.core.workspace.value.photos.values.single()
        assertEquals(640, photo.width)
        assertEquals(480, photo.height)
        rule.waitUntil(10_000) { rule.onAllNodes(androidx.compose.ui.test.hasTestTag("photo-saved"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun exportGoesThroughTheShareSheetToATestReceiver() {
        intending(hasAction(Intent.ACTION_CHOOSER)).respondWith(Instrumentation.ActivityResult(Activity.RESULT_OK, null))
        val w = world()
        runBlocking {
            val tv = w.core.makeItem(w.core.workspace.value.orderedRooms.first().id, "55 inch tv", confirmed = false)
            w.core.saveItem(tv)
            w.core.saveItem(w.core.workspace.value.items.getValue(tv.id).copy(confirmed = true, damageState = "destroyed", qty = 1))
        }
        rule.setContent { HighwaterListApp(core = w.core, initialScreen = Screen.ExportScreen) }
        // The button sits in the pinned bar at the bottom (the board screens), so there is nothing to scroll to it.
        rule.onNodeWithTag("export-make", useUnmergedTree = true).assertIsDisplayed().performClick()
        val tag = androidx.compose.ui.test.hasTestTag("export-done") or androidx.compose.ui.test.hasTestTag("export-retry")
        rule.waitUntil(30_000) { rule.onAllNodes(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        assertEquals("the files were made", 1, rule.onAllNodes(androidx.compose.ui.test.hasTestTag("export-done"), useUnmergedTree = true).fetchSemanticsNodes().size)
        val pdf = com.midknightltd.highwaterlist.logic.exportName(w.core.today(), "pdf")
        rule.onNodeWithTag("export-file-$pdf", useUnmergedTree = true).performScrollTo().performClick()
        rule.waitForIdle()
        intended(hasAction(Intent.ACTION_CHOOSER))
        val chooser = Intents.getIntents().last { it.action == Intent.ACTION_CHOOSER }
        @Suppress("DEPRECATION") val send = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals(Intent.ACTION_SEND, send.action)
        assertEquals("application/pdf", send.type)
        @Suppress("DEPRECATION") val uri = send.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)!!
        val head = ctx.contentResolver.openInputStream(uri)!!.use { it.readNBytes(5) }
        assertTrue("the receiver reads a real PDF", String(head) == "%PDF-")
    }
}
