package com.midknightltd.highwaterlist.ui

import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

// ==========================================
// Signature: The High Water Line & Waterline
// ==========================================

@Composable
fun Waterline(
    color: Color = Tokens.p.main,
    width: Dp = 48.dp,
    moving: Boolean = false,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "waterline") // typed-ok: animation name for tools, never on screen
    val phase by if (moving) {
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "phase" // typed-ok: animation name for tools, never on screen
        )
    } else {
        androidx.compose.runtime.remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    }

    Canvas(modifier = modifier.size(width, 8.dp)) {
        val path = Path()
        val amplitude = 3.dp.toPx()
        val wavelength = 48.dp.toPx()
        val midY = size.height / 2f
        var x = 0f
        val startY = midY + amplitude * sin(phase * 2 * PI.toFloat())
        path.moveTo(0f, startY)
        while (x <= size.width) {
            val y = midY + amplitude * sin(((x / wavelength) + phase) * 2 * PI.toFloat())
            path.lineTo(x, y)
            x += 2f
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
        )
    }
}

@Composable
fun ReadingMark(
    word: String = "Reading",
    modifier: Modifier = Modifier,
    /** Spec A 3a Loading: "A Stop button is always there." Ends the read; null shows no button. */
    onStop: (() -> Unit)? = null,
) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Tokens.gap)) {
    Row(
        modifier = modifier
            .semantics(mergeDescendants = true) {
                contentDescription = word
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Tokens.inner)
    ) {
        Waterline(color = Tokens.p.deviceChip, width = 48.dp, moving = true)
        Text(text = word, style = Type.bodyBold, color = Tokens.p.text)
    }
    if (onStop != null) QuietButton(text = S("common.stop"), onClick = onStop, modifier = Modifier.testTag("read-stop"))
    }
}

// ==========================================
// Buttons
// ==========================================

/** Dashed: the board's outlined action for work that is offered, not required (Suggest prices): no raised edge, a dashed line. */
enum class SandbagKind { Main, Second, Danger, Dashed }

@Composable
fun SandbagButton(
    text: String,
    primary: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: String? = null,
    onClick: () -> Unit,
) {
    SandbagButton(
        text = text,
        onClick = onClick,
        modifier = modifier,
        kind = if (primary) SandbagKind.Main else SandbagKind.Second,
        enabled = enabled,
        icon = icon,
    )
}

@Composable
fun SandbagButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: SandbagKind = SandbagKind.Main,
    enabled: Boolean = true,
    icon: String? = null,
) {
    val fill = when (kind) {
        SandbagKind.Main -> Tokens.p.main
        SandbagKind.Second -> Tokens.p.surface
        SandbagKind.Danger -> Tokens.p.surface
        SandbagKind.Dashed -> Tokens.p.surface
    }
    val ink = when (kind) {
        SandbagKind.Main -> Tokens.p.mainText
        SandbagKind.Second -> Tokens.p.text
        SandbagKind.Danger -> Tokens.p.error
        SandbagKind.Dashed -> Tokens.p.text
    }
    val edge = when (kind) {
        SandbagKind.Main -> Tokens.p.main.copy(alpha = 0.55f)
        SandbagKind.Second -> Tokens.p.line
        SandbagKind.Danger -> Tokens.p.error.copy(alpha = 0.7f)
        SandbagKind.Dashed -> Tokens.p.line
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = Tokens.buttonHeight)
            .padding(bottom = 2.dp)
            .semantics { role = Role.Button }
            .clip(RoundedCornerShape(Tokens.corner))
            .background(if (kind == SandbagKind.Main) Color.Black.copy(alpha = 0.35f) else if (kind == SandbagKind.Dashed) Color.Transparent else edge)
            .padding(bottom = if (kind == SandbagKind.Dashed) 0.dp else 2.dp) // creates the raised / set down 2pt edge effect
            .clip(RoundedCornerShape(Tokens.corner))
            .background(fill)
            .then(
                if (kind == SandbagKind.Dashed) Modifier.drawBehind {
                    drawRoundRect(
                        color = edge,
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(Tokens.corner.toPx()),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(10.dp.toPx(), 7.dp.toPx()))),
                    )
                } else Modifier.border(1.dp, edge, RoundedCornerShape(Tokens.corner))
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = Tokens.inner * 2, vertical = Tokens.inner),
        contentAlignment = Alignment.Center
    ) {
        // An icon sits before the words, in the words' colour; the words name the button.
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (icon != null) AppIcon(icon, tint = ink)
            Text(
                text = shown(text),
                style = Type.button,
                color = ink,
                textAlign = TextAlign.Center,
                modifier = Modifier.asWritten(text),
            )
        }
    }
}

