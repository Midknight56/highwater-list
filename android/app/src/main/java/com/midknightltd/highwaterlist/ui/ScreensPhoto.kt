package com.midknightltd.highwaterlist.ui

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import com.midknightltd.highwaterlist.data.Core
import com.midknightltd.highwaterlist.data.CropBox
import com.midknightltd.highwaterlist.data.cropForCloud
import com.midknightltd.highwaterlist.data.markSharedCrop
import com.midknightltd.highwaterlist.data.Why
import com.midknightltd.highwaterlist.data.addPhoto
import com.midknightltd.highwaterlist.data.addProposals
import com.midknightltd.highwaterlist.data.deviceReady
import com.midknightltd.highwaterlist.data.drop
import com.midknightltd.highwaterlist.data.keep
import com.midknightltd.highwaterlist.data.readPhoto
import com.midknightltd.highwaterlist.logic.LineRow
import com.midknightltd.hybridkit.core.Side
import com.midknightltd.hybridkit.gate.GateState
import kotlinx.coroutines.launch

/**
 * S5 Photo: one photo in (camera or picker), saved on this device, read on the device (F1); rows out, each one kept or
 * dropped by the person. With no device model the photo is still saved and the items are typed; the cloud is offered
 * only through the What goes up sheet with the photo shown.
 */
