package com.midknightltd.highwaterlist.ui

// The frame shared by every app (redesign of 24 Nov 2026): icons, the status chips, the two-row header (Back or the
// app name with the chips, then the screen's large title), the tab bar with icons, the pinned bar of a task screen,
// and list rows. Words come from strings; nothing here changes what a screen does, only where things sit.
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.Density
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.group
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.serialization.json.jsonPrimitive

// ---------- Icons ----------

private val iconCache = HashMap<String, ImageVector>()

/** Material Symbols path data from the app's own table (Icons.kt, made by tools/icons.mjs), as a vector. */
internal fun iconVector(key: String, color: Color): ImageVector? {
    val d = IconPaths[key] ?: return null
    return iconCache.getOrPut("$key@${color.value}") {
        ImageVector.Builder(name = key, defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 960f, viewportHeight = 960f)
            .apply { group(translationY = 960f) { addPath(pathData = PathParser().parsePathString(d).toNodes(), fill = SolidColor(color)) } }
            .build()
    }
}

/** An icon, sized with the text (so it grows with the phone's font size). Never alone: a word sits beside it. */
@Composable
fun AppIcon(name: String, tint: Color, modifier: Modifier = Modifier, fill: Boolean = false, size: TextUnit = 22.sp) {
    val key = if (fill && IconPaths.containsKey("$name-fill")) "$name-fill" else name
    val vector = iconVector(key, tint) ?: return
    // The board: half the size stays, half grows with the phone's text size (22 sp: 22 dp, then 33 dp at 200%).
    val half = size.value / 2
    val side = (half + half * LocalDensity.current.fontScale).dp
    Image(
        painter = rememberVectorPainter(vector),
        contentDescription = null,
        modifier = modifier.size(side).testTag("icon:$key"),
    )
}

/** The sync chip's icon, beside the words of syncChipWords. */
fun syncChipIcon(syncOn: Boolean, signedIn: Boolean, waiting: Int): String = when {
    syncOn && waiting > 0 -> "hourglass_empty"
    !syncOn || !signedIn -> "check_circle"
    else -> "cloud_done"
}

// ---------- The header ----------

/** What the screen on show puts in header row 1: its Back (or Close), and whether it pins an action at the bottom. */
@Stable
class HeadState {
    var back: (() -> Unit)? by mutableStateOf(null)
    var close: Boolean by mutableStateOf(false)
    /** A screen's own word for leaving (Done), when it is not Back or Close. */
    var label: String? by mutableStateOf(null)
    var hasBottom: Boolean by mutableStateOf(false)
    internal var owner: Any? = null
}

val LocalHead = staticCompositionLocalOf { HeadState() }

/** Gives the header and the screens one HeadState. App wraps the whole shell in it. */
@Composable
fun ProvideHead(content: @Composable () -> Unit) {
    val head = remember { HeadState() }
    CompositionLocalProvider(LocalHead provides head, content = content)
}

/** Back or Close: an icon and the word, a 48 high target. */
@Composable
fun BackButton(onClick: () -> Unit, close: Boolean = false, modifier: Modifier = Modifier, label: String? = null) {
    Row(
        modifier = modifier
            .heightIn(min = Tokens.touch)
            .clip(RoundedCornerShape(Tokens.corner))
            .testTag("btn:back")
            .semantics(mergeDescendants = true) { role = Role.Button }
            .clickable(onClick = onClick)
            .padding(end = Tokens.inner),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        AppIcon(if (close) "close" else if (label != null) "check" else "arrow_back", tint = Tokens.p.text)
        val words = label ?: S(if (close) "common.close" else "common.back")
        Text(shown(words), style = Type.bodyBold, color = Tokens.p.text, modifier = Modifier.asWritten(words))
    }
}

/** The two status chips, each an icon and a word. They wrap under each other when there is no room. */
@Composable
fun StatusChips(online: Boolean, syncWords: String, syncIcon: String, onOpenLedger: (() -> Unit)?, modifier: Modifier = Modifier) {
    FlowRow(
        modifier = modifier,
        // Start aligned: when the chips wrap, each line starts at the content edge.
        horizontalArrangement = Arrangement.spacedBy(Tokens.inner),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        // Highwater List's board draws one chip, the sync one: the signal chip shows only when there is no signal.
        if (!online) Box(Modifier.heightIn(min = Tokens.touch), contentAlignment = Alignment.CenterStart) {
            SignalChip(online = false, modifier = Modifier.testTag("chip:signal"))
        }
        SyncChip(text = syncWords, icon = syncIcon, onClick = onOpenLedger, modifier = Modifier.testTag("chip:sync"))
    }
}