@Composable
fun QuietButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Box(
        modifier = modifier
            .heightIn(min = Tokens.touch)
            .widthIn(min = Tokens.touch)
            .semantics { role = Role.Button }
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = Tokens.inner),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = Type.bodyBold,
            color = if (enabled) Tokens.p.accentText else Tokens.p.accentText.copy(alpha = 0.45f),
            textAlign = TextAlign.Center
        )
    }
}

// ==========================================
// Chips
// ==========================================

enum class ChipKind { Device, Cloud, Waiting, Error, Plain, Edge }

/** A chip's colours. A chip with a fill has no edge; an edged chip sits on the surface with a line edge (boards of 24 Nov 2026). */
data class ChipLook(val fill: Color, val text: Color, val edge: Color?)

fun chipLook(kind: ChipKind, p: Palette, plainEdged: Boolean = Tokens.plainChipEdged): ChipLook = when (kind) {
    ChipKind.Device -> ChipLook(p.deviceChip, p.deviceChipText, null)
    ChipKind.Cloud -> ChipLook(p.cloudChip, p.cloudChipText, null)
    ChipKind.Waiting -> ChipLook(p.waiting, p.waitingText, null)
    ChipKind.Error -> ChipLook(p.error, p.background, null)
    ChipKind.Plain -> if (plainEdged) ChipLook(p.surface, p.text, p.line) else ChipLook(p.raised, p.text, null)
    ChipKind.Edge -> ChipLook(p.surface, p.text, p.line)
}

@Composable
fun ChipView(
    text: String,
    kind: ChipKind = ChipKind.Plain,
    modifier: Modifier = Modifier,
    singleLine: Boolean = false,
    icon: String? = null,
) {
    val look = chipLook(kind, Tokens.p)
    val bg = look.fill
    val fg = look.text

    val shape = RoundedCornerShape(Tokens.chipHeight / 2)
    Box(
        modifier = modifier
            .heightIn(min = Tokens.chipHeight)
            .clip(shape)
            .background(bg)
            .then(if (look.edge != null) Modifier.border(Tokens.outline, look.edge, shape) else Modifier)
            .padding(start = if (icon != null) 8.dp else 12.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            if (icon != null) AppIcon(icon, tint = fg, size = 16.sp)
            Text(
                text = text,
                style = Type.smallBold,
                color = fg,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                softWrap = !singleLine,
                maxLines = if (singleLine) 1 else Int.MAX_VALUE,
                overflow = if (singleLine) TextOverflow.Ellipsis else TextOverflow.Clip,
            )
        }
    }
}

@Composable
fun SourceChip(
    side: String,
    modifier: Modifier = Modifier
) {
    when (side) {
        "device" -> ChipView(text = S("chip.device"), kind = ChipKind.Device, modifier = modifier)
        "cloud" -> ChipView(text = S("chip.cloud"), kind = ChipKind.Cloud, modifier = modifier)
        else -> Unit
    }
}

@Composable
fun SignalChip(
    online: Boolean,
    modifier: Modifier = Modifier
) {
    ChipView(
        text = if (online) S("chip.online") else S("chip.offline"),
        kind = if (online) ChipKind.Plain else ChipKind.Waiting,
        modifier = modifier,
        singleLine = true,
        icon = if (online) "wifi" else "wifi_off",
    )
}

