package com.midknightltd.highwaterlist.ui

import androidx.compose.ui.graphics.Color
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Spec A T36 and R35 on Android: every text and background pair of every palette in Tokens.kt is 4.5 to 1 or more,
 * and a failing pair is named. The pairs are the web list (guards.test.ts) plus the hero card, where Android draws
 * its text on the surface with the water fill at 35% over it. The hero draws every line in p.text (HeroCard), so that
 * is the pair checked there; it was second text and main before, which measured 3.90 and 3.91 on palette C.
 */
class ThemeContrastTest {
    private fun channel(c: Float): Double = if (c <= 0.03928f) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    private fun lum(c: Color): Double = 0.2126 * channel(c.red) + 0.7152 * channel(c.green) + 0.0722 * channel(c.blue)
    private fun ratio(a: Color, b: Color): Double {
        val (hi, lo) = listOf(lum(a), lum(b)).sortedDescending()
        return (hi + 0.05) / (lo + 0.05)
    }
    /** The colour seen where the hero water (alpha 0.35) lies over the card surface. */
    private fun water(p: Palette): Color = Color(
        red = p.surface.red + (p.heroFill.red - p.surface.red) * 0.35f,
        green = p.surface.green + (p.heroFill.green - p.surface.green) * 0.35f,
        blue = p.surface.blue + (p.heroFill.blue - p.surface.blue) * 0.35f,
    )

    private fun pairs(p: Palette): List<Triple<String, Color, Color>> = listOf(
        Triple("text on background", p.text, p.background),
        Triple("text on surface", p.text, p.surface),
        Triple("text on raised", p.text, p.raised),
        Triple("secondText on background", p.secondText, p.background),
        Triple("secondText on surface", p.secondText, p.surface),
        Triple("secondOnRaised on raised", p.secondOnRaised, p.raised),
        Triple("mainText on main", p.mainText, p.main),
        Triple("deviceChipText on deviceChip", p.deviceChipText, p.deviceChip),
        Triple("cloudChipText on cloudChip", p.cloudChipText, p.cloudChip),
        Triple("waitingText on waiting", p.waitingText, p.waiting),
        Triple("error on background", p.error, p.background),
        Triple("error on surface", p.error, p.surface),
        Triple("errorOnRaised on raised", p.errorOnRaised, p.raised),
        Triple("main on background", p.main, p.background),
        Triple("main on surface", p.main, p.surface),
        Triple("text on hero water", p.text, water(p)),
    )

    @Test fun t36EveryTextAndBackgroundPairIs45OrMoreAndAFailingPairIsNamed() {
        val fails = listOf(Palette.highWater, Palette.dryLand, Palette.blueTarp).flatMap { p ->
            pairs(p).filter { (_, f, b) -> ratio(f, b) < 4.5 }.map { (name, f, b) -> "palette ${p.name} $name: ${"%.2f".format(ratio(f, b))}" }
        }
        assertEquals(emptyList(), fails)
    }

    /** R35: the spec's numbers for the colours changed in the palette review. */
    @Test fun r35NewPaletteNumbersMatchTheSpec() {
        assertEquals("5.668", "%.3f".format(ratio(Palette.dryLand.mainText, Palette.dryLand.main)), "B main")
        assertEquals("4.672", "%.3f".format(ratio(Palette.dryLand.waitingText, Palette.dryLand.waiting)), "B waiting")
        assertEquals("4.776", "%.3f".format(ratio(Palette.blueTarp.text, Palette.blueTarp.raised)), "C white on raised")
    }
}
