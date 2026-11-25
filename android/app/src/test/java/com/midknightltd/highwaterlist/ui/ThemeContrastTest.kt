package com.midknightltd.highwaterlist.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.midknightltd.hybridkit.a11y.Contrast
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Spec A T36 and R35 on Android: every text and background pair of every palette in Tokens.kt is 4.5 to 1 or more,
 * and a failing pair is named. The pairs are the web list (guards.test.ts) plus the hero card, where Android draws
 * its text on the surface with the water fill at 35% over it. The hero draws every line in p.text (HeroCard), so that
 * is the pair checked there; it was second text and main before, which measured 3.90 and 3.91 on palette C.
 * The ratio and the mixing are the kit's (hybridkit.a11y.Contrast, WCAG 2.2 1.4.3).
 */
class ThemeContrastTest {
    private fun ratio(a: Color, b: Color): Double = Contrast.ratio(a.toArgb(), b.toArgb())

    /** The colour seen where the hero water (alpha 0.35) lies over the card surface. */
    private fun water(p: Palette): Int = Contrast.over(p.heroFill.toArgb(), p.surface.toArgb(), 0.35f)

    private fun pair(name: String, text: Color, background: Color) = Contrast.Pair(name, text.toArgb(), background.toArgb())

    private fun pairs(p: Palette): List<Contrast.Pair> = listOf(
        pair("text on background", p.text, p.background),
        pair("text on surface", p.text, p.surface),
        pair("text on raised", p.text, p.raised),
        pair("secondText on background", p.secondText, p.background),
        pair("secondText on surface", p.secondText, p.surface),
        pair("secondOnRaised on raised", p.secondOnRaised, p.raised),
        pair("mainText on main", p.mainText, p.main),
        pair("deviceChipText on deviceChip", p.deviceChipText, p.deviceChip),
        pair("cloudChipText on cloudChip", p.cloudChipText, p.cloudChip),
        pair("waitingText on waiting", p.waitingText, p.waiting),
        pair("error on background", p.error, p.background),
        // Words drawn in the good and the warning colour (Policy limits, Offer check, Prices notes).
        pair("successText on surface", p.successText, p.surface),
        pair("successText on background", p.successText, p.background),
        pair("warningText on surface", p.warningText, p.surface),
        pair("warningText on background", p.warningText, p.background),
        pair("warningText on raised", p.warningText, p.raised),
        pair("error on surface", p.error, p.surface),
        pair("errorOnRaised on raised", p.errorOnRaised, p.raised),
        // The amber is words on the dark palettes; on the light High Water the words are the link brown (accentText).
        pair("main on background", if (p === Palette.highWaterLight) p.accentText else p.main, p.background),
        pair("main on surface", if (p === Palette.highWaterLight) p.accentText else p.main, p.surface),
        Contrast.Pair("text on hero water", p.text.toArgb(), water(p)),
        // The hero card of the redesign is the water colour from edge to edge.
        Contrast.Pair("text on hero fill", p.text.toArgb(), if (p.name == "A") p.heroFill.toArgb() else water(p)),
    )

    @Test fun t36EveryTextAndBackgroundPairIs45OrMoreAndAFailingPairIsNamed() {
        val fails = listOf(Palette.highWater, Palette.highWaterLight, Palette.dryLand, Palette.blueTarp).flatMap { p ->
            Contrast.faults(pairs(p)).map { "palette ${p.name} $it" }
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
