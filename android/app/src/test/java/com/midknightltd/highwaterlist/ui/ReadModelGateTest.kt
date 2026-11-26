package com.midknightltd.highwaterlist.ui

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.midknightltd.highwaterlist.data.Consent
import com.midknightltd.highwaterlist.data.Core
import com.midknightltd.highwaterlist.data.FeatureIds
import com.midknightltd.highwaterlist.data.cloudOpen
import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.debug.FakeDeviceControl
import com.midknightltd.highwaterlist.logic.TestShared
import com.midknightltd.hybridkit.fake.FakeAnswer
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.gate.DeviceStatus
import com.midknightltd.hybridkit.gate.GateState
import com.midknightltd.hybridkit.preview.Decision
import com.midknightltd.hybridkit.preview.PreviewPresenter
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w393dp-h851dp")
class ReadModelGateTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private lateinit var scope: CoroutineScope
    private val asked = mutableListOf<String>()
    private val decision = CompletableDeferred<Decision>()

    @Before fun setUp() {
        TestShared.install()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    }

    @After fun stop() = scope.cancel()

    private fun show(
        cloud: Boolean = false,
        answer: FakeAnswer? = null,
        failedCheck: Boolean = false,
        screen: (Core, String) -> Screen,
    ): DebugWorld {
        val world = DebugWorld(
            scope,
            device = FakeDeviceControl(DeviceStatus.DOWNLOADABLE).apply { failStatusCheck = failedCheck },
            world = FakeWorld(deviceAvailable = false),
            answers = listOfNotNull(answer),
        )
        runBlocking { world.core.start() }
        Seed.populated(world.core)
        if (cloud) {
            world.core.savePrivate { it.copy(consent = Consent(cloudHelpOn = true, adult = "yes", currentCountry = "CA", updatedAt = "x")) }
            assertTrue(world.core.cloudOpen())
        }
        world.core.whatGoesUp.presenter = PreviewPresenter { payload ->
            asked += payload.feature
            decision.await()
        }
        val route = screen(world.core, world.core.workspace.value.orderedRooms.first().id)
        rule.setContent {
            CompositionLocalProvider(LocalPhotoSource provides { toPicked(Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888)) }) {
                HighwaterListApp(core = world.core, initialScreen = route)
            }
        }
        rule.waitForIdle()
        if (failedCheck) assertIs<GateState.CheckFailed>(world.core.gate.state.value)
        else assertIs<GateState.CanDownload>(world.core.gate.state.value)
        return world
    }

    private fun tag(name: String) = rule.onNodeWithTag(name, useUnmergedTree = true)
    private fun words(key: String) = rule.onNodeWithText(S(key))
    private fun tap(name: String) = tag(name).scrollToIfScrolls().performClick()

    private fun type(tag: String, text: String) {
        val field = hasTestTag(tag)
        rule.onNode(hasSetTextAction() and (field or hasAnyAncestor(field)), useUnmergedTree = true)
            .scrollToIfScrolls().performTextInput(text)
    }

    private fun assertFallback(world: DebugWorld) {
        tag("model-missing").assertExists()
        tag("model-type").assertIsEnabled()
        words("gate.downloadable").assertExists()
        tag("model-get").assertIsEnabled()
        tag("model-cloud").assertDoesNotExist()
        assertIs<GateState.CanDownload>(world.core.gate.state.value)
        assertTrue(asked.isEmpty())
        assertTrue(world.engine.calls.isEmpty())
    }

    private fun send(world: DebugWorld, feature: String) {
        rule.waitUntil(5_000) { rule.waitForIdle(); asked.isNotEmpty() }
        assertEquals(listOf(feature), asked)
        assertTrue(world.engine.calls.isEmpty())
        tag("model-missing").assertDoesNotExist()
        decision.complete(Decision.SEND)
        rule.waitUntil(5_000) {
            rule.waitForIdle()
            rule.onAllNodes(androidx.compose.ui.test.hasText(S("chip.cloud")), useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(world.engine.calls.any { it.spec.feature == feature })
        tag("model-missing").assertDoesNotExist()
    }

    private fun answer(feature: String, text: String) = FakeAnswer(feature, side = "IN_CLOUD", text = text)

    @Test fun itemPhotoWithoutCloudKeepsTheCameraAndManualAction() {
        val world = show { _, room -> Screen.PhotoReview(room) }
        tag("photo-take").assertIsEnabled()
        tap("photo-pick")
        tag("photo-type").assertIsEnabled()
        tag("photo-review").assertDoesNotExist()
        tag("photo-note").assertDoesNotExist()
        assertFallback(world)
    }

    @Test fun itemPhotoWithCloudKeepsTheCropAndConsent() {
        val world = show(true, answer(FeatureIds.F1, """{"items":[{"name":"lamp","qty":1,"cat":"other"}]}""")) { _, room ->
            Screen.PhotoReview(room)
        }
        tag("model-missing").assertDoesNotExist()
        tap("photo-pick")
        tap("photo-review")
        tap("photo-crop-next")
        send(world, FeatureIds.F1)
    }

    @Test fun typedLineWithoutCloudKeepsAddAndDownloadsOnlyOnTap() {
        val world = show { _, room -> Screen.LineScreen(room) }
        type("line-text", "55 inch tv, 3 years old")
        tag("line-add").assertIsEnabled()
        tap("line-add")
        words("line.error").assertDoesNotExist()
        assertFallback(world)
        tap("model-get")
        rule.waitUntil(5_000) { rule.waitForIdle(); world.core.gate.state.value is GateState.Ready }
        tag("model-missing").assertDoesNotExist()
    }

    @Test fun typedLineWithCloudAsksFromAdd() {
        val answer = answer(FeatureIds.F2, """{"items":[{"name":"tv","qty":1,"cat":"electronics","age_years":3,"room":null}]}""")
        val world = show(true, answer) { _, room -> Screen.LineScreen(room) }
        type("line-text", "55 inch tv, 3 years old")
        tap("line-add")
        send(world, FeatureIds.F2)
    }

    @Test fun failedCheckKeepsTypeAndTheUsualCloudReadWhenHelpTurnsOn() {
        val answer = answer(FeatureIds.F2, """{"items":[{"name":"tv","qty":1,"cat":"electronics","age_years":3,"room":null}]}""")
        val world = show(answer = answer, failedCheck = true) { _, room -> Screen.LineScreen(room) }
        rule.onNodeWithText("Could not check the on device model. Try again.").assertExists()
        tag("model-type").assertIsEnabled()
        tag("model-get").assertDoesNotExist()
        type("line-text", "55 inch tv, 3 years old")
        words("line.error").assertDoesNotExist()

        world.core.savePrivate { it.copy(consent = Consent(cloudHelpOn = true, adult = "yes", currentCountry = "CA", updatedAt = "x")) }
        tag("model-missing").assertDoesNotExist()
        tap("line-add")
        send(world, FeatureIds.F2)
    }

    @Test fun damageNoteWithoutCloudKeepsWriteIt() {
        val world = show { core, _ -> Screen.ItemDetail(core.workspace.value.items.values.first { it.confirmed }.id) }
        type("note-words", "water reached it")
        tag("note-write").assertIsEnabled()
        tap("note-write")
        assertFallback(world)
    }

    @Test fun damageNoteWithCloudAsksFromWriteIt() {
        val world = show(true, answer(FeatureIds.F3, "Water reached it.")) { core, _ ->
            Screen.ItemDetail(core.workspace.value.items.values.first { it.confirmed }.id)
        }
        type("note-words", "water reached it")
        tap("note-write")
        send(world, FeatureIds.F3)
    }

    @Test fun letterWithoutCloudKeepsWriteIt() {
        val world = show { _, _ -> Screen.LetterScreen }
        words("letter.write").assertIsEnabled()
        assertFallback(world)
    }

    @Test fun letterWithCloudAsksFromWriteIt() {
        val reply = answer(FeatureIds.F6, "Please help me with my claim after the hurricane.")
        val world = show(true, reply) { _, _ -> Screen.LetterScreen }
        words("letter.write").scrollToIfScrolls().performClick()
        send(world, FeatureIds.F6)
    }

    @Test fun policyPageStaysPrivateWithCloudHelpOn() {
        val world = show(cloud = true) { _, _ -> Screen.PersonalPageScreen }
        tag("page-read").assertDoesNotExist()
        rule.onNodeWithContentDescription(S("page.name"), useUnmergedTree = true).assertExists()
        words("page.error").assertDoesNotExist()
        assertFallback(world)
    }

    @Test fun roomSuggestionsWithoutCloudKeepMore() {
        val world = show { _, room -> Screen.WhatElse(room) }
        // The bottom tab is also named "More", so the button is found by its kind.
        rule.onNode(androidx.compose.ui.test.hasText(S("else.more")) and androidx.compose.ui.test.SemanticsMatcher.expectValue(
            androidx.compose.ui.semantics.SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Button)).assertIsEnabled()
        assertFallback(world)
    }

    @Test fun roomSuggestionsWithCloudAskOnOpen() {
        val world = show(true, answer(FeatureIds.F7, """{"suggestions":["spare lamp"]}""")) { _, room -> Screen.WhatElse(room) }
        send(world, FeatureIds.F7)
    }
}
