package com.midknightltd.highwaterlist.ui

import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onAllNodesWithTag
import com.midknightltd.highwaterlist.data.olderLists
import com.midknightltd.highwaterlist.data.copyArchive
import com.midknightltd.highwaterlist.data.saveItem
import com.midknightltd.highwaterlist.data.makeItem
import com.midknightltd.highwaterlist.data.setSync
import android.content.Intent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.midknightltd.highwaterlist.data.Consent
import com.midknightltd.highwaterlist.data.copyName
import com.midknightltd.highwaterlist.data.proofDueOn
import com.midknightltd.highwaterlist.data.RuleCard
import com.midknightltd.highwaterlist.data.saveRuleCard
import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.logic.TestShared
import com.midknightltd.hybridkit.base.SignInState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** S19 More, as web: claim edit, account and sign out, save a copy, walkthrough, the two step delete, ask again, sync. */
@RunWith(RobolectricTestRunner::class)
class MoreTest {
    @get:Rule val rule = createComposeRule()

    @Before fun setUp() = TestShared.install()

    private val sent = mutableListOf<Intent>()

    private var token: com.midknightltd.hybridkit.base.GoogleToken = com.midknightltd.hybridkit.base.GoogleToken.Token("google-id-token")
    private var pick: (() -> Pair<Long, () -> java.io.InputStream>?)? = null

