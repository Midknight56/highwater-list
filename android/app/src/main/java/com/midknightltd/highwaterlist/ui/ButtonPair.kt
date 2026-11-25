package com.midknightltd.highwaterlist.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints

/**
 * Two buttons that share a line, each half of it. When a word of either would not fit in its half (large text on a narrow
 * phone), they sit one under the other, each the full width, so no word splits.
 */
@Composable
fun ButtonPair(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Layout(content = content, modifier = modifier.fillMaxWidth()) { buttons, constraints ->
        val gap = Tokens.gap.roundToPx()
        val width = constraints.maxWidth
        val count = buttons.size.coerceAtLeast(1)
        val share = (width - gap * (count - 1)) / count
        val side = buttons.all { it.minIntrinsicWidth(Constraints.Infinity) <= share }
        val each = if (side) share else width
        val placed = buttons.map { it.measure(Constraints(minWidth = each, maxWidth = each)) }
        val height = if (side) placed.maxOfOrNull { it.height } ?: 0 else placed.sumOf { it.height } + gap * (count - 1)
        layout(width, height) {
            var x = 0
            var y = 0
            for (p in placed) {
                p.placeRelative(x, y)
                if (side) x += p.width + gap else y += p.height + gap
            }
        }
    }
}
