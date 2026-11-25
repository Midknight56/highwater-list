package com.midknightltd.highwaterlist.ui

import androidx.compose.ui.test.performScrollTo
import android.graphics.Bitmap
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onRoot
import java.io.File

/** The phones the screens must fit: small and common sizes from the last five years, in dp. */
/** fontScale 2.0 is the largest font size in Android settings: no text may be cut there either. */
data class Phone(val name: String, val w: Int, val h: Int, val fontScale: Float = 1f)

val PHONES = listOf(
    Phone("small-360x640", 360, 640),
    Phone("pixel4a-393x851", 393, 851),
    Phone("galaxyA51-412x915", 412, 915),
    Phone("small-360x640-font200", 360, 640, 2f),
    // The smallest phone of the redesign brief: 320 dp wide at the largest text.
    Phone("small-320x640-font200", 320, 640, 2f),
    // The shortest phone of the brief (320 x 568), where the fixed parts leave the least room.
    Phone("small-320x568-font200", 320, 568, 2f),
)

object CaptureKit {
    val dir: File = File(System.getProperty("captures.dir") ?: "build/captures")

    fun save(rule: ComposeContentTestRule, name: String) {
        val bmp = rule.onRoot().captureToImage().asAndroidBitmap()
        val f = File(dir, "$name.png")
        f.parentFile?.mkdirs()
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /**
     * The layout rules, measured on the live tree, in dp. Each problem names the control.
     * Touch size at least 48; every control 16 from the screen's left and right edges; text inside its button with
     * 8 of padding on each side; controls never overlap; neighbours on one row at least 12 apart.
     */
    fun layoutProblems(rule: ComposeContentTestRule, widthDp: Int, density: Float): List<String> {
        val root = rule.onRoot(useUnmergedTree = true).fetchSemanticsNode()
        val out = mutableListOf<String>()
        val clickable = mutableListOf<SemanticsNode>()
        // Only controls a person can reach: a control hidden by clearAndSetSemantics (the screen behind an open sheet,
        // under its scrim) is gone from the merged tree, as from the screen reader, so it is not measured.
        val reachable = rule.onAllNodes(androidx.compose.ui.test.SemanticsMatcher("any node") { true }).fetchSemanticsNodes().map { it.id }.toSet()
        fun walk(n: SemanticsNode) {
            if (n.config.contains(SemanticsActions.OnClick) && n.boundsInRoot.width > 0 && n.id in reachable) clickable += n
            n.children.forEach { walk(it) }
        }
        walk(root)
        fun dp(r: Rect) = Rect(r.left / density, r.top / density, r.right / density, r.bottom / density)
        fun name(n: SemanticsNode): String = n.config.getOrNull(SemanticsProperties.TestTag)
            ?: textOf(n) ?: n.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString() ?: "node ${n.id}"
        val screen = dp(root.boundsInRoot)
        // The whole control, even the part a scroll edge hides: a control half under the footer is still 48 tall.
        fun whole(n: SemanticsNode): Rect = dp(Rect(n.positionInRoot, androidx.compose.ui.geometry.Size(n.size.width.toFloat(), n.size.height.toFloat())))
        for (n in clickable) {
            val seen = dp(n.boundsInRoot)
            if (seen.width <= 0f || seen.height <= 0f) continue
            val b = whole(n)
            val label = name(n)
            if (b.height < 47.5f || b.width < 47.5f) out += "$label: touch size ${b.width.toInt()}x${b.height.toInt()} (needs 48)"
            if (!inSideScroll(n) && (b.left < 15.5f || b.right > widthDp - 15.5f)) out += "$label: ${b.left.toInt()} / ${(widthDp - b.right).toInt()} from the edges (needs 16)"
            for (t in textNodes(n)) {
                val tb = whole(t)
                if (tb.width <= 0f) continue
                if (tb.left - b.left < 7.5f || b.right - tb.right < 7.5f) out += "$label: text ${(tb.left - b.left).toInt()} / ${(b.right - tb.right).toInt()} inside (needs 8)"
            }
        }
        val pairs = clickable.filter { dp(it.boundsInRoot).let { b -> b.bottom > screen.top && b.top < screen.bottom } }
        for (i in pairs.indices) for (j in i + 1 until pairs.size) {
            val a = pairs[i]; val c = pairs[j]
            if (isAncestor(a, c) || isAncestor(c, a)) continue
            val ra = dp(a.boundsInRoot); val rc = dp(c.boundsInRoot)
            val overlapX = minOf(ra.right, rc.right) - maxOf(ra.left, rc.left)
            val overlapY = minOf(ra.bottom, rc.bottom) - maxOf(ra.top, rc.top)
            if (overlapX > 0.5f && overlapY > 0.5f) out += "${name(a)} overlaps ${name(c)}"
            else if (overlapY > 0.5f && -overlapX < 11.5f) out += "${name(a)} and ${name(c)}: ${(-overlapX).toInt()} apart on one row (needs 12)"
            else if (overlapX > 0.5f && -overlapY < 11.5f) out += "${name(a)} and ${name(c)}: ${(-overlapY).toInt()} apart in one column (needs 12)"
        }
        // No raw date on screen: every date reads like "Tue 17 Nov".
        fun allText(n: SemanticsNode): List<String> = listOfNotNull(textOf(n)) + n.children.flatMap { allText(it) }
        for (t in allText(root)) if (Regex("""\b\d{4}-\d{2}-\d{2}""").containsMatchIn(t)) out += "raw date on screen: \"$t\""
        // No cut text: a line that ends in an ellipsis, or text that does not fit its box, loses words.
        fun allNodes(n: SemanticsNode): List<SemanticsNode> = listOf(n) + n.children.flatMap { allNodes(it) }
        for (n in allNodes(root)) {
            val get = n.config.getOrNull(SemanticsActions.GetTextLayoutResult) ?: continue
            val results = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            get.action?.invoke(results)
            for (r in results) {
                val cut = r.multiParagraph.didExceedMaxLines || (0 until r.lineCount).any { r.isLineEllipsized(it) }
                if (cut) out += "cut text: \"${r.layoutInput.text}\""
                // A word broken in two across lines ("Trou / sers") is as bad as a cut one.
                val t = r.layoutInput.text.text
                // Text that scrolls sideways on its own, although every part of it (split at spaces and after
                // hyphens) fits its box, reads as cut off: it should wrap. A single part wider than the box may scroll.
                val slide = n.config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange)?.maxValue?.invoke() ?: 0f
                if (slide > 0.5f) {
                    val fits = Regex("""[^\s-]+-?""").findAll(t).all { part ->
                        r.getBoundingBox(part.range.last).right - r.getBoundingBox(part.range.first).left <= n.size.width + 0.5f
                    }
                    if (fits) out += "scrolls sideways but could wrap: \"$t\""
                }
                for (line in 0 until r.lineCount - 1) {
                    val end = r.getLineEnd(line)
                    if (end !in 1 until t.length || !t[end - 1].isLetterOrDigit() || !t[end].isLetterOrDigit()) continue
                    // An id of 14 or more characters (a model name, a job id) is not a word and may break anywhere in
                    // running text. A heading never holds an id, and a name made of parts has hyphens to break at:
                    // any word cut in those is a fault.
                    val word = Regex("""\S+""").findAll(t).first { end in it.range }.value
                    if (word.length < 14 || '-' in word || n.config.contains(SemanticsProperties.Heading)) out += "word split across lines: \"$t\""
                }
            }
        }
        // A screen's scrolling area must be tall enough to use: when the fixed parts around it (header, title, pinned
        // buttons, tab rows) leave under a quarter of the screen, rows are there but cannot be seen or reached.
        for (n in allNodes(root)) {
            val range = n.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) ?: continue
            if (range.maxValue() <= 0.5f) continue
            val high = n.size.height / density
            if (high < screen.height * 0.25f) out += "scroll area only ${high.toInt()} dp high on a ${screen.height.toInt()} dp screen"
        }
        out += a11yProblems(rule, density)
        out += contrastProblems(rule)
        return out.distinct()
    }

    /**
     * TalkBack, on the merged tree (what TalkBack reads): every control and text field says something (its text or a
     * contentDescription), and moving to the next control never jumps to one wholly above it.
     */
    fun a11yProblems(rule: ComposeContentTestRule, density: Float): List<String> {
        val out = mutableListOf<String>()
        fun all(n: SemanticsNode): List<SemanticsNode> = listOf(n) + n.children.flatMap { all(it) }
        val controls = all(rule.onRoot().fetchSemanticsNode()).filter {
            (it.config.contains(SemanticsActions.OnClick) || it.config.contains(SemanticsActions.SetText)) &&
                it.boundsInRoot.width > 0f && it.boundsInRoot.height > 0f
        }
        fun said(n: SemanticsNode): String = (n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() +
            n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }).joinToString(" ").trim()
        fun where(n: SemanticsNode): String = n.config.getOrNull(SemanticsProperties.TestTag)
            ?: said(n).ifEmpty { "${n.config.getOrNull(SemanticsProperties.Role) ?: "control"} at ${(n.boundsInRoot.left / density).toInt()},${(n.boundsInRoot.top / density).toInt()} dp (${n.config.map { it.key.name }.joinToString()})" }
        for (n in controls) if (said(n).isEmpty()) out += "${where(n)}: no TalkBack name (no text and no contentDescription)"
        for (i in 1 until controls.size) {
            val a = controls[i - 1]; val b = controls[i]
            // Back up = the next control sits wholly above this one, not beside it on the same row.
            val up = (a.boundsInRoot.top - b.boundsInRoot.bottom) / density
            if (up > 0f) out += "focus goes back up: ${where(b)} after ${where(a)} (${(up + b.boundsInRoot.height / density).toInt()} dp up)"
        }
        return out
    }

    /** True inside a row that scrolls sideways, where a control may run past the edge on purpose. */
    /**
     * Drawn text stands out from what is behind it, measured on the pixels (WCAG 2.2 1.4.3): 4.5 to 1 or more, 3 to 1
     * for large text (24 sp, or 18.66 sp bold). The ground is the commonest colour in the text's box; the ink is the
     * colour there that stands out most. Not measured: a control that is off, a text cut by a scroll edge, and the
     * screen behind an open sheet. A palette test cannot catch a text drawn in a colour no pair lists.
     */
    fun contrastProblems(rule: ComposeContentTestRule): List<String> {
        // The test phone draws no end to a press shade (a real screen does), so every press shade is ended first and
        // the colours at rest are measured.
        repeat(10) {
            rule.mainClock.advanceTimeBy(100)
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100))
            rule.waitForIdle()
        }
        val view = (rule.onRoot().fetchSemanticsNode().root as androidx.compose.ui.platform.ViewRootForTest).view
        rule.runOnUiThread { endShades(view.rootView) }
        rule.waitForIdle()
        val root = rule.onRoot(useUnmergedTree = true).fetchSemanticsNode()
        val picture = rule.onRoot().captureToImage().asAndroidBitmap()
        fun all(n: SemanticsNode): List<SemanticsNode> = listOf(n) + n.children.flatMap { all(it) }
        val nodes = all(root)
        val sheet = nodes.lastOrNull { it.config.getOrNull(SemanticsProperties.TestTag)?.endsWith("-sheet") == true }
        fun off(n: SemanticsNode): Boolean = n.config.contains(SemanticsProperties.Disabled) || n.parent?.let { off(it) } == true
        val out = mutableListOf<String>()
        for (n in if (sheet != null) all(sheet) else nodes) {
            val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
            val layout = layouts.firstOrNull() ?: continue
            val words = layout.layoutInput.text.text
            if (words.isBlank() || off(n)) continue
            val box = n.boundsInRoot
            if (box.height + 1 < n.size.height || box.width + 1 < n.size.width) continue
            val x0 = box.left.toInt().coerceAtLeast(0)
            val x1 = box.right.toInt().coerceAtMost(picture.width)
            val y0 = box.top.toInt().coerceAtLeast(0)
            val y1 = box.bottom.toInt().coerceAtMost(picture.height)
            if (x1 - x0 < 4 || y1 - y0 < 4) continue
            val seen = HashMap<Int, Int>()
            for (y in y0 until y1) for (x in x0 until x1) picture.getPixel(x, y).let { seen[it] = (seen[it] ?: 0) + 1 }
            val ground = seen.maxByOrNull { it.value }!!.key
            // A one letter text ("!") at a low test density is all edge pixels, none seen 3 times: then every colour
            // counts. Text drawn in the ground's own colour leaves only the ground, and reads 1 to 1.
            val others = seen.filterKeys { it != ground }
            val inks = others.filterValues { it >= 3 }.keys.ifEmpty { others.keys }
            val best = inks.maxOfOrNull { com.midknightltd.hybridkit.a11y.Contrast.ratio(it, ground) } ?: 1.0
            val style = layout.layoutInput.style
            val size = if (style.fontSize.isSp) style.fontSize.value else 14f
            val large = size >= 24f || (size >= 18.66f && (style.fontWeight?.weight ?: 400) >= 700)
            val needs = if (large) 3.0 else 4.5
            if (best < needs) out += "\"${words.take(40)}\": ${"%.2f".format(best)} to 1 (needs $needs)"
        }
        return out
    }

    private fun endShades(v: android.view.View) {
        v.jumpDrawablesToCurrentState()
        if (v is android.view.ViewGroup) for (i in 0 until v.childCount) endShades(v.getChildAt(i))
    }

    private fun inSideScroll(n: SemanticsNode): Boolean {
        var p = n.parent
        while (p != null) {
            if (p.config.contains(SemanticsProperties.HorizontalScrollAxisRange)) return true
            p = p.parent
        }
        return false
    }

    private fun textOf(n: SemanticsNode): String? = n.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }
    private fun textNodes(n: SemanticsNode): List<SemanticsNode> =
        n.children.flatMap { c -> (if (c.config.contains(SemanticsProperties.Text)) listOf(c) else emptyList()) + textNodes(c) }
    private fun isAncestor(a: SemanticsNode, c: SemanticsNode): Boolean {
        var p = c.parent
        while (p != null) {
            if (p.id == a.id) return true
            p = p.parent
        }
        return false
    }
}

