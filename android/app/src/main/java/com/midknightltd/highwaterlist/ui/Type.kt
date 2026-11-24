package com.midknightltd.highwaterlist.ui

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.midknightltd.highwaterlist.R

// Bundled fonts (res/font, SIL OFL 1.1, see NOTICE): one variable font file per family, set to each weight in use.
@OptIn(ExperimentalTextApi::class)
private fun family(res: Int, vararg weights: FontWeight) = FontFamily(
    weights.map { Font(res, it, variationSettings = FontVariation.Settings(FontVariation.weight(it.weight))) },
)

object Faces {
    val words: FontFamily = family(R.font.atkinson_hyperlegible_next, FontWeight.Normal, FontWeight.SemiBold, FontWeight.Bold, FontWeight.ExtraBold)
    val mono: FontFamily = family(R.font.atkinson_hyperlegible_mono, FontWeight.Normal, FontWeight.Medium, FontWeight.Bold)
}

object Type {
    val hero get() = TextStyle(fontFamily = Faces.words, fontWeight = FontWeight.Bold, fontSize = 40.sp, lineHeight = 46.sp, color = Tokens.p.text)
    val title get() = TextStyle(fontFamily = Faces.words, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 34.sp, color = Tokens.p.text)
    val heading get() = TextStyle(fontFamily = Faces.words, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 24.sp, color = Tokens.p.text)
    val body get() = TextStyle(fontFamily = Faces.words, fontWeight = FontWeight.Normal, fontSize = 17.sp, lineHeight = 24.sp, color = Tokens.p.text)
    val bodyBold get() = TextStyle(fontFamily = Faces.words, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 24.sp, color = Tokens.p.text)
    val small get() = TextStyle(fontFamily = Faces.words, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp, color = Tokens.p.secondText)
    val smallBold get() = TextStyle(fontFamily = Faces.words, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp, color = Tokens.p.secondText)
    val button get() = TextStyle(fontFamily = Faces.words, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 22.sp)
    val money get() = TextStyle(fontFamily = Faces.mono, fontWeight = FontWeight.Medium, fontSize = 17.sp, lineHeight = 22.sp, color = Tokens.p.text)
    val moneyLarge get() = TextStyle(fontFamily = Faces.mono, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 30.sp, color = Tokens.p.text)
}
