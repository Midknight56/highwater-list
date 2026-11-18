package com.midknightltd.highwaterlist.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.midknightltd.highwaterlist.data.Core
import com.midknightltd.highwaterlist.data.Item
import com.midknightltd.highwaterlist.data.MERGE_PHOTO_MAX
import com.midknightltd.highwaterlist.data.keepBoth
import com.midknightltd.highwaterlist.data.mergePicked
import com.midknightltd.highwaterlist.data.money
import com.midknightltd.highwaterlist.data.pairPicks
import com.midknightltd.highwaterlist.data.pairs
import com.midknightltd.hybridkit.telemetry.capCount

/**
 * S8 Check doubles, as web S08Doubles.tsx: one pair per card. Different prices or notes: the person picks one. More
 * than 12 photos: the person keeps 12. Then "Same item" merges with the picks, or "Two items" keeps both.
 */
@Composable
fun DoublesScreen(
    core: Core,
    nav: NavState,
    modifier: Modifier = Modifier
) {
    val pairs = core.pairs
    // As web S08: start counts the pairs on open; end fires when the last pair is settled.
    val start = remember { pairs.size }
    var merged by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        core.telemetry.log("doubles_start", mapOf("pairs" to capCount(start), "merged" to 0))
    }
    fun settled(m: Boolean) {
        if (m) merged += 1
        if (core.pairs.isEmpty()) core.telemetry.log("doubles_end", mapOf("pairs" to capCount(start), "merged" to capCount(merged)))
    }

    ScreenFrame(
        title = S("doubles.pairs", "n" to pairs.size),
        modifier = modifier,
        onClose = { nav.back() },
        closeLabel = S("common.back")
    ) {
        if (pairs.isEmpty()) {
            EmptyStateView(
                line = S("doubles.empty"),
                button = S("common.done"),
                action = { nav.back() }
            )
        } else {
            val (a, b) = pairs.first()
            key(a.id, b.id) {
                PairCard(core, a, b, onMerge = { price, note, photos -> if (core.mergePicked(a, b, price, note, photos)) settled(true) }, onTwo = { core.keepBoth(a, b); settled(false) })
            }
        }
    }
}

@Composable
private fun PairCard(core: Core, a: Item, b: Item, onMerge: (Item?, Item?, List<String>) -> Unit, onTwo: () -> Unit) {
    val picks = remember(a, b) { pairPicks(a, b) }
    var price by remember { mutableStateOf(if (picks.priceDiff) null else a) }
    var note by remember { mutableStateOf(if (picks.noteDiff) null else a) }
    var photos by remember { mutableStateOf(picks.allPhotos.take(MERGE_PHOTO_MAX)) }
    val ready = price != null && note != null && photos.size <= MERGE_PHOTO_MAX

    Column(verticalArrangement = Arrangement.spacedBy(Tokens.gap)) {
        for (x in listOf(a, b)) {
            CardBox(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Thumb(core = core, photoId = x.photoIds.firstOrNull(), category = x.category)
                        Text(text = x.name, style = Type.bodyBold, color = Tokens.p.text, modifier = Modifier.weight(1f))
                        Text(text = "x${x.qty}", style = Type.small, color = Tokens.p.secondText)
                    }
                    if (picks.priceDiff) {
                        val words = if (x.priceState == "estimate") {
                            "${core.money(x.estLowMinor ?: 0)} to ${core.money(x.estHighMinor ?: 0)}" // typed-ok: web S08 joins the range with the same word
                        } else {
                            core.money(x.unitPriceMinor ?: 0)
                        }
                        PickButton(words, picked = price?.id == x.id, tag = "pick-price-${x.id}") { price = x }
                    }
                    if (picks.noteDiff) {
                        PickButton(x.damageNote.take(60), picked = note?.id == x.id, tag = "pick-note-${x.id}") { note = x }
                    }
                }
            }
        }
        if (picks.priceDiff && price == null) Text(text = S("doubles.pick_price"), style = Type.small, color = Tokens.p.secondText)
        if (picks.noteDiff && note == null) Text(text = S("doubles.pick_note"), style = Type.small, color = Tokens.p.secondText)
        if (picks.photosToPick) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(text = "${S("doubles.pick_photos")} (${photos.size})", style = Type.small, color = Tokens.p.secondText)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    for ((i, p) in picks.allPhotos.withIndex()) {
                        val on = p in photos
                        Thumb(
                            core = core,
                            photoId = p,
                            category = a.category,
                            modifier = Modifier
                                .then(if (on) Modifier.border(3.dp, Tokens.p.main, RoundedCornerShape(Tokens.corner)) else Modifier)
                                .toggleable(value = on) { photos = if (on) photos - p else photos + p }
                                .semantics { contentDescription = "${S("room.photo")} ${i + 1}" }
                                .testTag("pick-photo-$p"),
                        )
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = Tokens.gap),
            horizontalArrangement = Arrangement.spacedBy(Tokens.gap)
        ) {
            SandbagButton(
                text = S("doubles.same"),
                modifier = Modifier.weight(1f),
                enabled = ready,
                onClick = { onMerge(price, note, photos) }
            )
            SandbagButton(
                text = S("doubles.two"),
                modifier = Modifier.weight(1f),
                kind = SandbagKind.Second,
                onClick = onTwo
            )
        }
    }
}

/** One choice of a pair (web aria-pressed): filled when picked. */
@Composable
private fun PickButton(text: String, picked: Boolean, tag: String, onClick: () -> Unit) {
    SandbagButton(
        text = text,
        kind = if (picked) SandbagKind.Main else SandbagKind.Second,
        modifier = Modifier.fillMaxWidth().semantics { selected = picked }.testTag(tag),
        onClick = onClick,
    )
}
