package com.midknightltd.highwaterlist.ui

import android.graphics.Bitmap
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.midknightltd.highwaterlist.data.saveLetter
import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.debug.FakeDeviceControl
import com.midknightltd.highwaterlist.logic.TestShared
import com.midknightltd.highwaterlist.data.FeatureIds
import com.midknightltd.hybridkit.fake.FakeAnswer
import com.midknightltd.hybridkit.gate.DeviceStatus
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
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A 320 x 568 dp phone at a true 200% text size, with its own bars (24 dp above, 48 dp below), the model download bar
 * and a 260 dp keyboard open: on each form, every text field with focus shows its whole height inside the part of the
 * screen the keyboard leaves, with nothing pinned on top of it, the page over the keyboard keeps a quarter of the
 * screen (142 dp), and the form's main buttons can be brought there, whole.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w320dp-h568dp-xxhdpi")
class KeyboardRoomTest(private val form: String) {
    /** [opens]: what to press first ("tag:..." or "text:..." with a string key). [buttons]: string keys of the main
     *  buttons of a form with no pinned bar ("last:" takes the last with those words); a pinned bar's buttons are found
     *  by themselves. */
    private class Form(val opens: List<String> = emptyList(), val buttons: List<String> = emptyList())

    companion object {
        const val KEYBOARD = 260
        private val forms = linkedMapOf(
            "setup" to Form(buttons = listOf("setup.start")),
            "list add room" to Form(opens = listOf("text:list.add_room"), buttons = listOf("last:list.add_room", "common.cancel")),
            "more claim" to Form(opens = listOf("tag:more-claim"), buttons = listOf("common.save")),
            "more delete step 2" to Form(opens = listOf("tag:more-delete", "tag:more-delete-next"), buttons = listOf("delete.go", "common.cancel")),
            "room rename" to Form(opens = listOf("tag:room-title"), buttons = listOf("common.save")),
            "offer" to Form(),
            "line" to Form(buttons = listOf("line.add")),
            // The rows a typed line gives back, each with its own fields (no model download: the phone reads the line).
            "line rows" to Form(buttons = listOf("common.keep")),
            "prices" to Form(buttons = listOf("common.save")),
            "letter" to Form(opens = listOf("text:letter.edit"), buttons = listOf("common.save")),
            "card limit" to Form(buttons = listOf("card.use")),
            "card date" to Form(buttons = listOf("card.use")),
            "item" to Form(),
            "item new" to Form(),
            "page" to Form(buttons = listOf("common.save")),
        )

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun cases(): List<Array<Any>> = forms.keys.map { arrayOf<Any>(it) }
    }

    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    @Before fun setUp() { TestShared.install(); RuntimeEnvironment.setFontScale(2f); LinearFont.on(2f) }
    @After fun tearDown() { LinearFont.off(); scope.cancel() }