/**
 * For a screen that draws its own body (no ScreenFrame): puts Back in header row 1 and says whether a bar is pinned
 * at the bottom (the tab bar steps aside while one shows).
 */
@Composable
fun HeaderBack(onBack: () -> Unit, hasBottom: Boolean = false) {
    val head = LocalHead.current
    val me = remember { Any() }
    val latest by rememberUpdatedState(onBack)
    SideEffect { head.owner = me; head.back = { latest() }; head.close = false; head.label = null; head.hasBottom = hasBottom }
    DisposableEffect(me) {
        onDispose { if (head.owner === me) { head.owner = null; head.back = null; head.close = false; head.label = null; head.hasBottom = false } }
    }
}

/** Header row 1: Back (or the app icon and name) at the left, the status chips at the right; they wrap when there is no room. */
@Composable
fun TopBar(
    title: String = com.midknightltd.highwaterlist.logic.Shared.json("tables/app.json")["app_name"]?.jsonPrimitive?.content.orEmpty(),
    online: Boolean = true,
    syncWords: String = S("chip.saved_here"),
    syncIcon: String = "check_circle",
    onOpenLedger: (() -> Unit)? = null,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val head = LocalHead.current
    val back = onBack ?: head.back
    FlowRow(
        modifier = modifier
            .fillMaxWidth()
            .background(Tokens.p.background)
            .padding(start = Tokens.edge, end = Tokens.edge, top = 4.dp, bottom = Tokens.gap),
        horizontalArrangement = Arrangement.SpaceBetween,
        // 12 between the rows when the chips wrap under Back or the name (separate controls, true 200% at 320 dp).
        verticalArrangement = Arrangement.spacedBy(Tokens.gap),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        if (back != null) {
            // 12 after Back (outside its touch area), so the chips never sit closer when they share its row.
            BackButton(onClick = back, close = onBack == null && head.close, label = if (onBack == null) head.label else null, modifier = Modifier.padding(end = Tokens.gap))
        } else {
            // The app icon as a tile, the name, and the water line under them (the water line stays in the top bar).
            Column(
                modifier = Modifier.heightIn(min = Tokens.touch).semantics(mergeDescendants = true) { heading() },
                verticalArrangement = Arrangement.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Tokens.inner)) {
                    AppMarkTile(size = 28.dp)
                    // One line always. A name that would end in an ellipsis steps down first (to 70%); only a name too
                    // long even then ends in the ellipsis.
                    var step by remember(title) { mutableFloatStateOf(1f) }
                    Text(title, style = Type.bodyBold.let { it.copy(fontSize = it.fontSize * step, lineHeight = it.lineHeight * step) }, color = Tokens.p.text,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        onTextLayout = { layout -> if (layout.isLineEllipsized(0) && step > 0.7f) step *= 0.95f })
                }
                Waterline(color = Tokens.p.main, width = 140.dp)
            }
        }
        StatusChips(online = online, syncWords = syncWords, syncIcon = syncIcon, onOpenLedger = onOpenLedger)
    }
}

// ---------- Tabs ----------

/** Icon over label. The active tab has the filled icon on a raised tint. */
@Composable
fun BottomBar(
    current: MainTab,
    onSelect: (MainTab) -> Unit,
    modifier: Modifier = Modifier
) {
    // At large text sizes, give full-size labels room by placing up to two tabs per row.
    val scale = LocalDensity.current.fontScale
    val largeText = scale > 1.3f
    val tabsPerRow = if (largeText) 2 else MainTab.entries.size
    val label = Type.smallBold.let {
        if (largeText) it else it.copy(fontSize = it.fontSize * (minOf(scale, 1.1f) / scale))
    }
    Column(modifier = modifier.fillMaxWidth().background(Tokens.p.surface)) {
        Spacer(Modifier.fillMaxWidth().height(Tokens.hairline).background(Tokens.p.hair))
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = Tokens.edge, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(Tokens.gap),
        ) {
            MainTab.entries.chunked(tabsPerRow).forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Tokens.gap),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    row.forEach { tab ->
                        val on = current == tab
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 56.dp)
                                .clip(RoundedCornerShape(Tokens.corner))
                                .background(if (on) Tokens.p.raised else Color.Transparent)
                                .semantics(mergeDescendants = true) { role = Role.Tab; selected = on }
                                .clickable { onSelect(tab) }
                                // 8 dp inside the tab, also for the label's full width box.
                                .padding(horizontal = Tokens.inner, vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            AppIcon(tab.icon, tint = if (on) Tokens.p.text else Tokens.p.secondText, fill = on)
                            Text(
                                text = tab.title,
                                // Use the same tab width for drawing and for Compose's text layout report.
                                modifier = Modifier.fillMaxWidth(),
                                textAlign = TextAlign.Center,
                                style = label.copy(fontWeight = if (on) FontWeight.ExtraBold else FontWeight.SemiBold),
                                color = if (on) Tokens.p.text else Tokens.p.secondText,
                            )
                        }
                    }
                }
            }
        }
    }
}

