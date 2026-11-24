package com.midknightltd.highwaterlist.ui

import androidx.compose.ui.test.onAllNodesWithText
import org.junit.Assert.assertNull
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.midknightltd.highwaterlist.data.loadWalkthrough
import com.midknightltd.highwaterlist.data.makeItem
import com.midknightltd.highwaterlist.data.money
import com.midknightltd.highwaterlist.data.saveLetter
import com.midknightltd.highwaterlist.data.totals
import com.midknightltd.highwaterlist.data.savePage
import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.logic.ExportFaults
import com.midknightltd.highwaterlist.logic.ListPdfIn
import com.midknightltd.highwaterlist.logic.Shared
import com.midknightltd.highwaterlist.logic.TestShared
import com.midknightltd.highwaterlist.logic.buildLetterPdf
import com.midknightltd.highwaterlist.logic.buildListPdf
import com.midknightltd.highwaterlist.logic.builtinBody
import com.midknightltd.highwaterlist.logic.exportLabels
import com.midknightltd.highwaterlist.logic.exportName
import com.midknightltd.highwaterlist.logic.fullLetter
import com.midknightltd.highwaterlist.logic.mediumDate
import com.midknightltd.highwaterlist.logic.toCsvItem
import com.midknightltd.highwaterlist.logic.toCsvRoom
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/** S17 Export, as web S17Export.tsx: real files in the app cache, one share row per file, web's export_end events. */
@RunWith(RobolectricTestRunner::class)
class ExportTest {
    @get:Rule val rule = createComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val exportDir: File get() = File(context.cacheDir, "export")
    private val sent = mutableListOf<Intent>()

    @Before fun setUp() {
        TestShared.install()
        PDFBoxResourceLoader.init(context)
        exportDir.deleteRecursively()
    }