@Composable
fun SyncChip(
    text: String,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    icon: String? = null,
) {
    val m = if (onClick != null) {
        modifier
            .widthIn(min = Tokens.touch)
            .heightIn(min = Tokens.touch)
            .semantics { role = Role.Button }
            .clickable(onClick = onClick)
    } else modifier

    Box(m, contentAlignment = Alignment.Center) {
        ChipView(text = text, kind = ChipKind.Plain, singleLine = true, icon = icon)
    }
}

// ==========================================
// Surfaces & Cards
// ==========================================

@Composable
fun CardBox(
    modifier: Modifier = Modifier,
    raised: Boolean = false,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Tokens.corner))
            .background(if (raised) Tokens.p.raised else Tokens.p.surface)
            .border(1.dp, Tokens.p.line, RoundedCornerShape(Tokens.corner))
            .padding(Tokens.gap)
    ) {
        content()
    }
}

@Composable
fun WaitCard(
    title: String,
    line: String? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Tokens.corner))
            .background(Tokens.p.waiting)
            .padding(Tokens.gap),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(text = title, style = Type.bodyBold, color = Tokens.p.waitingText)
        if (line != null) {
            Text(text = line, style = Type.small, color = Tokens.p.waitingText)
        }
    }
}

@Composable
fun ErrorLine(
    text: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = "!", style = Type.smallBold, color = Tokens.p.error)
        Text(text = text, style = Type.small, color = Tokens.p.error)
    }
}

@Composable
fun SectionTitle(
    text: String,
    modifier: Modifier = Modifier
) {
    Text(
        text = text.uppercase(),
        style = Type.smallBold,
        color = Tokens.p.secondText,
        modifier = modifier
            .fillMaxWidth()
            .semantics { heading() }
    )
}

object VectorScenes {
    @Composable
    fun Room(modifier: Modifier = Modifier) = RoomScene(modifier)
}

@Composable
fun EmptyStateView(
    line: String,
    modifier: Modifier = Modifier,
    button: String? = null,
    action: (() -> Unit)? = null,
    onAction: (() -> Unit)? = null,
    picture: @Composable () -> Unit = { RoomScene(modifier = Modifier.height(120.dp)) }
) {
    val act = action ?: onAction
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = Tokens.gap),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Tokens.gap)
    ) {
        picture()
        Text(
            text = line,
            style = Type.bodyBold,
            color = Tokens.p.text,
            textAlign = TextAlign.Center
        )
        if (button != null && act != null) {
            SandbagButton(text = button, onClick = act)
        }
    }
}

// ==========================================
// Fields & Controls
// ==========================================

@Composable
fun FieldBox(
    label: String,
    modifier: Modifier = Modifier,
    boxModifier: Modifier = Modifier,
    error: String? = null,
    content: @Composable () -> Unit
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(text = label, style = Type.smallBold, color = Tokens.p.secondText)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = Tokens.touch)
                .clip(RoundedCornerShape(10.dp))
                .background(Tokens.p.surface)
                .border(
                    width = if (error == null) 1.dp else 2.dp,
                    color = if (error == null) Tokens.p.line else Tokens.p.error,
                    shape = RoundedCornerShape(10.dp)
                )
                .then(boxModifier)
                .padding(horizontal = Tokens.gap),
            contentAlignment = Alignment.CenterStart
        ) {
            content()
        }
        if (error != null) {
            ErrorLine(text = error)
        }
    }
}

@Composable
fun HintField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    error: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
) {
    HintField(
        label = label,
        hint = placeholder,
        text = value,
        onValueChange = onValueChange,
        modifier = modifier,
        error = error,
        keyboardOptions = keyboardOptions,
    )
}