@Composable
fun PhotoScreen(
    core: Core,
    roomId: String,
    nav: NavState,
    modifier: Modifier = Modifier
) {
    val ws by core.workspace.collectAsState()
    val gate by core.gate.state.collectAsState()
    val cloudAvailable = canReadInCloud(core)
    val scope = rememberCoroutineScope()
    var readJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var picked by remember { mutableStateOf<PickedPhoto?>(null) }
    var photoId by remember { mutableStateOf<String?>(null) }
    var reading by remember { mutableStateOf(false) }
    var proposalIds by remember { mutableStateOf<List<String>>(emptyList()) }
    var note by remember { mutableStateOf<String?>(null) }
    var cut by remember { mutableStateOf(false) }
    var noModel by remember { mutableStateOf(false) }
    var missingWhileReady by remember(gate) { mutableStateOf(false) }
    var cropping by remember { mutableStateOf(false) }
    // What happened to the kept rows: asked on the first Keep, like the typed rows, then used for the next ones.
    var damage by remember { mutableStateOf<String?>(null) }
    var askFor by remember { mutableStateOf<List<String>>(emptyList()) }
    fun keepPress(ids: List<String>) = when (val k = photoKeep(damage, ids)) {
        is PhotoKeep.Ask -> askFor = k.ids
        is PhotoKeep.Keep -> { core.keep(k.ids, damageState = k.state); Unit }
    }
    val kind = ws.rooms[roomId]?.kind ?: "other"

    fun read(image: Bitmap, bytes: Int, id: String, cloud: Boolean) {
        reading = true
        note = null
        readJob = scope.launch {
            val out = core.readPhoto(image, bytes, kind, cloud)
            reading = false
            // A cloud read that did not go (Not now, closed) leaves the card as it was; one that went marks the photo.
            if (!cloud) {
                noModel = out.why == Why.NO_MODEL
                missingWhileReady = noModel && core.gate.isReady
            } else if (out.why == null) { noModel = false; core.markSharedCrop(id) }
            cut = out.cut
            note = when (out.why) {
                null, Why.NO_MODEL, Why.DECLINED -> null
                else -> S("photo.error")
            }
            val added = core.addProposals(
                out.rows.map { LineRow(it.name, it.qty, it.cat) },
                roomId,
                source = if (out.side == Side.CLOUD) "cloud" else "device",
                madeBy = "photo",
                photoIds = listOf(id),
            )
            proposalIds = added.map { it.id } + proposalIds
        }
    }

    val actions = rememberPhotoActions { p ->
        if (p == null) return@rememberPhotoActions
        val rec = core.addPhoto(p.jpeg, roomId, "image/jpeg", p.bitmap.width, p.bitmap.height)
        picked = p
        photoId = rec.id
        proposalIds = emptyList()
        read(p.bitmap, p.jpeg.size, rec.id, cloud = false)
    }

    ScreenFrame(
        title = S("photo.review"),
        modifier = modifier,
        onClose = { nav.back() },
        closeLabel = S("common.done")
    ) {
        val p = picked
        val id = photoId
        if (p == null || id == null) {
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Tokens.gap)) {
                PhotoWithRows(chip = core.deviceReady)
                SandbagButton(text = S("photo.take"), onClick = actions.take, modifier = Modifier.testTag("photo-take"))
                SandbagButton(text = S("photo.pick"), kind = SandbagKind.Second, onClick = actions.pick, modifier = Modifier.testTag("photo-pick"))
                SandbagButton(text = S("photo.type_them"), kind = SandbagKind.Second, onClick = { nav.to(Screen.LineScreen(roomId)) })
                ReadModelCard(core, onType = { nav.to(Screen.LineScreen(roomId)) })
            }
        } else if (cropping) {
            CropStep(
                bitmap = p.bitmap,
                onDone = { box ->
                    cropping = false
                    val (crop, bytes) = cropForCloud(p.bitmap, box)
                    read(crop, bytes.size, id, cloud = true)
                },
                onCancel = { cropping = false },
            )
        } else {
            Image(
                bitmap = p.bitmap.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth().heightIn(max = Tokens.photoMax).clip(RoundedCornerShape(Tokens.corner)),
            )

            if (reading) {
                ReadingMark(word = S("common.reading"), onStop = { readJob?.cancel(); reading = false })
            } else if (noModel) {
                Text(text = S("photo.saved"), style = Type.bodyBold, color = Tokens.p.text, modifier = Modifier.testTag("photo-saved"))
                if (cloudAvailable) Text(text = S("gate.missing"), style = Type.small, color = Tokens.p.secondText)
                SandbagButton(text = S("photo.type_them"), onClick = { nav.to(Screen.LineScreen(roomId, id)) }, modifier = Modifier.testTag("photo-type"))
                // "Review photo" only when online and cloud help is allowed (16.A2); it opens the crop step first.
                if (cloudAvailable) {
                    SandbagButton(text = S("photo.review"), kind = SandbagKind.Second, onClick = { cropping = true }, modifier = Modifier.testTag("photo-review"))
                }
                ReadModelCard(
                    core,
                    onType = { nav.to(Screen.LineScreen(roomId, id)) },
                    deviceMissing = missingWhileReady,
                )
            } else {
                note?.takeIf { gate is GateState.Ready || cloudAvailable }?.let { Text(text = it, style = Type.small, color = Tokens.p.error, modifier = Modifier.testTag("photo-note")) }
                val open = proposalIds.filter { ws.item(it)?.confirmed == false }
                if (open.isNotEmpty()) {
                    Text(text = S("photo.what_happened"), style = Type.bodyBold, color = Tokens.p.text)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Tokens.gap)) {
                        SandbagButton(text = S("photo.keep_all"), modifier = Modifier.weight(1f), onClick = { keepPress(open) })
                        SandbagButton(text = S("photo.drop_all"), modifier = Modifier.weight(1f), kind = SandbagKind.Second, onClick = { core.drop(open) })
                    }
                }
                if (askFor.isNotEmpty()) {
                    CardBox(modifier = Modifier.fillMaxWidth().testTag("photo-ask-state")) {
                        Column(verticalArrangement = Arrangement.spacedBy(Tokens.inner)) {
                            Text(text = S("photo.what_happened"), style = Type.bodyBold, color = Tokens.p.text)
                            for (state in listOf("damaged", "destroyed", "missing")) {
                                SandbagButton(
                                    text = S("damage_state.$state"),
                                    modifier = Modifier.fillMaxWidth().testTag("photo-state-$state"),
                                    onClick = { damage = state; core.keep(askFor, damageState = state); askFor = emptyList() },
                                )
                            }
                        }
                    }
                }
                open.forEach { itemId ->
                    val item = ws.item(itemId) ?: return@forEach
                    CardBox(modifier = Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(Tokens.inner)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(text = item.name, style = Type.bodyBold, color = Tokens.p.text, modifier = Modifier.weight(1f))
                                SourceChip(side = item.source)
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Tokens.gap)) {
                                SandbagButton(text = S("common.keep"), modifier = Modifier.weight(1f), onClick = { keepPress(listOf(item.id)) })
                                SandbagButton(text = S("common.drop"), modifier = Modifier.weight(1f), kind = SandbagKind.Second, onClick = { core.drop(listOf(item.id)) })
                            }
                        }
                    }
                }
                if (cut) Text(text = S("photo.more"), style = Type.small, color = Tokens.p.secondText)
                SandbagButton(text = S("photo.add_row"), kind = SandbagKind.Second, onClick = { nav.to(Screen.LineScreen(roomId, id)) })
            }
            SandbagButton(text = S("photo.take"), kind = SandbagKind.Second, onClick = actions.take)
        }
    }
}