// ---------- Screens ----------

/**
 * The app's header when it belongs to the page: at a large text size it scrolls with the page. Pinned over two rows of
 * tabs it left a 320 x 568 phone almost no page. Null: the header is pinned above the page.
 */
val LocalPageHead = compositionLocalOf<(@Composable () -> Unit)?> { null }

/** A page that scrolls, with the header at its top when the header belongs to the page. */
@Composable
fun PageScroll(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier = modifier.verticalScroll(rememberScrollState())) {
        LocalPageHead.current?.invoke()
        content()
    }
}

// The app's Type.title sets the size (Highwater List's board: 28).
private val titleStyle @Composable get() = Type.title

@Composable
fun ScreenFrame(
    title: String,
    onBack: () -> Unit,
    backLabel: String = S("common.back"),
    modifier: Modifier = Modifier,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
    bottom: (@Composable () -> Unit)? = null,
    task: Boolean = bottom != null,
    content: @Composable () -> Unit
) {
    ScreenFrame(
        title = title,
        modifier = modifier,
        onClose = onBack,
        closeLabel = backLabel,
        actionText = actionText,
        onAction = onAction,
        bottom = bottom,
        task = task,
        content = content,
    )
}

/**
 * A screen: its large title first, then the content, which scrolls. Back (or Close, when closeLabel is the Close word)
 * goes to header row 1 in place of the app name. [bottom] is the next step of a task screen, pinned to the bottom;
 * the tab bar hides while it shows. [task] hides the tab bar also when a task screen has no one next step to pin.
 */
@Composable
fun ScreenFrame(
    title: String,
    modifier: Modifier = Modifier,
    onClose: (() -> Unit)? = null,
    closeLabel: String = S("common.close"),
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
    bottom: (@Composable () -> Unit)? = null,
    task: Boolean = bottom != null,
    content: @Composable () -> Unit
) {
    val head = LocalHead.current
    val me = remember { Any() }
    val latest by rememberUpdatedState(onClose)
    val isClose = closeLabel == S("common.close")
    val backWord = S("common.back")
    val hasBack = onClose != null
    // A task screen (form, review, sign) has no tab bar, with or without a pinned step.
    val hasBottom = task || bottom != null
    SideEffect {
        head.owner = me
        head.back = if (hasBack) ({ latest?.invoke() }) else null
        head.close = isClose
        head.label = closeLabel.takeIf { hasBack && !isClose && it != backWord }
        head.hasBottom = hasBottom
    }
    DisposableEffect(me) {
        onDispose { if (head.owner === me) { head.owner = null; head.back = null; head.close = false; head.label = null; head.hasBottom = false } }
    }
    // With the keyboard up a tall pinned bar can leave the page almost nothing: when less than a quarter of the
    // screen would stay for the page, the bar is the end of the page and scrolls with it.
    val quarter = (LocalConfiguration.current.screenHeightDp / 4).dp
    val density = LocalDensity.current
    var barHeight by remember { mutableStateOf(0.dp) }
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Tokens.p.background)
    ) {
        val barInPage = bottom != null && barHeight > 0.dp && maxHeight - barHeight < quarter
        val measured = Modifier.onSizeChanged { barHeight = with(density) { it.height.toDp() } }
        Column(modifier = Modifier.fillMaxSize()) {
            PageScroll(Modifier.weight(1f).fillMaxWidth()) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = Tokens.edge).padding(bottom = Tokens.edge),
                    verticalArrangement = Arrangement.spacedBy(Tokens.gap),
                ) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        FitTitle(title)
                        if (actionText != null && onAction != null) QuietButton(text = actionText, onClick = onAction)
                    }
                    content()
                }
                if (bottom != null && barInPage) BottomAction(modifier = measured, content = bottom)
            }
            if (bottom != null && !barInPage) BottomAction(modifier = measured, content = bottom)
        }
    }
}

/**
 * The screen title. It never breaks inside a word: when its longest word is wider than the screen (a long word at
 * 320 dp with the largest text), the title gets smaller until that word fits. Two words may still wrap between them.
 */
