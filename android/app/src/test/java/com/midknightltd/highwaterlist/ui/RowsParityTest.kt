package com.midknightltd.highwaterlist.ui

import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.midknightltd.highwaterlist.data.Consent
import com.midknightltd.highwaterlist.data.FeatureIds
import com.midknightltd.highwaterlist.data.addProposals
import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.debug.FakeDeviceControl
import com.midknightltd.highwaterlist.logic.TestShared
import com.midknightltd.highwaterlist.logic.LineRow
import com.midknightltd.hybridkit.fake.FakeAnswer
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.gate.DeviceStatus
import com.midknightltd.hybridkit.preview.Decision
import com.midknightltd.hybridkit.preview.Payload
import com.midknightltd.hybridkit.preview.PreviewPresenter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/**
 * Item 4, web parity on Android (spec S5 and S6): the model missing card leads to "Review photo" and a crop step; "Type
 * them" keeps the photo linked; a line naming another room says "Put in {room}." with Undo; rows show "Original words"
 * and take an age.
 */
@RunWith(RobolectricTestRunner::class)
class RowsParityTest {
    @get:Rule val rule = createComposeRule()

    @Before fun setUp() { TestShared.install() }

    private val asked = mutableListOf<Payload>()

    private fun world(device: Boolean, answers: List<FakeAnswer> = emptyList()): DebugWorld {
        val w = DebugWorld(
            CoroutineScope(SupervisorJob() + Dispatchers.Main),
            device = FakeDeviceControl(if (device) DeviceStatus.AVAILABLE else DeviceStatus.UNAVAILABLE),
            world = FakeWorld(deviceAvailable = device),
            answers = answers,
        )
        runBlocking { w.core.start() }
        Seed.populated(w.core)
        w.core.savePrivate { it.copy(consent = Consent(cloudHelpOn = true, adult = "yes", currentCountry = "US", updatedAt = "x")) }
        w.core.whatGoesUp.presenter = PreviewPresenter { p -> asked += p; Decision.NOT_NOW }
        return w
    }

    private fun show(w: DebugWorld, screen: Screen) {
        rule.setContent {
            CompositionLocalProvider(LocalPhotoSource provides { toPicked(Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888)) }) {
                HighwaterListApp(core = w.core, initialScreen = screen)
            }
        }
        rule.waitForIdle()
    }

    private fun tap(tag: String) {
        rule.onNodeWithTag(tag, useUnmergedTree = true).performScrollTo().performClick()
        rule.waitForIdle()
    }

    private fun seen(text: String) {
        rule.onNodeWithText(text, useUnmergedTree = true).performScrollTo().assertIsDisplayed()
    }

    /** Types into the text field inside the tagged field. */
    private fun type(tag: String, text: String) {
        rule.onNode(hasSetTextAction() and (hasTestTag(tag) or hasAnyAncestor(hasTestTag(tag))), useUnmergedTree = true).performScrollTo().performTextInput(text)
        rule.waitForIdle()
    }

    private fun DebugWorld.room(i: Int) = core.workspace.value.orderedRooms[i]

    @Test fun photoProposalShowsItsSourceInTheEditorBeforeSave() {
        val w = world(device = true)
        val row = w.core.addProposals(
            listOf(LineRow("kettle", 1, "kitchenware")), w.room(0).id, source = "device", madeBy = "photo",
        ).single()
        show(w, Screen.ItemDetail(row.id))
        assertEquals(false, w.core.workspace.value.items[row.id]?.confirmed)
        seen(S("chip.device"))
        // Save is pinned below the scrolling content, so it is pressed where it is.
        rule.onNodeWithTag("item-save", useUnmergedTree = true).performClick()
        assertEquals(true, w.core.workspace.value.items[row.id]?.confirmed)
    }

    @Test fun modelMissingCardOffersReviewPhotoThenACropStep() {
        val w = world(device = false)
        show(w, Screen.PhotoReview(w.room(0).id))
        tap("photo-take")
        seen(S("photo.saved"))
        rule.onNodeWithTag("photo-review", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        tap("photo-review")
        seen(S("photo.crop_title"))
        seen(S("photo.crop_line"))
        tap("photo-crop-next")
        rule.waitUntil(5000) { asked.isNotEmpty() }
        val sent = asked.single()
        assertEquals(FeatureIds.F1, sent.feature)
        val label = sent.attachments.single().label
        assertNotEquals("200 x 100", label, "the sheet shows the crop, not the whole photo")
        assertEquals("160 x 80", label)
    }

    @Test fun typeThemFromTheCardKeepsThePhotoLinked() {
        val w = world(device = false)
        show(w, Screen.PhotoReview(w.room(0).id))
        tap("photo-take")
        val photoId = w.core.workspace.value.photos.values.maxBy { it.takenAt }.id
        tap("photo-type")
        type("line-text", "2 bar stools")
        tap("line-add")
        rule.waitUntil(5000) { w.core.workspace.value.items.values.any { !it.confirmed && it.name.contains("bar stools") } }
        val row = w.core.workspace.value.items.values.first { !it.confirmed && it.name.contains("bar stools") }
        assertEquals(listOf(photoId), row.photoIds)
    }

    @Test fun aPlainRowShowsOriginalWordsAndTakesAnAge() {
        val w = world(device = false)
        w.core.savePrivate { it.copy(consent = it.consent!!.copy(cloudHelpOn = false)) }
        show(w, Screen.LineScreen(w.room(0).id))
        type("line-text", "55 inch tv, 3 years old")
        tap("line-add")
        rule.waitUntil(5000) { w.core.workspace.value.items.values.any { !it.confirmed && it.name.startsWith("55 inch") } }
        val row = w.core.workspace.value.items.values.first { !it.confirmed && it.name.startsWith("55 inch") }
        seen("${S("line.original")}: 55 inch tv, 3 years old")
        type("row-age-${row.id}", "3")
        rule.waitForIdle()
        assertEquals(3, w.core.workspace.value.items[row.id]?.ageYears)
    }

    @Test fun aLineNamingAnotherRoomSaysPutInWithUndo() {
        // The room names are the seed's; the device model names the second room.
        val name = world(device = false).room(1).name
        val answer = """{"items":[{"name":"Toaster","qty":1,"cat":"other","age_years":null,"room":"$name"}]}"""
        val w2 = world(device = true, answers = listOf(FakeAnswer(FeatureIds.F2, side = "ON_DEVICE", text = answer, times = 3)))
        val other = w2.room(1)
        show(w2, Screen.LineScreen(w2.room(0).id))
        type("line-text", "toaster in the ${other.name}")
        tap("line-add")
        runCatching { rule.waitUntil(5000) { w2.core.workspace.value.items.values.any { !it.confirmed && it.name == "Toaster" } } }
            .onFailure { error("rows: " + w2.core.workspace.value.items.values.filter { !it.confirmed }.map { it.name + "@" + it.roomId } + " calls: " + w2.engine.calls.map { it.spec.feature }) }
        val row = w2.core.workspace.value.items.values.first { it.name == "Toaster" }
        assertEquals(w2.room(1).id, row.roomId)
        seen(S("line.put_in", "room" to w2.room(1).name))
        tap("line-undo")
        assertEquals(w2.room(0).id, w2.core.workspace.value.items[row.id]?.roomId)
    }
}
