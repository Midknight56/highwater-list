package com.midknightltd.highwaterlist.ui

// The frame shared by every app (redesign of 24 Nov 2026): icons, the status chips, the two-row header (Back or the
// app name with the chips, then the screen's large title), the tab bar with icons, the pinned bar of a task screen,
// and list rows. Words come from strings; nothing here changes what a screen does, only where things sit.
import androidx.compose.ui.unit.Density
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
    val side = with(LocalDensity.current) { size.toDp() }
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
        Text(label ?: S(if (close) "common.close" else "common.back"), style = Type.bodyBold, color = Tokens.p.text)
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
        Box(Modifier.heightIn(min = Tokens.touch), contentAlignment = Alignment.CenterStart) {
            SignalChip(online = online, modifier = Modifier.testTag("chip:signal"))
        }
        SyncChip(text = syncWords, icon = syncIcon, onClick = onOpenLedger, modifier = Modifier.testTag("chip:sync"))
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
            // 12 under the chips: a control that scrolls up under the header stops 12 below them (12 between controls).
            .padding(start = Tokens.edge, end = Tokens.edge, top = 4.dp, bottom = Tokens.gap),
        horizontalArrangement = Arrangement.SpaceBetween,
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        if (back != null) {
            // 12 after Back (outside its touch area), so the chips never sit closer when they share its row.
            BackButton(onClick = back, close = onBack == null && head.close, label = if (onBack == null) head.label else null, modifier = Modifier.padding(end = Tokens.gap))
        } else {
            Row(
                modifier = Modifier.heightIn(min = Tokens.touch).semantics(mergeDescendants = true) { heading() },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Tokens.inner),
            ) {
                AppMark(size = 28.dp)
                Text(title, style = Type.bodyBold, color = Tokens.p.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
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
    Column(modifier = modifier.fillMaxWidth().background(Tokens.p.surface)) {
        Spacer(Modifier.fillMaxWidth().height(Tokens.hairline).background(Tokens.p.hair))
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = Tokens.edge, vertical = 6.dp),
            // 12 between controls (the screen tests' rule; the kit had 4).
            horizontalArrangement = Arrangement.spacedBy(Tokens.gap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MainTab.entries.forEach { tab ->
                val on = current == tab
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 56.dp)
                        .clip(RoundedCornerShape(Tokens.corner))
                        .background(if (on) Tokens.p.raised else Color.Transparent)
                        .semantics(mergeDescendants = true) { role = Role.Tab; selected = on }
                        .clickable { onSelect(tab) }
                        .padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    // The four tabs share one row: at the largest font (2.0) a tab name no longer fits with 8 dp each
                    // side on a 320 dp phone (the active tab's bolder name too), so the tab grows to 1.1 at most. Everything else
                    // grows to the full size.
                    val d = LocalDensity.current
                    CompositionLocalProvider(LocalDensity provides Density(d.density, minOf(d.fontScale, 1.1f))) {
                        AppIcon(tab.icon, tint = if (on) Tokens.p.text else Tokens.p.secondText, fill = on)
                        Text(
                            text = tab.title,
                            style = Type.smallBold.copy(fontWeight = if (on) FontWeight.ExtraBold else FontWeight.SemiBold),
                            color = if (on) Tokens.p.text else Tokens.p.secondText,
                        )
                    }
                }
            }
        }
    }
}

// ---------- Screens ----------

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
        content = content,
    )
}

/**
 * A screen: its large title first, then the content, which scrolls. Back (or Close, when closeLabel is the Close word)
 * goes to header row 1 in place of the app name. [bottom] is the next step of a task screen, pinned to the bottom;
 * the tab bar hides while it shows.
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
    content: @Composable () -> Unit
) {
    val head = LocalHead.current
    val me = remember { Any() }
    val latest by rememberUpdatedState(onClose)
    val isClose = closeLabel == S("common.close")
    val backWord = S("common.back")
    val hasBack = onClose != null
    val hasBottom = bottom != null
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
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Tokens.p.background)
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Tokens.edge)
                .padding(bottom = Tokens.edge),
            verticalArrangement = Arrangement.spacedBy(Tokens.gap)
        ) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = title, style = titleStyle, color = Tokens.p.text, modifier = Modifier.semantics { heading() })
                if (actionText != null && onAction != null) QuietButton(text = actionText, onClick = onAction)
            }
            content()
        }
        if (bottom != null) BottomAction(content = bottom)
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
) {
    Column(modifier = modifier.fillMaxWidth()) {
        if (divider) Spacer(Modifier.padding(start = Tokens.edge).fillMaxWidth().height(Tokens.hairline).background(Tokens.p.hair))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .then(if (onClick != null) Modifier.semantics(mergeDescendants = true) { role = Role.Button }.clickable(onClick = onClick) else Modifier)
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
                    Text(name, style = Type.bodyBold.copy(fontSize = 18.sp), color = Tokens.p.text)
                    if (sub != null) Text(sub, style = Type.small, color = Tokens.p.secondText)
                }
                if (value != null) Text(value, style = Type.body, color = Tokens.p.secondText)
            }
            if (chevron) AppIcon("chevron_right", tint = Tokens.p.secondText)
        }
    }
}
