package com.midknightltd.highwaterlist.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.dp

/*
 * The three tour pictures, the same scenes as the web's art.tsx (WetRoom, PhotoRows, TwoBoxes): drawn in the palette on
 * a 240 x 150 board, no stock art. Decoration only: the words under each picture say what it shows.
 */

@Composable
private fun Scene(modifier: Modifier, draw: DrawScope.() -> Unit) {
    // Cut at the board's edge, as the web picture is.
    Canvas(modifier = modifier.widthIn(max = 280.dp).fillMaxWidth().aspectRatio(240f / 150f).clipToBounds()) {
        scale(scale = size.width / 240f, pivot = Offset.Zero) { draw() }
    }
}

/** A box with a fill, an edge, or both, in board units. */
private fun DrawScope.box(x: Float, y: Float, w: Float, h: Float, r: Float, fill: Color? = null, edge: Color? = null, line: Float = 3f) {
    if (fill != null) drawRoundRect(fill, Offset(x, y), Size(w, h), CornerRadius(r))
    if (edge != null) drawRoundRect(edge, Offset(x, y), Size(w, h), CornerRadius(r), style = Stroke(line))
}

private fun DrawScope.stroke(path: Path, color: Color, width: Float = 3f, dash: PathEffect? = null) =
    drawPath(path, color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = dash))

private fun DrawScope.across(x: Float, y: Float, length: Float, color: Color) =
    drawLine(color, Offset(x, y), Offset(x + length, y), strokeWidth = 3f, cap = StrokeCap.Round)

/** The water line from x = 10: a low wave, 48 units to each rise and fall. */
private fun waterLine(): Path = Path().apply {
    moveTo(10f, 95f)
    var x = 10f
    while (x < 240f) {
        quadraticTo(x + 12f, 92f, x + 24f, 95f)
        quadraticTo(x + 36f, 98f, x + 48f, 95f)
        x += 48f
    }
}

@Composable
fun TourWetRoom(modifier: Modifier = Modifier) {
    val p = Tokens.p
    Scene(modifier) {
        box(10f, 20f, 220f, 120f, 10f, fill = p.surface, edge = p.line, line = 2f)
        drawRect(p.raised, Offset(10f, 95f), Size(220f, 45f))
        stroke(waterLine(), p.main)
        box(30f, 60f, 60f, 40f, 6f, edge = p.text)
        box(150f, 50f, 40f, 55f, 4f, edge = p.text)
        box(95f, 30f, 56f, 100f, 10f, fill = p.background, edge = p.main, line = 4f)
        across(105f, 50f, 36f, p.text)
        across(105f, 62f, 28f, p.text)
        across(105f, 74f, 32f, p.text)
    }
}

/** [device]: whether this phone reads photos itself; the small chip takes that side's colour. */
@Composable
fun TourPhotoRows(device: Boolean, modifier: Modifier = Modifier) {
    val p = Tokens.p
    Scene(modifier) {
        box(40f, 10f, 160f, 70f, 8f, fill = p.raised, edge = p.line, line = 2f)
        drawCircle(p.text, radius = 12f, center = Offset(80f, 40f), style = Stroke(3f))
        stroke(Path().apply {
            moveTo(50f, 75f); relativeLineTo(40f, -25f); relativeLineTo(30f, 18f); relativeLineTo(25f, -15f); relativeLineTo(45f, 22f)
        }, p.text)
        for (i in 0..2) box(40f, 90f + i * 18f, 110f, 12f, 4f, fill = p.surface, edge = p.line, line = 1f)
        box(158f, 92f, 44f, 14f, 7f, fill = if (device) p.deviceChip else p.cloudChip)
    }
}

@Composable
fun TourTwoBoxes(modifier: Modifier = Modifier) {
    val p = Tokens.p
    Scene(modifier) {
        box(20f, 70f, 70f, 60f, 8f, fill = p.surface, edge = p.cloudChip)
        for (i in 0..2) across(32f, 86f + i * 14f, 46f, p.text)
        box(110f, 20f, 110f, 110f, 10f, fill = p.surface, edge = p.deviceChip)
        for (i in 0..3) box(122f + (i % 2) * 50f, 32f + (i / 2) * 50f, 40f, 40f, 6f, fill = p.raised)
        stroke(Path().apply { moveTo(90f, 100f); relativeLineTo(14f, 0f) }, p.main, dash = PathEffect.dashPathEffect(floatArrayOf(4f, 4f)))
    }
}