@Composable
private fun FitTitle(title: String) {
    val style = titleStyle
    val drawn = shown(title)
    val measurer = rememberTextMeasurer()
    BoxWithConstraints {
        val room = constraints.maxWidth
        // Measure every word as drawn (capitals included) and shrink again until the widest fits: a phone's font scale
        // is not linear, so one step is not always enough.
        val start = remember(drawn, room, style) {
            val words = drawn.split(' ').filter { it.isNotEmpty() }
            var fit = style
            for (i in 0 until 6) {
                val wide = words.maxOfOrNull { measurer.measure(it, fit, softWrap = false, maxLines = 1).size.width } ?: 0
                if (wide <= room || wide == 0) break
                val scale = room.toFloat() / wide * 0.98f
                fit = fit.copy(fontSize = fit.fontSize * scale, lineHeight = fit.lineHeight * scale)
            }
            fit
        }
        // A font that lays out a little wider than it measures: step down until no line ends inside a word.
        var step by remember(drawn, room, style) { mutableFloatStateOf(1f) }
        val fitted = if (step < 1f) start.copy(fontSize = start.fontSize * step, lineHeight = start.lineHeight * step) else start
        Text(text = drawn, style = fitted, color = Tokens.p.text, modifier = Modifier.asWritten(title, asHeading = true), onTextLayout = { layout ->
            val text = layout.layoutInput.text.text
            val broken = (0 until layout.lineCount - 1).any { line ->
                val end = layout.getLineEnd(line, visibleEnd = false)
                end in 1 until text.length && !text[end - 1].isWhitespace() && !text[end].isWhitespace()
            }
            if (broken && step > 0.3f) step *= 0.95f
        })
    }
}

/** The pinned bar of a task screen: the surface, a hairline above, and the screen's next step. */
@Composable
fun BottomAction(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier = modifier.fillMaxWidth().background(Tokens.p.surface).testTag("bottom-action")) {
        Spacer(Modifier.fillMaxWidth().height(Tokens.hairline).background(Tokens.p.hair))
        Box(Modifier.fillMaxWidth().padding(horizontal = Tokens.edge, vertical = Tokens.gap)) { content() }
    }
}

// ---------- Lists ----------

/** Rows in one card. Give every row after the first divider = true. */
@Composable
fun ListCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(Tokens.corner)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Tokens.p.surface)
            .border(1.5.dp, Tokens.p.line, shape),
        content = content,
    )
}

/**
 * One row: an optional lead icon, the name (and a second line), the value and a chevron at the right.
 * The value drops under the name when there is no room.
 */
@Composable
fun ListRow(
    name: String,
    modifier: Modifier = Modifier,
    sub: String? = null,
    value: String? = null,
    lead: String? = null,
    leadTint: Color? = null,
    onClick: (() -> Unit)? = null,
    chevron: Boolean = onClick != null,
    divider: Boolean = false,
    enabled: Boolean = true,
) {
    // 6 dp above and below each row: the tap areas of two rows sit 12 dp apart, with the hairline in the gap.
    Column(modifier = modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        if (divider) Spacer(Modifier.padding(start = Tokens.edge).offset(y = (-6).dp).fillMaxWidth().height(Tokens.hairline).background(Tokens.p.hair))
        val off = onClick != null && !enabled
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .then(if (off) Modifier.background(Tokens.p.raised).dashedEdge(Tokens.p.line, Tokens.corner) else Modifier)
                .then(if (onClick != null) Modifier.semantics(mergeDescendants = true) { role = Role.Button }.clickable(enabled = enabled, onClick = onClick) else Modifier)
                .padding(horizontal = Tokens.edge, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Tokens.gap),
        ) {
            if (lead != null) AppIcon(lead, tint = leadTint ?: Tokens.p.text)
            FlowRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.SpaceBetween,
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    // A name whose longest word is wider than the row steps down until no line ends inside a word.
                    var step by remember(name) { mutableFloatStateOf(1f) }
                    Text(name, style = Type.bodyBold.copy(fontSize = 18.sp * step), color = Tokens.p.text, onTextLayout = { layout ->
                        val text = layout.layoutInput.text.text
                        val broken = (0 until layout.lineCount - 1).any { line ->
                            val end = layout.getLineEnd(line, visibleEnd = false)
                            end in 1 until text.length && !text[end - 1].isWhitespace() && !text[end].isWhitespace()
                        }
                        if (broken && step > 0.5f) step *= 0.95f
                    })
                    if (sub != null) Text(sub, style = Type.small, color = Tokens.p.secondText)
                }
                if (value != null) Text(value, style = Type.body, color = Tokens.p.secondText)
            }
            if (chevron) AppIcon("chevron_right", tint = Tokens.p.secondText)
        }
    }
}
