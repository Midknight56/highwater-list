package com.midknightltd.highwaterlist.ui

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import com.midknightltd.highwaterlist.data.setCloudHelp
import com.midknightltd.highwaterlist.data.setSync
import com.midknightltd.highwaterlist.data.answerEligibility
import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.logic.TestShared
import com.midknightltd.hybridkit.preview.Attachment
import com.midknightltd.hybridkit.preview.Decision
import com.midknightltd.hybridkit.preview.Payload
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Every pop-up and sheet on a 320 x 568 dp phone with a true 200% text size: the delete questions, the lists that open
 * under a box, the leave question, the other device sheet and the send sheet (offline, help off, the two questions,
 * text, photo, PDF). No word splits across two lines, no text is cut, headings included, and each button shows whole.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w320dp-h568dp-xxhdpi")
class SheetWalkTest {
    @get:Rule val rule = createComposeRule()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val found = linkedSetOf<String>()
    private val opened = linkedSetOf<String>()

    @Before fun setUp() {
        TestShared.install()
        RuntimeEnvironment.setFontScale(2f)
        LinearFont.on(2f)
    }

    @After fun tearDown() { LinearFont.off(); scope.cancel() }

    private var round by mutableIntStateOf(0)
    private lateinit var world: DebugWorld
    private var screen: Screen? = null

    private fun newWorld(online: Boolean = true) {
        world = DebugWorld(scope, online = online)
        Seed.populated(world.core)
    }

    private fun show() {
        rule.setContent { key(round) { HighwaterListApp(world.core, initialScreen = screen) } }
        rule.waitForIdle()
    }

    private fun open(next: Screen) {
        screen = next
        // The app keeps its screen history on the core (for a rotation): forget it, so each pass starts on this screen.
        world.core.navHolder = null
        round++
        rule.mainClock.advanceTimeBy(500)
        rule.waitForIdle()
    }

    private fun all(n: SemanticsNode): List<SemanticsNode> = listOf(n) + n.children.flatMap { all(it) }
    private fun windows() = rule.onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes()

