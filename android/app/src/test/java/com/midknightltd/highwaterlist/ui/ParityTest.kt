package com.midknightltd.highwaterlist.ui

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.midknightltd.highwaterlist.data.BOOKLET_JOB
import com.midknightltd.highwaterlist.data.BookletResult
import com.midknightltd.highwaterlist.data.BookletSource
import com.midknightltd.highwaterlist.data.Format
import com.midknightltd.highwaterlist.data.LeftCard
import com.midknightltd.highwaterlist.data.makeItem
import com.midknightltd.highwaterlist.data.money
import com.midknightltd.highwaterlist.data.saveItem
import com.midknightltd.highwaterlist.data.saveLetter
import com.midknightltd.highwaterlist.data.savePage
import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.logic.TestShared
import com.midknightltd.hybridkit.queue.CloudJob
import com.midknightltd.hybridkit.queue.JobStatus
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
import kotlin.test.assertNull

/** Web parity on three screens: S15 Send's policy number and Add items lines, S11's booklet status, S08's price and note pick. */
@RunWith(RobolectricTestRunner::class)
class ParityTest {
    @get:Rule val rule = createComposeRule()

    @Before fun setUp() = TestShared.install()

    private fun world(populated: Boolean = true): DebugWorld {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main))
        runBlocking { w.core.start() }
        if (populated) Seed.populated(w.core) else Seed.claim(w.core)
        return w
    }

    private fun show(w: DebugWorld, screen: Screen) {
        rule.setContent { HighwaterListApp(core = w.core, initialScreen = screen) }
        rule.waitForIdle()
    }

    private fun tapText(text: String) {
        rule.onNodeWithText(text).performScrollTo().performClick()
        rule.waitForIdle()
    }

    private fun tag(t: String) = rule.onNodeWithTag(t, useUnmergedTree = true)

    /** A photo in the sideways row: bring the row into view on the page first, then the photo into view in the row. */
    private fun pick(t: String) {
        val rows = rule.onAllNodes(androidx.compose.ui.test.hasScrollAction() and androidx.compose.ui.test.hasAnyDescendant(androidx.compose.ui.test.hasTestTag(t)), useUnmergedTree = true)
        val n = rows.fetchSemanticsNodes().size
        if (n > 1) rows[n - 1].performScrollTo()
        tag(t).performScrollTo().performClick()
    }

    // ---- S15 Send ----

    @Test fun sendAsksForThePolicyNumberOnlyWhenALetterExistsAndItOpensThePage() {
        val w = world()
        w.core.savePage(w.core.page!!.copy(policyNumber = ""))
        show(w, Screen.Main(MainTab.Send))
        rule.onNodeWithText(S("send.policy_number")).assertDoesNotExist()

        w.core.saveLetter("Dear {{insurer}}", emptyList())
        rule.waitForIdle()
        rule.onNodeWithText(S("send.ready")).assertDoesNotExist()
        tapText(S("send.policy_number"))
        rule.onNodeWithText(S("page.title")).assertExists()
    }

    @Test fun anEmptySendShowsAddItemsWhichOpensTheList() {
        val w = world(populated = false)
        show(w, Screen.Main(MainTab.Send))
        rule.onNodeWithText(S("send.add_first")).assertExists()
        rule.onNodeWithText(S("send.not_ready")).assertDoesNotExist()
        tapText(S("list.add_items"))
        rule.onNodeWithText(S("list.empty")).assertExists()
    }

    // ---- S11 Policy booklet status ----

    private fun putJob(w: DebugWorld, status: JobStatus, parts: Int = 3, done: Int = 0, nextTryAt: Long = 0) = runBlocking {
        val id = "job1"
        w.core.env.store.putFile(
            "work/$id/payload.json",
            """{"work_id":"$id","source_id":"src1","source_sha256":"x","pages":[],"parts":[${(0 until parts).joinToString(",") { """{"file":"work/$id/part-$it.pdf","bytes":1,"map":[1]}""" }}]}""".toByteArray(),
        )
        if (done > 0) w.core.env.store.putFile("work/$id/progress.json", "[${(0 until done).joinToString(",") { """{"i":$it}""" }}]".toByteArray())
        w.core.env.jobStore.put(CloudJob(id = id, kind = BOOKLET_JOB, status = status, payloadRef = "work/$id/payload.json", nextTryAt = nextTryAt, createdAt = 1,
            // A running job holds its lease, so the queue does not start it again.
            leaseUntil = if (status == JobStatus.RUNNING) w.core.env.clock.nowMs() + 3_600_000L else 0))
    }

    @Test fun theBookletLineSaysReadingAOfBPartsWhileTheJobRuns() {
        val w = world()
        putJob(w, JobStatus.RUNNING, parts = 3, done = 1)
        show(w, Screen.Main(MainTab.Policy))
        rule.onNodeWithText(S("policy.reading_parts", "a" to 2, "b" to 3)).assertExists()
    }

    @Test fun theBookletLineWaitsForSignalOffline() {
        val w = world()
        putJob(w, JobStatus.WAITING)
        w.setOnline(false)
        show(w, Screen.Main(MainTab.Policy))
        rule.onNodeWithText(S("wait.signal")).assertExists()
    }

    @Test fun theBookletLineWaitsForTheCloudWithTheNextTryTime() {
        val w = world()
        val at = w.core.env.clock.nowMs() + 3_600_000L
        putJob(w, JobStatus.WAITING_QUOTA, nextTryAt = at)
        show(w, Screen.Main(MainTab.Policy))
        rule.onNodeWithText(S("wait.cloud_saved", "time" to Format.clock(at))).assertExists()
    }

    @Test fun aFinishedBookletShowsRulesFoundAndPagesAndTheLeftOutListWithEachWhy() {
        val w = world()
        val left = listOf(LeftCard("sub_limit", "Jewelry cap", "Jewelry up to 1,000", "amount"), LeftCard("deadline", "Notice", "within 60 days", "timing"))
        w.core.savePrivate {
            it.copy(
                policySource = BookletSource("src1", leftOut = 2, unreadable = 1, pages = 12),
                bookletResult = BookletResult("src1", found = 4, dropped = 2, left = left, pagesSent = 9, at = w.core.now()),
            )
        }
        show(w, Screen.Main(MainTab.Policy))
        val line = S("policy.rules_found", "n" to 4, "d" to 2) + " " + S("booklet.pages_line", "read" to 9, "left" to 2, "bad" to 1)
        tapText(line)
        rule.onNodeWithText(S("booklet.left_title")).assertExists()
        rule.onNodeWithText("Jewelry cap").assertExists()
        rule.onNodeWithText(S("booklet.why_amount")).assertExists()
        rule.onNodeWithText(S("booklet.why_timing")).assertExists()
    }

    @Test fun aBookletWithPartsNotReadSaysPartlyAndAFailedOneSaysFailed() {
        val w = world()
        w.core.savePrivate { it.copy(bookletResult = BookletResult("src1", found = 3, dropped = 0, failedParts = 1, pagesSent = 5, at = w.core.now())) }
        show(w, Screen.Main(MainTab.Policy))
        rule.onNodeWithText(S("booklet.partly", "n" to 3, "p" to 1)).assertExists()
        w.core.savePrivate { it.copy(bookletResult = it.bookletResult!!.copy(found = 0, failed = true)) }
        rule.waitForIdle()
        rule.onNodeWithText(S("booklet.failed")).assertExists()
    }

    // ---- S08 Doubles ----

    private fun pair(w: DebugWorld, notes: Pair<String, String> = "" to "", photos: Pair<Int, Int> = 0 to 0): Pair<String, String> {
        val room = w.core.workspace.value.orderedRooms.first().id
        val a = w.core.makeItem(room, "Lamp", confirmed = true).copy(
            damageState = "damaged", priceState = "confirmed", unitPriceMinor = 4000, priceChecked = true, damageNote = notes.first,
            photoIds = (1..photos.first).map { "pa$it" }, createdAt = "2026-01-01T00:00:00.000Z",
        )
        val b = w.core.makeItem(room, "lamp", confirmed = true).copy(
            damageState = "damaged", priceState = "confirmed", unitPriceMinor = 9000, priceChecked = true, damageNote = notes.second,
            photoIds = (1..photos.second).map { "pb$it" }, createdAt = "2026-01-02T00:00:00.000Z",
        )
        w.core.saveItem(a)
        w.core.saveItem(b)
        return a.id to b.id
    }

    @Test fun differentPricesAndNotesMustBePickedAndTheMergeKeepsThePicks() {
        val w = world(populated = false)
        val (a, b) = pair(w, notes = "Water to the knee" to "Soaked through")
        show(w, Screen.Doubles)
        rule.onNodeWithText(S("doubles.pick_price")).assertExists()
        rule.onNodeWithText(S("doubles.pick_note")).assertExists()
        rule.onNodeWithText(S("doubles.same")).assertIsNotEnabled()

        tag("pick-price-$b").performScrollTo().performClick()
        tag("pick-price-$b").assertIsSelected()
        rule.onNodeWithText(S("doubles.pick_price")).assertDoesNotExist()
        rule.onNodeWithText(S("doubles.same")).assertIsNotEnabled()
        tag("pick-note-$a").performScrollTo().performClick()
        rule.onNodeWithText(S("doubles.same")).assertIsEnabled()
        tapText(S("doubles.same"))

        val ws = w.core.workspace.value
        assertNull(ws.item(b), "the newer row goes")
        val kept = ws.item(a)!!
        assertEquals(9000L, kept.unitPriceMinor, "the picked price is kept, not the merge rule's")
        assertEquals("Water to the knee", kept.damageNote, "the picked note is kept, not the longer one")
        assertEquals(mapOf<String, Any>("pairs" to 1, "merged" to 1), w.core.telemetry.events.value.last { it.name == "doubles_end" }.params)
    }

    @Test fun moreThan12PhotosMustBeCutTo12BeforeTheMerge() {
        val w = world(populated = false)
        val (a, _) = pair(w, photos = 8 to 7)
        show(w, Screen.Doubles)
        tag("pick-price-$a").performScrollTo().performClick()
        rule.onNodeWithText("${S("doubles.pick_photos")} (12)").assertExists()
        rule.onNodeWithText(S("doubles.same")).assertIsEnabled()
        pick("pick-photo-pa1")
        rule.onNodeWithText("${S("doubles.pick_photos")} (11)").assertExists()
        pick("pick-photo-pb7")
        pick("pick-photo-pb5")
        rule.onNodeWithText(S("doubles.same")).assertIsNotEnabled() // 13 picked
        pick("pick-photo-pb5")
        rule.onNodeWithText("${S("doubles.pick_photos")} (12)").assertExists()
        tapText(S("doubles.same"))
        val kept = w.core.workspace.value.item(a)!!
        assertEquals((2..8).map { "pa$it" } + (1..4).map { "pb$it" } + "pb7", kept.photoIds)
    }
}