@Composable
fun HintField(
    label: String,
    hint: String,
    text: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    error: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
) {
    FieldBox(label = label, error = error, modifier = modifier, boxModifier = Modifier.testTag("hint-field-border")) {
        BasicTextField(
            value = text,
            onValueChange = onValueChange,
            textStyle = Type.body,
            cursorBrush = SolidColor(Tokens.p.main),
            keyboardOptions = keyboardOptions,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = Tokens.touch)
                // The label sits above the box, outside the field: TalkBack reads it only from here.
                .semantics { contentDescription = label },
            decorationBox = { innerTextField ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = Tokens.touch)
                        .padding(horizontal = Tokens.inner, vertical = 12.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (text.isEmpty()) {
                        Text(text = hint, style = Type.body, color = Tokens.p.secondText)
                    }
                    innerTextField()
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> ChoiceRow(
    label: String,
    options: List<Pair<T, String>>,
    selection: T? = null,
    selected: T? = selection,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    val active = selected ?: selection
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(text = label, style = Type.smallBold, color = Tokens.p.secondText)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Tokens.gap),
            verticalArrangement = Arrangement.spacedBy(Tokens.gap),
            modifier = Modifier.fillMaxWidth()
        ) {
            options.forEach { (value, title) ->
                val chosen = active == value
                Box(
                    modifier = Modifier
                        .heightIn(min = Tokens.touch)
                        .widthIn(min = Tokens.touch)
                        .clip(CircleShape)
                        .background(if (chosen) Tokens.p.main else Tokens.p.surface)
                        .border(1.dp, if (chosen) Color.Transparent else Tokens.p.line, CircleShape)
                        .clickable { onSelect(value) }
                        .semantics {
                            role = Role.RadioButton
                            this.selected = chosen
                        }
                        .padding(horizontal = 14.dp, vertical = Tokens.inner),
                    contentAlignment = Alignment.Center
                ) {
                    // The chosen chip: a check icon before the words (the words stay the option's own).
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (chosen) Box(Modifier.testTag("chip-check")) { AppIcon("check", tint = Tokens.p.mainText, size = 16.sp) }
                        Text(
                            text = title,
                            style = Type.smallBold,
                            color = if (chosen) Tokens.p.mainText else Tokens.p.text
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun QtyStepper(
    qty: Long,
    onChange: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Tokens.gap)
    ) {
        StepButton("remove", "qty-minus", "${S("item.qty")}: -1", enabled = qty > 1) { onChange(qty - 1) }
        Text(
            text = qty.toString(),
            style = Type.heading,
            color = Tokens.p.text,
            modifier = Modifier.widthIn(min = 32.dp),
            textAlign = TextAlign.Center
        )
        StepButton("add", "qty-plus", "${S("item.qty")}: +1", enabled = qty < 999) { onChange(qty + 1) }
    }
}

/** A square button with an icon (the board's stepper): the touch size, the card corner, a hairline edge. */
@Composable
private fun StepButton(icon: String, tag: String, name: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(Tokens.touch)
            .clip(RoundedCornerShape(Tokens.corner))
            .background(Tokens.p.surface)
            .border(2.dp, Tokens.p.line, RoundedCornerShape(Tokens.corner))
            .testTag(tag)
            .clickable(enabled = enabled, onClick = onClick)
            .semantics { role = Role.Button; contentDescription = name },
        contentAlignment = Alignment.Center
    ) {
        AppIcon(icon, tint = if (enabled) Tokens.p.text else Tokens.p.secondText)
    }
}

@Composable
fun PalettePicker(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(Tokens.inner),
        verticalAlignment = Alignment.CenterVertically
    ) {
        listOf("A", "B", "C").forEach { name ->
            val active = Tokens.p.name == name
            Box(
                modifier = Modifier
                    .size(Tokens.touch)
                    .clip(CircleShape)
                    .background(if (active) Tokens.p.main else Tokens.p.surface)
                    .clickable { Tokens.setPalette(name) }
                    .semantics { role = Role.Button },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = name,
                    style = Type.smallBold,
                    color = if (active) Tokens.p.mainText else Tokens.p.text
                )
            }
        }
    }
}

@Composable
fun PalSwitch(
    title: String,
    on: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    line: String? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            // toggleable, not clickable: TalkBack says "switch, on" (the drawn switch has no state of its own).
            .toggleable(value = on, role = Role.Switch, onValueChange = { onToggle() })
            .padding(horizontal = 12.dp, vertical = Tokens.inner),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(text = title, style = Type.bodyBold, color = Tokens.p.text)
            if (line != null) {
                Text(text = line, style = Type.small, color = Tokens.p.secondText)
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(52.dp)
                    .height(32.dp)
                    .clip(CircleShape)
                    .background(if (on) Tokens.p.deviceChip else Tokens.p.raised)
                    .padding(4.dp),
                contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart
            ) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(if (on) Tokens.p.deviceChipText else Tokens.p.text)
                )
            }
            Text(
                text = if (on) "On" else "Off",
                style = Type.smallBold,
                color = Tokens.p.text,
                modifier = Modifier.widthIn(min = 28.dp)
            )
        }
    }
}