    private fun world(signedIn: Boolean = false, populated: Boolean = true, setUp: (DebugWorld) -> Unit = {}): DebugWorld {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main), signedIn = signedIn)
        runBlocking { w.core.start() }
        if (populated) Seed.populated(w.core)
        setUp(w)
        rule.setContent {
            CompositionLocalProvider(
                LocalShareHook provides { sent += it },
                LocalShareUri provides { ctx, f -> android.net.Uri.parse("content://${ctx.packageName}.camera/export/${f.name}") },
                LocalGoogleToken provides { _ -> token },
                LocalCopyPick provides { pick?.invoke() },
            ) { HighwaterListApp(core = w.core, initialScreen = Screen.Main(MainTab.More)) }
        }
        rule.waitForIdle()
        return w
    }

    private fun link(w: DebugWorld) = w.core.telemetry.events.value.filter { it.name == "link_end" }.map { it.params }

    @Test fun linkGoogleLinksThisListAndSaysSo() {
        val w = world(signedIn = true) { it.account.linkAnswer = com.midknightltd.highwaterlist.data.LinkOut.Linked }
        tap("more-account")
        tap("more-link-google")
        rule.onNodeWithText(S("more.google"), useUnmergedTree = true).performScrollTo()
        assertEquals(listOf(mapOf<String, Any>("provider" to "google", "ok" to "1", "choice" to "this")), link(w))
        assertEquals(0, rule.onAllNodes(hasTestTag("more-link-google"), useUnmergedTree = true).fetchSemanticsNodes().size, "no link button once linked")
    }

    /** R29: the Google sign in already has a list: both counts show for the choice. */
    @Test fun aGoogleAccountWithItsOwnListShowsBothCountsAndKeepThisStays() {
        val w = world(signedIn = true) {
            it.account.linkAnswer = com.midknightltd.highwaterlist.data.LinkOut.InUse("other")
            it.account.otherItems = 42
        }
        val mine = w.core.workspace.value.items.size
        tap("more-account")
        tap("more-link-google")
        rule.onNodeWithText(S("more.collision"), useUnmergedTree = true).performScrollTo()
        val inCard = androidx.compose.ui.test.hasAnyAncestor(hasTestTag("more-collision"))
        rule.onNode(androidx.compose.ui.test.hasText(S("more.collision_row_new", "n" to 42)) and inCard, useUnmergedTree = true).performScrollTo()
        rule.onNode(androidx.compose.ui.test.hasText(S("more.collision_row", "n" to mine, "date" to com.midknightltd.highwaterlist.data.Format.date(w.core.workspace.value.claim!!.updatedAt))) and inCard, useUnmergedTree = true).performScrollTo()
        tap("more-keep-this")
        assertEquals(listOf(mapOf<String, Any>("provider" to "google", "ok" to "0", "choice" to "this")), link(w))
        assertEquals(mine, w.core.workspace.value.items.size)
        // R29: neither list is erased or merged: nothing of this list goes into the other account.
        assertTrue(w.account.written.keys.none { it.startsWith("users/uid-other/") }, "nothing written to the other account")
    }

    /**
     * R29, line 887: both counts and last saved dates. 20 Nov: on his Pixel he tapped "Use account list" without seeing
     * that it swaps the list on the phone, so each choice now says what it does to this device's list.
     */
    @Test fun theChoiceSaysWhatEachButtonDoesWithCountsAndDates() {
        // The smallest screen the words must fit: 320 dp wide (the lead's 320 px bar, as on web).
        org.robolectric.RuntimeEnvironment.setQualifiers("w320dp-h640dp-xxhdpi")
        val w = world(signedIn = true) {
            it.account.linkAnswer = com.midknightltd.highwaterlist.data.LinkOut.InUse("other")
            it.account.otherItems = 3
            it.account.otherSaved = "2026-11-18T15:00:00Z"
        }
        val ws = w.core.workspace.value
        tap("more-account")
        tap("more-link-google")
        val inCard = androidx.compose.ui.test.hasAnyAncestor(hasTestTag("more-collision"))
        fun shows(text: String) = rule.onNode(androidx.compose.ui.test.hasText(text) and inCard, useUnmergedTree = true).performScrollTo()
        shows(S("more.collision"))
        shows(S("more.collision_row", "n" to ws.items.size, "date" to com.midknightltd.highwaterlist.data.Format.date(ws.claim!!.updatedAt)))
        shows(S("more.collision_row", "n" to 3, "date" to com.midknightltd.highwaterlist.data.Format.date("2026-11-18")))
        shows(S("more.use_account_note"))
        shows(S("more.keep_this_note"))
        rule.onNodeWithTag("more-keep-this", useUnmergedTree = true).performScrollTo()
        CaptureKit.save(rule, "more-collision-320")
        val bad = CaptureKit.layoutProblems(rule, 320, rule.density.density)
        assertEquals(emptyList<String>(), bad, "the choice fits 320 dp")
    }

    /** R29 too: the account's list replaces the one in use with nothing merged in; the old one is kept whole as a file. */
    @Test fun useMyAccountLoadsTheAccountListAndKeepsTheOldOneAsAFile() {
        val w = world(signedIn = true) { w0 ->
            w0.account.linkAnswer = com.midknightltd.highwaterlist.data.LinkOut.InUse("other")
            w0.account.otherItems = 1
            val ws = w0.core.workspace.value
            val json = com.midknightltd.highwaterlist.data.StoreJson
            val piano = ws.items.values.first().copy(id = "piano-1", name = "Piano")
            w0.account.trees["users/uid-other/claims/${com.midknightltd.highwaterlist.data.Core.CLAIM_ID}"] = com.midknightltd.highwaterlist.data.CloudTree(
                claim = json.encodeToJsonElement(com.midknightltd.highwaterlist.data.Claim.serializer(), ws.claim!!).jsonObject,
                rooms = ws.rooms.values.map { json.encodeToJsonElement(com.midknightltd.highwaterlist.data.Room.serializer(), it).jsonObject },
                items = listOf(json.encodeToJsonElement(com.midknightltd.highwaterlist.data.Item.serializer(), piano).jsonObject),
                cards = emptyList(),
            )
        }
        val oldIds = w.core.workspace.value.items.keys
        tap("more-account")
        tap("more-link-google")
        tap("more-use-account")
        rule.waitUntil(5_000) { w.core.workspace.value.items.keys == setOf("piano-1") }
        assertEquals(listOf(mapOf<String, Any>("provider" to "google", "ok" to "1", "choice" to "account")), link(w))
        assertTrue(w.core.workspace.value.unsynced.isEmpty(), "the account's list is not sent back up")
        assertTrue(w.store.files.keys.any { it.startsWith("archive/") }, "the old list is kept as a file")
        val kept = w.store.files.entries.single { Regex("""^archive/list-[^/]+\.json$""").matches(it.key) }.value
        val old = com.midknightltd.highwaterlist.data.StoreJson.decodeFromString(com.midknightltd.highwaterlist.data.Workspace.serializer(), String(kept))
        assertEquals(oldIds, old.items.keys, "the old list is kept whole, not erased")
        assertTrue(w.account.written.keys.none { it.startsWith("users/uid-other/") }, "the old list is not merged into the account")
    }

    /** 20 Nov: a Google picker that closed after the account pick (Play services "[16]") showed nothing at all. */
    @Test fun aClosedGooglePickerSaysTheSignInDidNotFinish() {
        token = com.midknightltd.hybridkit.base.GoogleToken.Cancelled("TYPE_USER_CANCELED:16")
        val w = world(signedIn = true) { it.account.linkAnswer = com.midknightltd.highwaterlist.data.LinkOut.Linked }
        tap("more-account")
        tap("more-link-google")
        rule.onNodeWithTag("more-link-cancelled", useUnmergedTree = true).performScrollTo().assertTextEquals(S("more.link_cancelled"))
        assertEquals(listOf(mapOf<String, Any>("provider" to "google", "ok" to "0", "reason" to "cancelled")), link(w))
        rule.onNodeWithText(S("more.anonymous"), useUnmergedTree = true).performScrollTo()
    }

    @Test fun aRefusedLinkSaysTheSignInDidNotWorkNotThatTheCloudRefused() {
        val w = world(signedIn = true) { it.account.linkAnswer = com.midknightltd.highwaterlist.data.LinkOut.Failed }
        tap("more-account")
        tap("more-link-google")
        rule.onNodeWithTag("more-link-failed", useUnmergedTree = true).performScrollTo().assertTextEquals(S("more.link_failed"))
        assertEquals(0, rule.onAllNodesWithText(S("err.cloud_refused"), useUnmergedTree = true).fetchSemanticsNodes().size)
        assertEquals(listOf(mapOf<String, Any>("provider" to "google", "ok" to "0", "reason" to "failed")), link(w))
    }

    @Test fun aGooglePickerFailureSaysTheSignInDidNotWork() {
        token = com.midknightltd.hybridkit.base.GoogleToken.Failed("TYPE_NO_CREDENTIAL")
        val w = world(signedIn = true) { it.account.linkAnswer = com.midknightltd.highwaterlist.data.LinkOut.Linked }
        tap("more-account")
        tap("more-link-google")
        rule.onNodeWithTag("more-link-failed", useUnmergedTree = true).performScrollTo().assertTextEquals(S("more.link_failed"))
        assertEquals(listOf(mapOf<String, Any>("provider" to "google", "ok" to "0", "reason" to "failed")), link(w))
    }

    private fun tap(tag: String) {
        rule.onNodeWithTag(tag, useUnmergedTree = true).performScrollTo().performClick()
        rule.waitForIdle()
    }

    private fun field(tag: String) = rule.onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag(tag)), useUnmergedTree = true)

    private fun names(w: DebugWorld) = w.core.telemetry.events.value.map { it.name }

    @Test fun claimDetailsEditTheClaimAndAskBeforeADueDateMoves() {
        val w = world()
        val before = w.core.claim!!
        // A proof of loss card that counts from the loss date, as the booklet reader makes it.
        w.core.saveRuleCard(RuleCard(id = w.core.newId(), title = "Proof of loss", kind = "deadline", deadlineTask = "proof_of_loss",
            dateMode = "calendar_days", days = 60, countsFrom = "loss_date", quote = "Send your proof of loss within 60 days.", page = 15,
            inUse = true, createdAt = w.core.now(), updatedAt = w.core.now()))
        rule.waitForIdle()
        tap("more-claim")
        field("more-claim-date").performScrollTo().performTextClearance()
        field("more-claim-date").performTextInput("2999-01-01")
        rule.onNodeWithText(S("setup.date_error"), useUnmergedTree = true).performScrollTo()
        rule.onNodeWithTag("more-claim-save", useUnmergedTree = true).assertIsNotEnabled()
        val newDate = java.time.LocalDate.parse(before.lossDate).minusDays(3).toString()
        field("more-claim-date").performTextClearance()
        field("more-claim-date").performTextInput(newDate)
        rule.waitForIdle()
        val a = w.core.proofDueOn(before.lossDate)!!
        val b = w.core.proofDueOn(newDate)!!
        rule.onNodeWithText(S("more.loss_change", "a" to com.midknightltd.highwaterlist.data.Format.date(a), "b" to com.midknightltd.highwaterlist.data.Format.date(b)), useUnmergedTree = true).performScrollTo()
        rule.onNodeWithTag("more-claim-save", useUnmergedTree = true).assertDoesNotExist()
        tap("more-claim-confirm")
        tap("more-claim-save")
        assertEquals(newDate, w.core.claim!!.lossDate)
        assertEquals(before.revision + 1, w.core.claim!!.revision)
    }

    @Test fun accountShowsHowYouAreSignedInAndSignsOutWithTheWarning() {
        val w = world(signedIn = true)
        tap("more-account")
        rule.onNodeWithText(S("more.anonymous"), useUnmergedTree = true).performScrollTo()
        tap("more-sign-out")
        tap("more-sign-out-yes")
        rule.waitUntil(5_000) { "sign_out_end" in names(w) }
        assertEquals(SignInState.Unknown, w.account.state.value)
        // R26: the list stays on this device, put aside under the person's user id, and the next person sees none of it.
        assertTrue(w.core.workspace.value.items.isEmpty(), "the next person sees none of the list")
        assertTrue(w.env.store.getFile(com.midknightltd.highwaterlist.data.ownerPark("uid-test") + "/workspace.json") != null, "signing out keeps the list on this device")
    }

    @Test fun signedOutAccountHasNoSignOutButton() {
        world(signedIn = false)
        tap("more-account")
        rule.onNodeWithText(S("more.not_signed"), useUnmergedTree = true).performScrollTo()
        assertEquals(0, rule.onAllNodes(hasTestTag("more-sign-out"), useUnmergedTree = true).fetchSemanticsNodes().size)
    }

    @Test fun saveACopySharesAJsonFileWithTheListAndItsPhotosAndNoConsent() {
        val w = world()
        tap("more-copy")
        tap("more-copy-make")
        val send = sent.single()
        assertEquals("application/json", send.type)
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val file = File(File(ctx.cacheDir, "export"), w.core.copyName())
        val o = Json.parseToJsonElement(file.readText()).jsonObject
        assertEquals("highwater-list-copy", o["format"]!!.jsonPrimitive.content)
        assertEquals(w.core.workspace.value.items.size, o["items"]!!.jsonArray.size)
        assertEquals(w.core.claim!!.lossDate, o["claim"]!!.jsonObject["loss_date"]!!.jsonPrimitive.content)
        assertEquals(w.core.workspace.value.photos.size, o["photos"]!!.jsonArray.size)
        assertTrue("consent" !in o, "a copy never holds a yes")
        assertTrue("save_copy_end" in names(w))
    }

    @Test fun openASavedCopyShowsItThenOpensItAndOlderListsGoesBack() {
        val w = world()
        val copy = w.core.copyArchive()
        val before = w.core.workspace.value.items.keys
        runBlocking { w.core.saveItem(w.core.makeItem(w.core.workspace.value.orderedRooms.first().id, "Rug").copy(confirmed = true, damageState = "missing")) }
        pick = { copy.size.toLong() to { java.io.ByteArrayInputStream(copy) } }
        tap("more-restore")
        tap("more-restore-pick")
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("more-restore-ready", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(before.size + 1, w.core.workspace.value.items.size, "nothing changes before the pick")
        tap("more-restore-open")
        assertEquals(before, w.core.workspace.value.items.keys)
        // Open goes to the list; come back to More.
        rule.onAllNodesWithText(S("tab.more"), useUnmergedTree = true).onFirst().performClick()
        rule.waitForIdle()
        tap("more-older")
        val kept = w.core.olderLists().single { it.items == before.size + 1 }
        tap("more-older-${kept.name}")
        tap("more-older-open")
        assertTrue(w.core.workspace.value.items.values.any { it.name == "Rug" })
    }

    @Test fun aBadCopySaysSoAndChangesNothing() {
        val w = world()
        val bad = """{"format":"something-else"}""".toByteArray()
        pick = { bad.size.toLong() to { java.io.ByteArrayInputStream(bad) } }
        val before = w.core.workspace.value
        tap("more-restore")
        tap("more-restore-pick")
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("more-restore-error", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("more-restore-error", useUnmergedTree = true).assertTextEquals(S("restore.bad"))
        assertEquals(before, w.core.workspace.value)
        assertEquals(0, w.core.olderLists().size)
    }

    @Test fun walkthroughStartsOnlyOnAnEmptyList() {
        val full = world()
        tap("more-walkthrough")
        rule.onNodeWithText(S("more.walkthrough_full"), useUnmergedTree = true).performScrollTo()
        rule.onNodeWithTag("more-walkthrough-start", useUnmergedTree = true).assertIsNotEnabled()
        assertTrue("walkthrough_load_end" !in names(full))
    }

    @Test fun walkthroughLoadsOnAnEmptyList() {
        val w = world(populated = false)
        tap("more-walkthrough")
        rule.onNodeWithTag("more-walkthrough-start", useUnmergedTree = true).assertIsEnabled()
        tap("more-walkthrough-start")
        assertTrue(w.core.workspace.value.items.isNotEmpty())
        assertNotNull(w.core.claim)
        assertTrue("walkthrough_load_end" in names(w))
    }

    @Test fun deleteShowsNoOlderListsLineWithoutThem() {
        world()
        tap("more-delete")
        assertTrue(rule.onAllNodes(androidx.compose.ui.test.hasText("older list", substring = true), useUnmergedTree = true).fetchSemanticsNodes().isEmpty(), "no line without older lists")
    }

    @Test fun deleteNamesTheOlderListsItRemoves() {
        val w = world()
        w.env.store.putFile("archive/list-1.json", "{}".toByteArray())
        w.env.store.putFile("archive/list-2.json", "{}".toByteArray())
        tap("more-delete")
        rule.onNodeWithText(S("delete.scope_archives", "n" to 2), useUnmergedTree = true).performScrollTo().assertExists()
    }

    @Test fun deleteNeedsTheTypedPhraseThenClearsEverything() {
        val w = world()
        tap("more-delete")
        rule.onNodeWithText(S("delete.scope_local", "items" to w.core.workspace.value.items.size, "photos" to w.core.workspace.value.photos.size), useUnmergedTree = true).performScrollTo()
        tap("more-delete-next")
        rule.onNodeWithTag("more-delete-go", useUnmergedTree = true).assertIsNotEnabled()
        field("more-delete-type").performTextInput("delete")
        rule.onNodeWithTag("more-delete-go", useUnmergedTree = true).assertIsNotEnabled()
        field("more-delete-type").performTextClearance()
        field("more-delete-type").performTextInput(S("delete.phrase"))
        tap("more-delete-go")
        assertTrue(w.core.workspace.value.items.isEmpty())
        assertEquals(null, w.core.claim)
    }

    @Test fun aStoppedCloudDeleteSaysSoKeepsTheListAndTryAgainFinishes() {
        val w = world(signedIn = true) { it.core.setSync(true); runBlocking { it.core.syncNow() } }
        assertTrue(w.account.written.keys.any { "/items/" in it }, "the account holds the list")
        w.account.acceptWrites = false // the account cannot be reached
        tap("more-delete")
        tap("more-delete-next")
        field("more-delete-type").performTextInput(S("delete.phrase"))
        tap("more-delete-go")
        rule.onNodeWithTag("more-delete-failed", useUnmergedTree = true).assertExists()
        rule.onNodeWithText(S("delete.failed"), useUnmergedTree = true).assertExists()
        assertNotNull(w.core.claim, "nothing was lost")
        assertTrue(!w.account.userDeleted)
        w.account.acceptWrites = true
        tap("more-delete-retry")
        assertEquals(null, w.core.claim)
        assertTrue(w.account.userDeleted)
        assertEquals(setOf("users/uid-test/deletion/marker"), w.account.written.keys.filter { it.startsWith("users/uid-test/") }.toSet(), "the synced list is gone; only the marker stays")
    }

    @Test fun askAgainTakesBackEveryPerFeatureYes() {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main))
        runBlocking { w.core.start() }
        Seed.populated(w.core)
        w.core.savePrivate { it.copy(consent = Consent(cloudHelpOn = true, adult = "yes", currentCountry = "US", textFeatures = listOf("F3_note"), updatedAt = "x")) }
        rule.setContent { HighwaterListApp(core = w.core, initialScreen = Screen.Main(MainTab.More)) }
        rule.waitForIdle()
        tap("more-ask-again")
        assertEquals(emptyList(), w.core.consent.textFeatures)
    }

    @Test fun syncAsksFirstAndKeepLocalLeavesItOff() {
        val w = world()
        w.core.setSync(false)
        rule.waitForIdle()
        tap("more-sync")
        rule.onNodeWithText(S("more.sync_on_line"), useUnmergedTree = true).performScrollTo()
        assertEquals(false, w.core.consent.syncOn)
        tap("more-sync-yes")
        assertEquals(true, w.core.consent.syncOn)
        assertEquals("1", w.core.telemetry.events.value.last { it.name == "sync_switch" }.params["on"])
    }
}
