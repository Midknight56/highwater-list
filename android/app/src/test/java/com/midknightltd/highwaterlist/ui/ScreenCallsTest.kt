package com.midknightltd.highwaterlist.ui

import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.midknightltd.highwaterlist.logic.TestShared
import com.midknightltd.highwaterlist.data.Consent
import com.midknightltd.highwaterlist.data.FeatureIds
import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.logic.SentPage
import com.midknightltd.highwaterlist.logic.buildSendPdf
import com.midknightltd.highwaterlist.debug.FakeDeviceControl
import com.midknightltd.highwaterlist.data.saveItem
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
import kotlin.test.assertEquals

/**
 * Each of F1 to F8 reaches the model router from its own screen action: the screen is drawn, the person's action is
 * performed, and the counting fake engine must hold a call for that feature (and none before the action). A screen
 * that shows typed words in place of a model call fails here.
 */
@RunWith(RobolectricTestRunner::class)
class ScreenCallsTest {
    @get:Rule val rule = createComposeRule()

    @Before fun setUp() {
        TestShared.install()
        com.tom_roush.pdfbox.android.PDFBoxResourceLoader.init(ApplicationProvider.getApplicationContext())
    }

    private fun world(cloud: Boolean = false): DebugWorld {
        val w = DebugWorld(
            CoroutineScope(SupervisorJob() + Dispatchers.Main),
            device = FakeDeviceControl(DeviceStatus.AVAILABLE),
            world = FakeWorld(deviceAvailable = true),
        )
        runBlocking { w.core.start() }
        Seed.populated(w.core)
        if (cloud) {
            w.core.savePrivate { it.copy(consent = Consent(cloudHelpOn = true, adult = "yes", currentCountry = "US", updatedAt = "x")) }
        }
        return w
    }

    private fun calls(w: DebugWorld, feature: String) = w.engine.calls.count { it.spec.feature == feature }