// ==========================================
// Hero Card (S3)
// ==========================================

@Composable
fun HeroCard(
    items: Int,
    documented: String,
    checked: Int,
    fill: Double,
    modifier: Modifier = Modifier,
    estimated: String? = null
) {
    // The whole card is the water colour, with the amber water line along its top (the board of 24 Nov 2026).
    Box(
        modifier = modifier
            .fillMaxWidth()
            .testTag("list-hero")
            .clip(RoundedCornerShape(20.dp))
            // High Water: the water colour edge to edge. The older palettes keep their lighter water over the surface.
            .background(if (Tokens.p.name == "A") Tokens.p.heroFill else androidx.compose.ui.graphics.lerp(Tokens.p.surface, Tokens.p.heroFill, 0.35f))
    ) {
        val line = Tokens.p.main
        Canvas(modifier = Modifier.fillMaxWidth().height(10.dp)) {
            val amp = 3.dp.toPx()
            val wavelength = 60.dp.toPx()
            val path = Path()
            var x = 0f
            path.moveTo(0f, 5.dp.toPx())
            while (x <= size.width) {
                path.lineTo(x, 5.dp.toPx() + amp * sin((x / wavelength) * 2 * PI.toFloat()))
                x += 4f
            }
            drawPath(path = path, color = line, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round))
        }

        // Every line is in the main text colour: on palette C the second text and the main colour are under 4.5 to 1
        // on the water (T36, ThemeContrastTest).
        Column(
            modifier = Modifier.padding(start = Tokens.edge, end = Tokens.edge, top = 24.dp, bottom = Tokens.edge).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            // As web S03 Hero: the item count, the documented amount, how many prices are checked, what is estimated.
            Text(text = if (items == 1) S("list.item_one") else S("list.items", "n" to items), style = Type.hero.copy(fontSize = 44.sp, lineHeight = 48.sp), color = Tokens.p.text)
            Text(text = S("list.documented", "amount" to documented), style = Type.money, color = Tokens.p.text)
            Text(text = S("list.checked", "a" to checked, "b" to items), style = Type.small, color = Tokens.p.text)
            if (estimated != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(Tokens.inner), verticalAlignment = Alignment.Top, modifier = Modifier.padding(top = 4.dp)) {
                    AppIcon("error", tint = Tokens.p.waitingText, modifier = Modifier.clip(CircleShape).background(Tokens.p.waiting))
                    Text(text = S("list.estimated", "amount" to estimated), style = Type.smallBold, color = Tokens.p.text)
                }
            }
        }
    }
}

// ==========================================
// App Mark & Vector Scenes
// ==========================================

