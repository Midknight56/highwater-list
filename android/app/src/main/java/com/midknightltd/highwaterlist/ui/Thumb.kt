package com.midknightltd.highwaterlist.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.midknightltd.highwaterlist.data.Core
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The category marks web's Thumb shows when a row has no photo (web/src/ui/thumb.tsx). */
private val GLYPH = mapOf(
    "electronics" to "TV", "appliances" to "AP", "furniture" to "FU", "kitchenware" to "KI", "clothing_shoes" to "CL",
    "bedding_linens" to "BE", "tools_garden" to "TO", "sports_outdoor" to "SP", "toys_games" to "TY",
    "books_media_software" to "BK", "jewelry_watches" to "JW", "art_antiques" to "AR", "cash_papers" to "CA",
    "food_pantry" to "FO", "other" to "OT",
)

/** Reads a stored photo file off the main thread; null when the file is not on this device. */
@Composable
fun rememberStoredImage(core: Core, vararg paths: String?, key: Any? = null): ImageBitmap? = produceState<ImageBitmap?>(null, key, *paths) {
    value = withContext(Dispatchers.IO) {
        paths.filterNotNull().firstNotNullOfOrNull { p ->
            core.env.store.getFile(p)?.let { b -> runCatching { BitmapFactory.decodeByteArray(b, 0, b.size)?.asImageBitmap() }.getOrNull() }
        }
    }
}.value

/** A photo thumbnail from this device's store, or the category mark when the row has no photo here. */
@Composable
fun Thumb(core: Core, photoId: String?, category: String?, big: Boolean = false, modifier: Modifier = Modifier) {
    val meta = photoId?.let { core.workspace.value.photos[it] }
    val img = rememberStoredImage(core, meta?.thumbFile, meta?.file)
    val side = if (big) 96.dp else 48.dp
    val box = modifier.size(side).clip(RoundedCornerShape(Tokens.corner))
    if (img != null) {
        Image(bitmap = img, contentDescription = null, contentScale = ContentScale.Crop, modifier = box.testTag("thumb-photo").clearAndSetSemantics { })
    } else {
        Box(modifier = box.background(AppTheme.pal.raised).testTag("thumb-glyph").clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
            Text(text = GLYPH[category ?: "other"] ?: "OT", style = AppType.small, color = AppTheme.pal.secondText)
        }
    }
}
