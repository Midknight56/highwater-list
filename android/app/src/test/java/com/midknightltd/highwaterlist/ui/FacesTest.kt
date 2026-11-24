package com.midknightltd.highwaterlist.ui

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontListFontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.ResourceFont
import com.midknightltd.highwaterlist.R
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// The redesign's type: words in Atkinson Hyperlegible Next, money and counts in Atkinson Hyperlegible Mono, both
// bundled in the app (res/font) so the look is the same with no signal and on every phone.
class FacesTest {
    private fun fonts(family: FontFamily?): Map<FontWeight, Int> {
        assertTrue(family is FontListFontFamily, "expected a bundled font family, got $family")
        return family.fonts.associate { it.weight to (it as ResourceFont).resId }
    }

    @Test fun wordsUseAtkinsonHyperlegibleNextAtEveryWeightInUse() {
        val words = fonts(Type.body.fontFamily)
        for (weight in listOf(FontWeight.Normal, FontWeight.SemiBold, FontWeight.Bold)) {
            assertEquals(R.font.atkinson_hyperlegible_next, words[weight], "words at $weight")
        }
        for (style in listOf(Type.hero, Type.title, Type.heading, Type.bodyBold)) assertEquals(words, fonts(style.fontFamily))
    }

    @Test fun moneyUsesAtkinsonHyperlegibleMono() {
        for (style in listOf(Type.money, Type.moneyLarge)) {
            val mono = fonts(style.fontFamily)
            assertEquals(R.font.atkinson_hyperlegible_mono, mono[style.fontWeight], "money at ${style.fontWeight}")
        }
    }
}