@Composable
fun AppMark(
    size: Dp = 28.dp,
    line: Color = Tokens.p.main,
    ink: Color = Tokens.p.text,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val pad = w * 0.18f
        val roofY = h * 0.18f
        val baseY = h * 0.86f

        // House outline
        val house = Path()
        house.moveTo(pad, h * 0.48f)
        house.lineTo(w / 2f, roofY)
        house.lineTo(w - pad, h * 0.48f)
        house.moveTo(pad + w * 0.06f, h * 0.44f)
        house.lineTo(pad + w * 0.06f, baseY)
        house.lineTo(w - pad - w * 0.06f, baseY)
        house.lineTo(w - pad - w * 0.06f, h * 0.44f)
        drawPath(
            path = house,
            color = ink,
            style = Stroke(
                width = maxOf(1.5f, w * 0.06f),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )

        // List bars above water
        for (i in 0..2) {
            val y = h * (0.46f + i * 0.08f)
            val len = w * (if (i == 0) 0.3f else if (i == 1) 0.24f else 0.18f)
            drawLine(
                color = ink,
                start = Offset(w * 0.34f, y),
                end = Offset(w * 0.34f + len, y),
                strokeWidth = maxOf(1.2f, w * 0.04f),
                cap = StrokeCap.Round
            )
        }

        // High water line at 2/3
        val wave = Path()
        val y0 = h * 0.74f
        var x = pad * 0.6f
        var first = true
        while (x <= w - pad * 0.6f) {
            val y = y0 + sin(((x - pad * 0.6f) / (w * 0.22f)) * PI.toFloat() * 2f) * h * 0.035f
            if (first) {
                wave.moveTo(x, y)
                first = false
            } else {
                wave.lineTo(x, y)
            }
            x += 1f
        }
        drawPath(
            path = wave,
            color = line,
            style = Stroke(width = maxOf(2f, w * 0.07f), cap = StrokeCap.Round)
        )
    }
}

@Composable
fun PhoneOverRoom(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.height(140.dp).fillMaxWidth()) {
        val midX = size.width / 2f
        val midY = size.height / 2f
        drawCircle(color = Tokens.p.surface, radius = 50.dp.toPx(), center = Offset(midX, midY))
        drawRoundRect(
            color = Tokens.p.main,
            topLeft = Offset(midX - 25.dp.toPx(), midY - 40.dp.toPx()),
            size = Size(50.dp.toPx(), 80.dp.toPx()),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(10.dp.toPx()),
            style = Stroke(width = 2.dp.toPx())
        )
    }
}

@Composable
fun PhotoWithRows(modifier: Modifier = Modifier, chip: Boolean = false) {
    Canvas(modifier = modifier.height(140.dp).fillMaxWidth()) {
        val midX = size.width / 2f
        val midY = size.height / 2f
        drawCircle(color = Tokens.p.surface, radius = 50.dp.toPx(), center = Offset(midX, midY))
        drawRoundRect(
            color = if (chip) Tokens.p.deviceChip else Tokens.p.main,
            topLeft = Offset(midX - 35.dp.toPx(), midY - 25.dp.toPx()),
            size = Size(70.dp.toPx(), 50.dp.toPx()),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(8.dp.toPx()),
            style = Stroke(width = 2.dp.toPx())
        )
    }
}