    /** Split words, cut text and buttons that do not show whole, in the window on top (a pop-up) or the screen. */
    private fun check(where: String, popupOnly: Boolean) {
        val roots = windows()
        val checked = if (popupOnly) roots.drop(1) else roots
        val density = rule.density.density
        for (n in checked.flatMap { all(it) }) {
            val results = mutableListOf<TextLayoutResult>()
            n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
            for (r in results) {
                val text = r.layoutInput.text.text
                if (r.layoutInput.density.fontScale < 1.99f) found += "$where: not drawn at 200% (${r.layoutInput.density.fontScale}): \"$text\""
                val limited = r.layoutInput.maxLines != Int.MAX_VALUE
                if (!limited && (r.multiParagraph.didExceedMaxLines || (0 until r.lineCount).any { r.isLineEllipsized(it) })) found += "$where: cut text: \"$text\""
                if (!limited && r.didOverflowHeight) found += "$where: text lower than its box needs: \"$text\""
                for (line in 0 until r.lineCount - 1) {
                    val end = r.getLineEnd(line)
                    if (end !in 1 until text.length || !text[end - 1].isLetterOrDigit() || !text[end].isLetterOrDigit()) continue
                    val word = Regex("""\S+""").findAll(text).first { end in it.range }.value
                    val heading = n.config.contains(SemanticsProperties.Heading)
                    if (heading || word.none { it.isDigit() || it in "._/@" }) found += "$where: word split across lines: \"$text\" (\"$word\")"
                }
            }
            if (n.config.contains(SemanticsActions.OnClick) && popupOnly) {
                val left = n.positionInRoot.x / density
                val right = left + n.size.width / density
                if (left < -0.5f || right > 320.5f || n.boundsInRoot.width + 1f < n.size.width) {
                    val words = all(n).flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }.joinToString(" ") { it.text }
                    found += "$where: button \"$words\" does not show whole (${left.toInt()} to ${right.toInt()} of 320)"
                }
            }
        }
    }

    private fun picture(name: String) {
        val file = name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(70)
        File(CaptureKit.dir, "popups").mkdirs()
        // A dialog is its own window: draw that window (a capture of its node gives the screen behind).
        val dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }
        val bmp = if (dialog != null) {
            val decor = dialog.window!!.decorView
            Bitmap.createBitmap(decor.width.coerceAtLeast(1), decor.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888).also { b ->
                rule.runOnUiThread { decor.draw(android.graphics.Canvas(b)) }
            }
        } else rule.onAllNodes(isRoot()).onFirst().captureToImage().asAndroidBitmap()
        File(CaptureKit.dir, "popups/$file.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Opens each control of a screen in turn; when a second window comes up (a dialog or a list), checks it. */
    private fun popups(name: String, at: () -> Screen, prepare: () -> Unit = {}) {
        newWorld()
        open(at())
        prepare()
        val controls = hasClickAction() and hasSetTextAction().not() and isEnabled()
        val count = rule.onAllNodes(controls).fetchSemanticsNodes().size
        for (i in 0 until count) {
            newWorld()
            open(at())
            prepare()
            val node = rule.onAllNodes(controls)
            if (i >= node.fetchSemanticsNodes().size) break
            val n = node[i].fetchSemanticsNode()
            val label = all(n).firstNotNullOfOrNull { it.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { s -> s.text } } ?: "control $i"
            val before = windows().size
            runCatching { node[i].performScrollTo() }
            runCatching { node[i].performClick() }
            rule.mainClock.advanceTimeBy(1000)
            rule.waitForIdle()
            if (windows().size > before) {
                val where = "$name > $label"
                opened += where
                check(where, popupOnly = true)
                picture(where)
            }
        }
    }

    @Test fun everyQuestionAndListKeepsItsWordsWhole() {
        newWorld()
        show()
        fun item() = world.core.workspace.value.items.values.first { it.name == "Sofa" }
        fun room() = world.core.workspace.value.orderedRooms.first().id
        popups("Item", { Screen.ItemDetail(item().id) })
        popups("Item changed, then back", { Screen.ItemDetail(item().id) }) {
            rule.onAllNodes(hasSetTextAction()).onFirst().performTextReplacement("Sofa bed")
            rule.waitForIdle()
        }
        popups("Room renaming", { Screen.RoomDetail(room()) }) {
            rule.onNodeWithTag("room-title", useUnmergedTree = true).performClick()
            rule.waitForIdle()
        }
        popups("Room", { Screen.RoomDetail(room()) })
        popups("Policy", { Screen.Main(MainTab.Policy) })
        popups("More", { Screen.Main(MainTab.More) })
        popups("Setup", { Screen.Setup })
        popups("Export", { Screen.ExportScreen })

        File(CaptureKit.dir, "popups").mkdirs()
        File(CaptureKit.dir, "popups/opened.txt").writeText(opened.joinToString("\n"))
        assertTrue(opened.size >= 5, "the walk opened too few pop-ups: $opened")
        assertEquals(emptyList<String>(), found.toList(), "pop-ups at 320 x 568 with 200% text")
    }

    /** The cards that open inside More: each one, the second delete step, the sync question and the signed in account. */
    @Test fun theCardsInMoreKeepTheirWordsWhole() {
        newWorld()
        show()
        fun card(where: String, tags: List<String>, signedIn: Boolean = false, syncOff: Boolean = false) {
            world = DebugWorld(scope, signedIn = signedIn)
            Seed.populated(world.core)
            if (syncOff) world.core.setSync(false)
            open(Screen.Main(MainTab.More))
            for (tag in tags) {
                rule.onNodeWithTag(tag, useUnmergedTree = true).performScrollTo().performClick()
                rule.waitForIdle()
            }
            check(where, popupOnly = false)
            picture(where)
        }
        for (name in listOf("claim", "account", "copy", "restore", "older", "walkthrough", "delete")) card("More $name", listOf("more-$name"))
        card("More delete step 2", listOf("more-delete", "more-delete-next"))
        card("More sync question", listOf("more-sync"), syncOff = true)
        card("More signed in", listOf("more-account"), signedIn = true)
        assertEquals(emptyList<String>(), found.toList(), "cards in More at 320 x 568 with 200% text")
    }

    @Test fun theSheetsKeepTheirWordsWhole() {
        newWorld(online = true)
        show()
        open(Screen.Main(MainTab.List))
        // The other device sheet.
        val field = world.core.javaClass.getDeclaredField("conflictsFlow").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val conflicts = field.get(world.core) as kotlinx.coroutines.flow.MutableStateFlow<Set<String>>
        val itemId = world.core.workspace.value.items.values.first().id
        for (key in listOf("claim", "items/$itemId")) {
            rule.runOnUiThread { conflicts.value = setOf(key) }
            rule.waitForIdle()
            check("Other device sheet ($key)", popupOnly = false)
            picture("Other device sheet ${key.substringBefore('/')}")
            rule.runOnUiThread { conflicts.value = emptySet() }
            rule.waitForIdle()
        }
        // The send sheet.
        fun sheet(where: String, payload: Payload) {
            rule.runOnUiThread { world.core.sheetFlow.value = com.midknightltd.highwaterlist.data.Core.SheetRequest(payload, CompletableDeferred<Decision>()) }
            rule.waitForIdle()
            rule.onNodeWithTag("up-sheet", useUnmergedTree = true).assertExists()
            check(where, popupOnly = false)
            picture(where)
            rule.runOnUiThread { world.core.sheetFlow.value = null }
            rule.waitForIdle()
        }
        val text = Payload("F2_line", "two lamps and a coffee table", emptyList())
        runBlocking { world.core.start() }
        sheet("Send sheet, help off", text)
        rule.runOnUiThread { world.core.setCloudHelp(true) }
        rule.waitForIdle()
        sheet("Send sheet, two questions", text)
        rule.runOnUiThread { world.core.answerEligibility(true, "US") }
        rule.waitForIdle()
        sheet("Send sheet, text", text)
        sheet("Send sheet, photo", Payload("F1_photo", "What is in this room", listOf(Attachment("image", 1_234_567, "living-room-photo.jpg"))))
        sheet("Send sheet, booklet", Payload("F4_booklet", "The booklet pages", listOf(Attachment("pdf", 8_765_432, "household-contents-policy-booklet.pdf"))))
        assertEquals(emptyList<String>(), found.toList(), "sheets at 320 x 568 with 200% text")
    }
}