    private fun bars(keyboard: Boolean) {
        val d = rule.density.density
        rule.runOnUiThread {
            val b = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, (24 * d).toInt(), 0, 0))
                .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, (48 * d).toInt()))
            if (keyboard) {
                b.setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, (KEYBOARD * d).toInt()))
                b.setVisible(WindowInsetsCompat.Type.ime(), true)
            }
            ViewCompat.dispatchApplyWindowInsets(rule.activity.findViewById<ViewGroup>(android.R.id.content), b.build())
        }
        rule.waitForIdle()
    }

    private fun SemanticsNode.viewport(): Rect? {
        var p = parent
        while (p != null) {
            if (p.config.contains(SemanticsProperties.VerticalScrollAxisRange)) return p.boundsInRoot
            p = p.parent
        }
        return null
    }

    private fun SemanticsNode.inside(tag: String): Boolean {
        var p: SemanticsNode? = this
        while (p != null) {
            if (p.config.getOrNull(SemanticsProperties.TestTag) == tag) return true
            p = p.parent
        }
        return false
    }

    /** What hides [node]: the keyboard, the edge of its scroll area, or a pinned bottom bar. Empty when it shows whole. */
    private fun covers(node: SemanticsNode, name: String): List<String> {
        val d = rule.density.density
        val root = rule.onAllNodes(isRoot(), useUnmergedTree = true).onFirst().fetchSemanticsNode().boundsInRoot
        val shown = root.bottom - KEYBOARD * d
        val r = node.boundsInRoot
        val out = mutableListOf<String>()
        fun dp(v: Float) = (v / d).toInt()
        // A box taller than the room over the keyboard (a long note) cannot show whole: a quarter of the screen of it is enough.
        val tall = node.size.height > shown - 24 * d
        val whole = if (tall) r.height / d >= 568f / 4f else r.height + 1f >= node.size.height
        if (!whole) out += "$name shows ${dp(r.height)} of ${dp(node.size.height.toFloat())} dp"
        if (r.bottom > shown + 0.5f) out += "$name ends at ${dp(r.bottom)} dp, under the keyboard (from ${dp(shown)})"
        node.viewport()?.let { v ->
            if (r.top < v.top - 0.5f || r.bottom > v.bottom + 0.5f) {
                out += "$name ${dp(r.top)} to ${dp(r.bottom)} dp, its scroll area shows ${dp(v.top)} to ${dp(v.bottom)}"
            }
            if (v.bottom > shown + 0.5f) out += "$name: its scroll area runs under the keyboard (to ${dp(v.bottom)}, keyboard from ${dp(shown)})"
        }
        if (!node.inside("bottom-action")) {
            rule.onAllNodes(hasTestTag("bottom-action"), useUnmergedTree = true).fetchSemanticsNodes().forEach { bar ->
                if (bar.boundsInRoot.overlaps(r)) out += "$name ${dp(r.top)} to ${dp(r.bottom)} dp, the pinned bar covers it from ${dp(bar.boundsInRoot.top)}"
            }
        }
        return out
    }

    private fun picture(name: String) {
        File(CaptureKit.dir, "keyboard").mkdirs()
        val bmp = rule.onAllNodes(isRoot()).onFirst().captureToImage().asAndroidBitmap()
        File(CaptureKit.dir, "keyboard/${name.replace(' ', '-')}.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun eachFieldAndItsButtonsShowWithTheKeyboardOpen() {
        val spec = forms.getValue(form)
        val rows = form == "line rows"
        val read = """{"items":[{"name":"sofa","qty":1,"cat":"furniture","age_years":3,"room":null},{"name":"lamp","qty":2,"cat":"other","age_years":null,"room":null}]}"""
        val w = DebugWorld(scope, device = FakeDeviceControl(if (rows) DeviceStatus.AVAILABLE else DeviceStatus.DOWNLOADING), signedIn = true,
            answers = if (rows) listOf(FakeAnswer(FeatureIds.F2, side = "ON_DEVICE", text = read, times = 3)) else emptyList())
        runBlocking { w.core.start(); w.core.gate.refresh() }
        if (form != "setup") Seed.populated(w.core)
        if (form == "letter") w.core.saveLetter("Dear insurer, here is my list.", emptyList())
        val room = if (form == "setup") "" else w.core.workspace.value.orderedRooms.first().id
        val item = if (form == "setup") "" else w.core.workspace.value.items.values.first().id
        val start: Screen = when (form) {
            "setup" -> Screen.Setup
            "list add room" -> Screen.Main(MainTab.List)
            "more claim", "more delete step 2" -> Screen.Main(MainTab.More)
            "room rename" -> Screen.RoomDetail(room)
            "offer" -> Screen.OfferCheckScreen
            "line", "line rows" -> Screen.LineScreen(room)
            "prices" -> Screen.Prices
            "letter" -> Screen.LetterScreen
            "card limit" -> Screen.RuleCardDetail(NEW_CARD, "sub_limit")
            "card date" -> Screen.RuleCardDetail(NEW_CARD, "deadline")
            "item" -> Screen.ItemDetail(item)
            "item new" -> Screen.ItemDetail("new:$room")
            else -> Screen.PersonalPageScreen
        }
        rule.setContent { HighwaterListApp(w.core, initialScreen = start) }
        rule.waitForIdle()
        bars(keyboard = false)
        if (form != "setup" && !rows) assertEquals(1, rule.onAllNodes(hasTestTag("model-bar"), useUnmergedTree = true).fetchSemanticsNodes().size, "model bar")
        if (rows) {
            rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText)).performTextInput("a sofa 3 years old and 2 lamps")
            rule.onAllNodes(hasText(S("line.add")) and hasClickAction()).onFirst().performScrollTo().performClick()
            rule.waitUntil(10_000) { rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText)).fetchSemanticsNodes().size > 1 }
            rule.waitForIdle()
        }
        for (open in spec.opens) {
            val (kind, what) = open.split(':', limit = 2)
            val node = if (kind == "tag") rule.onNode(hasTestTag(what)) else rule.onAllNodes(hasText(S(what)) and hasClickAction()).onFirst()
            node.performScrollTo().performClick()
            rule.waitForIdle()
        }

        val editable = SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText)
        val count = rule.onAllNodes(editable).fetchSemanticsNodes().size
        assertTrue(count > 0, "$form: text fields")
        val faults = mutableListOf<String>()
        for (i in 0 until count) {
            bars(keyboard = false)
            val field = rule.onAllNodes(editable)[i]
            field.performScrollTo().performClick()
            bars(keyboard = true)
            field.performScrollTo()
            rule.waitForIdle()
            val node = field.fetchSemanticsNode()
            val label = node.config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString(" ").ifBlank { "field ${i + 1}" }
            faults += covers(node, "field ${i + 1} \"$label\"")
            if (i == 0) picture(form)
        }
        // The page over the keyboard keeps a quarter of the screen (568 / 4 = 142 dp), as without the keyboard.
        bars(keyboard = true)
        val d = rule.density.density
        val areas = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange), useUnmergedTree = true)
            .fetchSemanticsNodes().map { it.boundsInRoot.height / d }
        if (areas.isEmpty()) faults += "no page that scrolls"
        areas.filter { it < 568f / 4f }.forEach { faults += "the page over the keyboard is ${it.toInt()} dp (needs 142)" }

        // The main buttons: those of the pinned bar, and any named for a form without one.
        val pinned = SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick) and hasAnyAncestor(hasTestTag("bottom-action"))
        val buttons = mutableListOf<SemanticsNodeInteraction>()
        val inBar = rule.onAllNodes(pinned).fetchSemanticsNodes().size
        for (i in 0 until inBar) buttons += rule.onAllNodes(pinned)[i]
        for (key in spec.buttons) {
            val named = rule.onAllNodes(hasText(S(key.removePrefix("last:"))) and hasClickAction())
            buttons += if (key.startsWith("last:")) named.onLast() else named.onFirst()
        }
        buttons.forEachIndexed { i, b ->
            if (b.fetchSemanticsNode().viewport() != null) runCatching { b.performScrollTo() }
            rule.waitForIdle()
            val node = b.fetchSemanticsNode()
            val words = node.config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString(" ")
            faults += covers(node, "button \"$words\"")
            if (i == 0) picture("$form button")
        }
        val clickable = rule.onAllNodes(hasClickAction()).fetchSemanticsNodes()
            .mapNotNull { n -> n.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ")?.takeIf { it.isNotBlank() } }
        File(CaptureKit.dir, "keyboard/${form.replace(' ', '-')}.txt").writeText("$form fields=$count buttons=${buttons.size} areas=${areas.map { it.toInt() }}\nclickable=$clickable\n")
        assertEquals(emptyList<String>(), faults, form)
    }
}