@Composable
fun RowsAndPhotos(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.height(140.dp).fillMaxWidth()) {
        val midX = size.width / 2f
        val midY = size.height / 2f
        drawCircle(color = Tokens.p.surface, radius = 50.dp.toPx(), center = Offset(midX, midY))
        drawLine(
            color = Tokens.p.text,
            start = Offset(midX - 30.dp.toPx(), midY - 15.dp.toPx()),
            end = Offset(midX + 30.dp.toPx(), midY - 15.dp.toPx()),
            strokeWidth = 3.dp.toPx(),
            cap = StrokeCap.Round
        )
        drawLine(
            color = Tokens.p.secondText,
            start = Offset(midX - 30.dp.toPx(), midY),
            end = Offset(midX + 15.dp.toPx(), midY),
            strokeWidth = 3.dp.toPx(),
            cap = StrokeCap.Round
        )
        drawLine(
            color = Tokens.p.main,
            start = Offset(midX - 30.dp.toPx(), midY + 15.dp.toPx()),
            end = Offset(midX + 25.dp.toPx(), midY + 15.dp.toPx()),
            strokeWidth = 3.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
}

@Composable
fun RoomScene(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.height(100.dp).fillMaxWidth()) {
        val midX = size.width / 2f
        val baseY = size.height * 0.8f
        // Floor line
        drawLine(
            color = Tokens.p.line,
            start = Offset(midX - 60.dp.toPx(), baseY),
            end = Offset(midX + 60.dp.toPx(), baseY),
            strokeWidth = 2.dp.toPx()
        )
        // Sofa shape
        drawRoundRect(
            color = Tokens.p.raised,
            topLeft = Offset(midX - 35.dp.toPx(), baseY - 30.dp.toPx()),
            size = Size(70.dp.toPx(), 25.dp.toPx()),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(6.dp.toPx())
        )
    }
}

@Composable
fun AppMarkTile(size: Dp = 28.dp, modifier: Modifier = Modifier) {
    // The app icon as a tile, as a home screen shows it: the icon's back layer fills a rounded square and the front
    // layer is drawn at 1.5 times (108 / 72), so its safe zone fills the tile.
    val context = androidx.compose.ui.platform.LocalContext.current
    // Both layers come from the launcher icon itself, so a vector or a picture foreground both work.
    val icon = androidx.compose.runtime.remember(context) {
        androidx.core.content.ContextCompat.getDrawable(context, com.midknightltd.highwaterlist.R.mipmap.ic_launcher)
            as? android.graphics.drawable.AdaptiveIconDrawable
    }
    Box(
        modifier = modifier.size(size).clip(RoundedCornerShape(size * 0.22f)).drawBehind {
            val w = this.size.width.toInt()
            val h = this.size.height.toInt()
            icon?.background?.let { d ->
                d.setBounds(0, 0, w, h)
                drawIntoCanvas { c -> d.draw(c.nativeCanvas) }
            }
            icon?.foreground?.let { d ->
                d.setBounds(-w / 4, -h / 4, w + w / 4, h + h / 4)
                drawIntoCanvas { c -> d.draw(c.nativeCanvas) }
            }
        },
    )
}

/** A 2 pt dashed edge inside the shape. */
fun Modifier.dashedEdge(color: Color, corner: Dp): Modifier = drawBehind {
    val w = 2.dp.toPx()
    drawRoundRect(
        color = color,
        topLeft = Offset(w / 2, w / 2),
        size = Size(size.width - w, size.height - w),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(corner.toPx()),
        style = Stroke(width = w, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))),
    )
}

/**
 * A choice made from a list that opens under the box (the board draws Room and Category this way): the label, the chosen
 * words with the down arrow, and the same options as the chips had.
 */
@Composable
fun <T> DropdownRow(
    label: String,
    options: List<Pair<T, String>>,
    selected: T?,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    val title = options.firstOrNull { it.first == selected }?.second.orEmpty()
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(text = label, style = Type.smallBold, color = Tokens.p.secondText)
        Box {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = Tokens.touch)
                    .clip(RoundedCornerShape(Tokens.corner))
                    .background(Tokens.p.surface)
                    .border(2.dp, Tokens.p.line, RoundedCornerShape(Tokens.corner))
                    .semantics(mergeDescendants = true) { role = Role.DropdownList }
                    .clickable { open = true }
                    .padding(horizontal = 12.dp, vertical = Tokens.inner),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Tokens.gap),
            ) {
                Text(text = title, style = Type.body, color = Tokens.p.text, modifier = Modifier.weight(1f))
                AppIcon("keyboard_arrow_down", tint = Tokens.p.text)
            }
            ThemedDropdown(expanded = open, onDismissRequest = { open = false }, options = options, onSelect = { onSelect(it); open = false })
        }
    }
}
