package com.midknightltd.highwaterlist.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.midknightltd.highwaterlist.data.Consent
import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.debug.FakeDeviceControl
import com.midknightltd.highwaterlist.logic.TestShared
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.gate.DeviceStatus
import com.midknightltd.hybridkit.preview.PreviewPresenter
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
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
import kotlin.test.assertTrue

/** Spec A T29: a PDF with images only is a scan, so S13 stops before S21 and makes no job. */
@RunWith(RobolectricTestRunner::class)
class ScanStopTest {
    @get:Rule val rule = createComposeRule()

    @Before fun setUp() { TestShared.install() }

    /** Three pages with only drawn boxes on them: no text at all, like a scanned booklet. */
    private fun imagesOnly(): ByteArray = PDDocument().use { d ->
        repeat(3) {
            val page = PDPage(PDRectangle.LETTER)
            d.addPage(page)
            PDPageContentStream(d, page).use { c -> c.addRect(72f, 72f, 400f, 600f); c.fill() }
        }
        ByteArrayOutputStream().also { d.save(it) }.toByteArray()
    }

    @Test fun aScanStopsBeforeTheUpSheetAndMakesNoJob() {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main), device = FakeDeviceControl(DeviceStatus.UNAVAILABLE),
            world = FakeWorld(deviceAvailable = false))
        runBlocking { w.core.start() }
        Seed.populated(w.core)
        w.core.savePrivate { it.copy(consent = Consent(cloudHelpOn = true, adult = "yes", currentCountry = "US", updatedAt = "x")) }
        var sheets = 0
        w.core.whatGoesUp.presenter = PreviewPresenter { sheets++; com.midknightltd.hybridkit.preview.Decision.SEND }
        val pdf = imagesOnly()
        rule.setContent {
            CompositionLocalProvider(LocalPdfSource provides { pdf }) {
                HighwaterListApp(core = w.core, initialScreen = Screen.Booklet)
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag("booklet-pick", useUnmergedTree = true).performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithTextCount(S("booklet.scan")) > 0 }
        rule.onNodeWithText(S("booklet.scan"), useUnmergedTree = true).assertIsDisplayed()
        assertEquals(0, sheets, "the What goes up sheet never opens")
        assertTrue(runBlocking { w.env.jobStore.all() }.isEmpty(), "no job is made")
    }

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithTextCount(text: String): Int =
        onAllNodes(androidx.compose.ui.test.hasText(text), useUnmergedTree = true).fetchSemanticsNodes().size
}
