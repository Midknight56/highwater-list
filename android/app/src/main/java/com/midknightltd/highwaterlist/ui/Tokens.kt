package com.midknightltd.highwaterlist.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * The three palettes of SPEC 11b, no grey anywhere.
 * Palette A, High Water, is the default.
 */
data class Palette(
    val name: String,
    val dark: Boolean,
    val background: Color,
    val surface: Color,
    val raised: Color,
    val text: Color,
    val secondText: Color,
    val secondOnRaised: Color,
    val line: Color,
    val main: Color,
    val mainText: Color,
    val deviceChip: Color,
    val deviceChipText: Color,
    val cloudChip: Color,
    val cloudChipText: Color,
    val waiting: Color,
    val waitingText: Color,
    val error: Color,
    val errorOnRaised: Color,
    val heroFill: Color,
    // Optional roles from the 2026-11-24 redesign, with the kit's fallbacks.
    val hair: Color = line,
    val ok: Color = text,
    val accentText: Color = text,
) {
    companion object {
        val highWater = Palette(
            name = "A", dark = true,
            background = Color(0xFF0B2233), surface = Color(0xFF12384C), raised = Color(0xFF1A4A62),
            text = Color(0xFFF3FAFF), secondText = Color(0xFFB8D3E0), secondOnRaised = Color(0xFFB8D3E0),
            line = Color(0xFF2C6480), main = Color(0xFFFFB020), mainText = Color(0xFF0B2233),
            deviceChip = Color(0xFF5FE0C0), deviceChipText = Color(0xFF0B2233),
            cloudChip = Color(0xFF7CC4FF), cloudChipText = Color(0xFF0B2233),
            waiting = Color(0xFFF2D9A0), waitingText = Color(0xFF0B2233),
            error = Color(0xFFFF9A8F), errorOnRaised = Color(0xFFFF9A8F), heroFill = Color(0xFF2C6480)
        )

        val dryLand = Palette(
            name = "B", dark = false,
            background = Color(0xFFFFF6E5), surface = Color(0xFFFFFDF7), raised = Color(0xFFFFEFD0),
            text = Color(0xFF0E3B43), secondText = Color(0xFF3F6A70), secondOnRaised = Color(0xFF3F6A70),
            line = Color(0xFFE9D8B8), main = Color(0xFFB93819), mainText = Color(0xFFFFFDF7),
            deviceChip = Color(0xFF157F73), deviceChipText = Color(0xFFFFFDF7),
            cloudChip = Color(0xFF23739A), cloudChipText = Color(0xFFFFFDF7),
            waiting = Color(0xFFB57A00), waitingText = Color(0xFF071F24),
            error = Color(0xFFB3261E), errorOnRaised = Color(0xFFB3261E), heroFill = Color(0xFFF7D9A8)
        )

        val blueTarp = Palette(
            name = "C", dark = true,
            background = Color(0xFF0A4DA6), surface = Color(0xFF0D5FC9), raised = Color(0xFF1B6FE0),
            text = Color(0xFFFFFFFF), secondText = Color(0xFFCFE3FF), secondOnRaised = Color(0xFFFFFFFF),
            line = Color(0xFF3F84E0), main = Color(0xFFFFE14D), mainText = Color(0xFF06264F),
            deviceChip = Color(0xFF7BF1A8), deviceChipText = Color(0xFF06264F),
            cloudChip = Color(0xFFFFFFFF), cloudChipText = Color(0xFF0A4DA6),
            waiting = Color(0xFFFFD9A0), waitingText = Color(0xFF06264F),
            error = Color(0xFFFFE3DF), errorOnRaised = Color(0xFFFFFFFF), heroFill = Color(0xFF3F84E0)
        )

        fun named(name: String?): Palette = when (name?.uppercase()) {
            "B" -> dryLand
            "C" -> blueTarp
            else -> highWater
        }
    }
}

object Tokens {
    var p: Palette = Palette.highWater

    fun setPalette(name: String) {
        p = Palette.named(name)
    }

    // Spacing rules
    val inner = 8.dp
    val edge = 16.dp
    val gap = 12.dp
    val touch = 48.dp
    val buttonHeight = 52.dp
    val chipHeight = 28.dp
    val corner = 14.dp
    val outline = 2.dp
    val hairline = 1.dp
    /** True when the app's boards draw its status chips with no fill of their own and a line edge. */
    val plainChipEdged = false
    val photoMax = 320.dp
}

object AppTheme {
    val pal: Palette get() = Tokens.p
}

typealias AppType = Type

val Palette.success: Color get() = deviceChip
val Palette.warning: Color get() = waiting