    private fun photo(): PickedPhoto = toPicked(Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888))

    private fun show(w: DebugWorld, screen: Screen) {
        val booklet = buildSendPdf(
            listOf(1, 2, 3).map { SentPage(it, "Section $it. Jewelry and watches are covered up to 1,500 dollars for any one loss.") },
        ).bytes
        rule.setContent {
            CompositionLocalProvider(LocalPhotoSource provides { photo() }, LocalPdfSource provides { booklet }) {
                HighwaterListApp(core = w.core, initialScreen = screen)
            }
        }
        rule.waitForIdle()
    }

    private fun tap(tag: String) {
        rule.onNodeWithTag(tag, useUnmergedTree = true).performScrollTo().performClick()
        rule.waitForIdle()
    }

    private fun type(tag: String, words: String) {
        val field = androidx.compose.ui.test.hasSetTextAction() and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.hasTestTag(tag))
        rule.onNode(field, useUnmergedTree = true).performScrollTo().performTextInput(words)
        rule.waitForIdle()
    }

    private fun waitTag(tag: String) {
        try {
            rule.waitUntil(10_000) { rule.onAllNodes(androidx.compose.ui.test.hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        } catch (e: Throwable) {
            val words = rule.onAllNodes(androidx.compose.ui.test.hasText("", substring = true), useUnmergedTree = true).fetchSemanticsNodes()
                .flatMap { n -> n.config.getOrElse(androidx.compose.ui.semantics.SemanticsProperties.Text) { emptyList() }.map { it.text } }
            throw AssertionError("no $tag; on screen: ${words.joinToString(" | ")}", e)
        }
    }

    private fun room(w: DebugWorld) = w.core.workspace.value.orderedRooms.first().id

    @Test fun f1PhotoTakeReadsThePhoto() {
        val w = world()
        show(w, Screen.PhotoReview(room(w)))
        assertEquals(0, calls(w, FeatureIds.F1))
        tap("photo-take")
        rule.waitUntil(5_000) { calls(w, FeatureIds.F1) > 0 }
        assertEquals(true, w.engine.calls.first { it.spec.feature == FeatureIds.F1 }.hadImage)
    }

    @Test fun f2LineAddReadsTheLine() {
        val w = world()
        show(w, Screen.LineScreen(room(w)))
        assertEquals(0, calls(w, FeatureIds.F2))
        type("line-text", "55 inch tv, 3 years old")
        tap("line-add")
        rule.waitUntil(5_000) { calls(w, FeatureIds.F2) > 0 }
    }

    @Test fun f3WriteItWritesTheNote() {
        val w = world()
        val item = w.core.workspace.value.items.values.first { it.confirmed }
        show(w, Screen.ItemDetail(item.id))
        assertEquals(0, calls(w, FeatureIds.F3))
        type("note-words", "wet and swollen")
        tap("note-write")
        rule.waitUntil(5_000) { calls(w, FeatureIds.F3) > 0 }
    }

    @Test fun f4BuildTheSendFileQueuesTheBookletAndTheJobCallsTheCloud() {
        val w = world(cloud = true)
        show(w, Screen.Booklet)
        assertEquals(0, calls(w, FeatureIds.F4))
        tap("booklet-pick")
        waitTag("booklet-build")
        tap("booklet-build")
        waitTag("up-send")
        tap("up-send")
        try {
            rule.waitUntil(10_000) { calls(w, FeatureIds.F4) > 0 }
        } catch (e: Throwable) {
            val jobs = runBlocking { w.env.jobStore.all() }
            throw AssertionError("no F4 call; jobs: $jobs; heavy: ${w.core.config.models("cloud_models_heavy")}; calls: ${w.engine.calls.map { it.spec.feature }}", e)
        }
        val call = w.engine.calls.first { it.spec.feature == FeatureIds.F4 }
        assert(call.pdfBytes > 0) { "the booklet call carries the text only PDF" }
    }

    @Test fun f5ReadFromAPhotoReadsThePage() {
        val w = world()
        show(w, Screen.PersonalPageScreen)
        assertEquals(0, calls(w, FeatureIds.F5))
        tap("page-read")
        rule.waitUntil(5_000) { calls(w, FeatureIds.F5) > 0 }
    }

    @Test fun f6WriteItWritesTheLetter() {
        val w = world()
        show(w, Screen.LetterScreen)
        assertEquals(0, calls(w, FeatureIds.F6))
        tap("letter-write")
        rule.waitUntil(5_000) { calls(w, FeatureIds.F6) > 0 }
    }

    @Test fun f7OpeningWhatElseAsksForIdeas() {
        val w = world()
        assertEquals(0, calls(w, FeatureIds.F7))
        show(w, Screen.WhatElse(room(w)))
        rule.waitUntil(5_000) { calls(w, FeatureIds.F7) > 0 }
    }

    @Test fun f8SuggestPricesAsksForRanges() {
        val w = world()
        val sofa = w.core.workspace.value.items.values.first { it.confirmed }
        w.core.saveItem(sofa.copy(priceState = "none", unitPriceMinor = null, priceChecked = false))
        show(w, Screen.Prices)
        assertEquals(0, calls(w, FeatureIds.F8))
        tap("prices-suggest")
        rule.waitUntil(5_000) { calls(w, FeatureIds.F8) > 0 }
    }

    @Test fun theAppStartsTheCoreAndFetchesTheSettings() {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main))
        assertEquals(false, w.core.config.freshThisSession)
        rule.setContent { HighwaterListApp(core = w.core, initialScreen = Screen.Tour) }
        rule.waitUntil(5_000) { w.core.config.freshThisSession }
    }

    @Test fun theTopBarSaysZeroBarsOfflineAndOnlineWhenSignalReturns() {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main), online = false)
        runBlocking { w.core.start() }
        Seed.claim(w.core)
        show(w, Screen.Main(MainTab.List))
        rule.onNodeWithText("0 bars", useUnmergedTree = true).assertExists()
        w.setOnline(true)
        rule.waitForIdle()
        rule.onNodeWithText("Online", useUnmergedTree = true).assertExists()
    }

    @Test fun theLedgerShowsTheRealCountsAndJobs() {
        val w = world()
        runBlocking {
            w.core.ledger.note(FeatureIds.F3, com.midknightltd.hybridkit.core.Side.CLOUD, true)
            w.core.ledger.note(FeatureIds.F3, com.midknightltd.hybridkit.core.Side.CLOUD, true)
            w.core.ledger.note(FeatureIds.F2, com.midknightltd.hybridkit.core.Side.DEVICE, false, "schema")
        }
        show(w, Screen.LedgerScreen)
        rule.onNodeWithTag("ledger-F3_note-cloud", useUnmergedTree = true).assertTextEquals("2")
        rule.onNodeWithTag("ledger-F2_line-rejected", useUnmergedTree = true).assertTextEquals("1")
    }

    @Test fun addALimitByHandSavesATypedCardInUse() {
        val w = world()
        show(w, Screen.Main(MainTab.Policy))
        val before = w.core.workspace.value.ruleCards.size
        tap("policy-add-limit")
        type("card-title", "Jewelry")
        type("card-amount", "1500")
        tap("card-tick")
        tap("card-use")
        val made = w.core.workspace.value.ruleCards.values.filter { it.title == "Jewelry" }
        assertEquals(before + 1, w.core.workspace.value.ruleCards.size)
        assertEquals(150_000L, made.single().amountMinor)
        assertEquals("typed", made.single().origin)
        assertEquals(true, made.single().inUse)
    }

    @Test fun addADateByHandSavesADeadlineCard() {
        val w = world()
        show(w, Screen.Main(MainTab.Policy))
        tap("policy-add-date")
        type("card-title", "Proof of loss")
        type("card-days", "60")
        tap("card-tick")
        tap("card-use")
        val made = w.core.workspace.value.ruleCards.values.single { it.title == "Proof of loss" }
        assertEquals("deadline", made.kind)
        assertEquals(60L, made.days)
        assertEquals("loss_date", made.countsFrom)
    }

    @Test fun modelScreenTryItRunsOnTheDevice() {
        val w = world()
        show(w, Screen.GateScreen)
        val before = w.engine.calls.size
        tap("gate-try")
        rule.waitUntil(5_000) { w.engine.calls.size > before }
    }
}