/**
 * The crop step before "Review photo" (spec S5): household objects only. The person drags a box; Next sends only that
 * box to the What goes up sheet, which shows the exact crop and its size.
 */
@Composable
private fun CropStep(bitmap: Bitmap, onDone: (CropBox) -> Unit, onCancel: () -> Unit) {
    var box by remember { mutableStateOf(CropBox()) }
    var start by remember { mutableStateOf<Offset?>(null) }
    val line = Tokens.p.text
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Tokens.gap)) {
        Text(text = S("photo.crop_title"), style = Type.bodyBold, color = Tokens.p.text, modifier = Modifier.semantics { heading() })
        Text(text = S("photo.crop_line"), style = Type.small, color = Tokens.p.secondText)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(bitmap.width.toFloat() / bitmap.height.coerceAtLeast(1))
                .testTag("photo-crop")
                .pointerInput(Unit) {
                    fun part(o: Offset) = Offset((o.x / size.width).coerceIn(0f, 1f), (o.y / size.height).coerceIn(0f, 1f))
                    detectDragGestures(
                        onDragStart = { start = part(it) },
                        onDragEnd = { start = null },
                        onDrag = { change, _ ->
                            val s0 = start ?: return@detectDragGestures
                            val q = part(change.position)
                            box = CropBox(minOf(s0.x, q.x), minOf(s0.y, q.y), maxOf(0.05f, kotlin.math.abs(q.x - s0.x)), maxOf(0.05f, kotlin.math.abs(q.y - s0.y)))
                        },
                    )
                },
        ) {
            Image(bitmap = bitmap.asImageBitmap(), contentDescription = null, contentScale = ContentScale.FillBounds, modifier = Modifier.matchParentSize())
            Canvas(modifier = Modifier.matchParentSize()) {
                drawRect(
                    color = line,
                    topLeft = Offset(box.x * size.width, box.y * size.height),
                    size = Size(box.w * size.width, box.h * size.height),
                    style = Stroke(width = 3f * density),
                )
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Tokens.gap)) {
            SandbagButton(text = S("common.next"), modifier = Modifier.weight(1f).testTag("photo-crop-next"), onClick = { onDone(box) })
            SandbagButton(text = S("common.cancel"), modifier = Modifier.weight(1f), kind = SandbagKind.Second, onClick = onCancel)
        }
    }
}

/** A Keep press on photo rows: ask what happened first (as the typed rows do), then keep with the answer given. */
internal sealed interface PhotoKeep {
    data class Ask(val ids: List<String>) : PhotoKeep
    data class Keep(val ids: List<String>, val state: String) : PhotoKeep
}

internal fun photoKeep(picked: String?, ids: List<String>): PhotoKeep = picked?.let { PhotoKeep.Keep(ids, it) } ?: PhotoKeep.Ask(ids)