/**
 * A true 200%: every size doubles, as on Android 13 and older and on the design board. Android 14 and newer scale large
 * text less than that (the system's nonlinear curve, held in Compose's FontScaleConverterFactory), so a unit test at
 * font scale 2.0 alone is the easier case. [on] swaps the curve for a straight line at [scale]; [off] puts it back.
 */
object LinearFont {
    private var saved: androidx.collection.SparseArrayCompat<androidx.compose.ui.unit.fontscaling.FontScaleConverter>? = null

    fun on(scale: Float) {
        if (scale < 1.05f) return
        val factory = androidx.compose.ui.unit.fontscaling.FontScaleConverterFactory
        saved = factory.sLookupTables
        val table = androidx.collection.SparseArrayCompat<androidx.compose.ui.unit.fontscaling.FontScaleConverter>()
        table.put((scale * 100f).toInt(), androidx.compose.ui.unit.fontscaling.FontScaleConverterTable(floatArrayOf(1f, 200f), floatArrayOf(scale, 200f * scale)))
        factory.sLookupTables = table
    }

    fun off() {
        saved?.let { androidx.compose.ui.unit.fontscaling.FontScaleConverterFactory.sLookupTables = it }
        saved = null
    }
}

/** A button pinned at the bottom is outside the scroll, so there is nothing to scroll to; any other button is scrolled to. */
fun androidx.compose.ui.test.SemanticsNodeInteraction.scrollToIfScrolls(): androidx.compose.ui.test.SemanticsNodeInteraction {
    try { performScrollTo() } catch (_: AssertionError) { }
    return this
}