    private fun world(populated: Boolean = true): DebugWorld {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main))
        runBlocking { w.core.start() }
        if (populated) Seed.populated(w.core)
        return w
    }

    /** The screen with the test share hook and link maker (a Windows test cannot use FileProvider's paths). */
    private fun show(w: DebugWorld) {
        rule.setContent {
            CompositionLocalProvider(
                LocalShareHook provides { sent += it },
                LocalShareUri provides { ctx, f -> Uri.parse("content://${ctx.packageName}.camera/export/${f.name}") },
            ) { HighwaterListApp(core = w.core, initialScreen = Screen.ExportScreen) }
        }
        rule.waitForIdle()
    }

    private fun make() {
        rule.onNodeWithTag("export-make", useUnmergedTree = true).scrollToIfScrolls().performClick()
        rule.waitUntil(10_000) { rule.onAllNodes(androidx.compose.ui.test.hasTestTag("export-done"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
    }

    private fun exports(w: DebugWorld) = w.core.telemetry.events.value.filter { it.name == "export_end" }

    @Test
    fun makeTheFilesWritesPdfAndCsvWithOneShareRowEachAndLogsExportEnd() {
        val w = world()
        show(w)
        make()
        val pdf = exportName(w.core.today(), "pdf")
        val csv = exportName(w.core.today(), "csv")
        assertEquals(setOf(pdf, csv), exportDir.listFiles()!!.map { it.name }.toSet())
        assertTrue(File(exportDir, pdf).readBytes().copyOfRange(0, 5).contentEquals("%PDF-".toByteArray()))
        rule.onNodeWithText(S("export.ready")).assertExists()
        rule.onNodeWithTag("export-file-$pdf", useUnmergedTree = true).assertExists()
        rule.onNodeWithTag("export-file-$csv", useUnmergedTree = true).assertExists()
        val rows = minOf(w.core.confirmedItems.size, 999)
        assertEquals(
            listOf(mapOf("format" to "pdf", "rows" to rows, "ok" to "1"), mapOf("format" to "csv", "rows" to rows, "ok" to "1")),
            exports(w).map { e -> e.params.mapValues { (k, v) -> if (k == "rows") (v as Number).toInt() else v.toString() } },
        )
        // The names made are kept, so the next export on the same day takes a new name, as web does.
        assertEquals(listOf(pdf, csv), w.core.privateData.value.prefs?.exportNames)
    }

    @Test
    fun theWalkthroughCsvIsByteForByteWebsGoldenFile() {
        val w = world(populated = false)
        assertTrue(w.core.loadWalkthrough())
        show(w)
        make()
        val made = File(exportDir, exportName(w.core.today(), "csv")).readBytes()
        val golden = File(TestShared.dir, "fixtures/logic/walkthrough.csv").readBytes()
        assertArrayEquals(golden, made)
    }

    @Test
    fun theListPdfHoldsEachKeptItemItsRoomAndTheTotalAndALongListBreaksPages() {
        val w = world()
        val date = w.core.today()
        val rooms = w.core.rooms.map { it.toCsvRoom() }
        fun pdf(items: List<com.midknightltd.highwaterlist.logic.CsvItem>) = buildListPdf(
            ListPdfIn(
                appName = "x", lossDate = w.core.claim!!.lossDate, currencyPlaces = w.core.claim!!.currencyPlaces, rooms = rooms,
                items = items, personal = w.core.page?.values, paper = "a4", labels = exportLabels(), exportDate = mediumDate(date),
                money = { w.core.money(it) },
            ),
        )
        val doc = PDDocument.load(pdf(w.core.items.map { it.toCsvItem() }))
        val text = PDFTextStripper().getText(doc)
        doc.close()
        for (item in w.core.confirmedItems) {
            assertTrue("the PDF holds ${item.name}", text.contains(item.name))
            assertTrue("the PDF holds its room", text.contains(w.core.workspace.value.room(item.roomId)!!.name))
        }
        val total = S("pdf.total_documented", "amount" to w.core.money(w.core.totals.documented))
        assertTrue("the PDF holds the total line: $total", text.contains(total))

        val room = w.core.workspace.value.orderedRooms.first()
        val many = (1..120).map { n ->
            w.core.makeItem(room.id, "Row $n", 1, "furniture", confirmed = true)
                .copy(unitPriceMinor = 1000L * n, priceState = "confirmed", priceChecked = true, damageState = "destroyed").toCsvItem()
        }
        val long = PDDocument.load(pdf(many))
        // Page 1 is the summary; the table of 120 rows breaks onto more pages (cells wrap, never cut: spec A 3545), every
        // row lands on one of them, and the last footer counts them all.
        val pages = long.numberOfPages
        assertTrue("the table breaks pages", pages >= 3)
        val all = PDFTextStripper().getText(long)
        for (n in 1..120) assertTrue("row $n is in the PDF", Regex("""\bRow $n\b""").containsMatchIn(all))
        val lastPage = PDFTextStripper().apply { startPage = pages; endPage = pages }.getText(long)
        assertTrue("the last footer says $pages of $pages", lastPage.contains(S("pdf.page", "n" to pages, "total" to pages)))
        long.close()
    }

    @Test
    fun theLetterPdfIsTheSavedLetterWithEverySlotFilled() {
        val w = world()
        val body = builtinBody(Shared.text("tables/letter_builtin.txt"), estimates = true, asks = listOf("advance"))
        assertTrue(w.core.saveLetter(body, listOf("advance")))
        assertTrue("the saved body still holds slots", w.core.letter!!.body.contains("{{"))
        val doc = PDDocument.load(buildLetterPdf(fullLetter(w.core, w.core.letter!!.body), "letter", "x", mediumDate(w.core.today())))
        val text = PDFTextStripper().getText(doc)
        doc.close()
        assertFalse("no slot is left", text.contains("{{"))
        assertTrue(text.contains(w.core.money(w.core.totals.documented)))
    }

    @Test
    fun shareSendsTheFileWithAContentLinkAndReadPermission() {
        val w = world()
        show(w)
        make()
        val pdf = exportName(w.core.today(), "pdf")
        rule.onNodeWithTag("export-file-$pdf", useUnmergedTree = true).scrollToIfScrolls().performClick()
        rule.waitForIdle()
        val i = sent.single()
        assertEquals(Intent.ACTION_SEND, i.action)
        assertEquals("application/pdf", i.type)
        assertTrue(i.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        @Suppress("DEPRECATION") val uri = i.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)!!
        assertEquals("content", uri.scheme)
        assertEquals("${context.packageName}.camera", uri.authority)
        assertEquals(pdf, uri.lastPathSegment)
    }

    @Test
    fun aFailedWriteShowsTheFailureAndRetryMakesTheFiles() {
        val w = world()
        show(w)
        ExportFaults.failNextWrite = true
        try {
            rule.onNodeWithTag("export-make", useUnmergedTree = true).scrollToIfScrolls().performClick()
            rule.waitUntil(10_000) { rule.onAllNodes(androidx.compose.ui.test.hasTestTag("export-retry"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        } finally {
            ExportFaults.failNextWrite = false
        }
        rule.onNodeWithText(S("export.failed")).assertExists()
        rule.onNodeWithTag("export-done", useUnmergedTree = true).assertDoesNotExist()
        // As web: the failure logs one export_end with ok "0" and no rows.
        assertEquals(listOf(mapOf("format" to "pdf", "rows" to 0, "ok" to "0")),
            exports(w).map { e -> e.params.mapValues { (k, v) -> if (k == "rows") (v as Number).toInt() else v.toString() } })

        rule.onNodeWithTag("export-retry", useUnmergedTree = true).scrollToIfScrolls().performClick()
        rule.waitUntil(10_000) { rule.onAllNodes(androidx.compose.ui.test.hasTestTag("export-done"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("export-retry", useUnmergedTree = true).assertDoesNotExist()
        assertTrue(File(exportDir, exportName(w.core.today(), "pdf")).exists())
        assertEquals(listOf("0", "1", "1"), exports(w).map { it.params["ok"].toString() })
    }

    @Test
    fun theLetterChoiceWithNoPolicyNumberShowsTheLinkToThePage() {
        val w = world()
        w.core.savePage(w.core.page!!.copy(policyNumber = ""))
        show(w)
        rule.onNodeWithText(S("send.policy_number")).assertDoesNotExist()
        rule.onNodeWithText(S("export.letter")).scrollToIfScrolls().performClick()
        rule.waitForIdle()
        rule.onNodeWithText(S("send.policy_number")).assertExists()
    }

    // Judge walk H7 (18 Nov), as web a99a0d4: an export never ends silent, and never shows an empty "File ready".
    @Test
    fun theLetterAloneWithNoLetterWrittenSaysWriteItFirstAndShowsNoEmptyFileReady() {
        val w = world()
        assertNull(w.core.letter)
        show(w)
        rule.onNodeWithText(S("export.pdf")).scrollToIfScrolls().performClick()
        rule.onNodeWithText(S("export.csv")).scrollToIfScrolls().performClick()
        rule.onNodeWithText(S("export.letter")).scrollToIfScrolls().performClick()
        rule.onNodeWithTag("export-make", useUnmergedTree = true).scrollToIfScrolls().performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithText(S("export.letter_first")).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("export-done", useUnmergedTree = true).assertDoesNotExist()
        assertTrue(exportDir.listFiles().orEmpty().isEmpty())
        // The line takes you to the letter.
        rule.onNodeWithText(S("export.letter_first")).scrollToIfScrolls().performClick()
        rule.waitForIdle()
        rule.onNodeWithText(S("letter.write")).assertExists()
    }

    @Test
    fun theListWithTheLetterTickedAndNoLetterMakesTheListAndSaysTheLetterIsMissing() {
        val w = world()
        show(w)
        rule.onNodeWithText(S("export.csv")).scrollToIfScrolls().performClick()
        rule.onNodeWithText(S("export.letter")).scrollToIfScrolls().performClick()
        make()
        assertEquals(setOf(exportName(w.core.today(), "pdf")), exportDir.listFiles()!!.map { it.name }.toSet())
        rule.onNodeWithText(S("export.letter_first")).assertExists()
    }
}
