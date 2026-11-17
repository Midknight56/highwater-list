package com.midknightltd.highwaterlist.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.midknightltd.highwaterlist.data.Core
import com.midknightltd.highwaterlist.data.addPhoto
import com.midknightltd.highwaterlist.data.addProposals
import com.midknightltd.highwaterlist.data.deviceReady
import com.midknightltd.highwaterlist.data.drop
import com.midknightltd.highwaterlist.data.keep
import com.midknightltd.highwaterlist.logic.LineRow

/**
 * S5 Photo capture and review: one photo in, rows out, each one accepted by the person.
 */
@Composable
fun PhotoScreen(
    core: Core,
    roomId: String,
    nav: NavState,
    modifier: Modifier = Modifier
) {
    val ws by core.workspace.collectAsState()
    var photoId by remember { mutableStateOf<String?>(null) }
    var reading by remember { mutableStateOf(false) }
    var proposalIds by remember { mutableStateOf<List<String>>(emptyMap<String, String>().keys.toList()) }

    fun simulateTakeSamplePhoto() {
        // Creates a sample 1KB photo
        val bytes = ByteArray(1024) { 0x42 }
        val p = core.addPhoto(bytes, roomId, "image/jpeg", 640, 480)
        photoId = p.id
        // Add sample detected proposals
        val rows = core.addProposals(
            listOf(
                LineRow(name = "Sofa", qty = 1, cat = "furniture"),
                LineRow(name = "Coffee table", qty = 1, cat = "furniture"),
                LineRow(name = "Floor lamp", qty = 1, cat = "appliances")
            ),
            roomId,
            source = "device",
            madeBy = "photo",
            photoIds = listOf(p.id)
        )
        proposalIds = rows.map { it.id }
    }

    ScreenFrame(
        title = "Photo",
        modifier = modifier,
        onClose = { nav.back() },
        closeLabel = "Done"
    ) {
        if (photoId == null) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(Tokens.gap)
            ) {
                PhotoWithRows(chip = core.deviceReady)
                Text(
                    text = "Add photos as evidence of your items.",
                    style = Type.body,
                    color = Tokens.p.text
                )
                SandbagButton(
                    text = "Take photo",
                    onClick = { simulateTakeSamplePhoto() }
                )
                SandbagButton(
                    text = "Type them instead",
                    kind = SandbagKind.Second,
                    onClick = { nav.to(Screen.LineScreen(roomId)) }
                )
            }
        } else {
            // Photo displayed
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp)
                    .clip(RoundedCornerShape(Tokens.corner))
                    .background(Tokens.p.surface),
                contentAlignment = Alignment.Center
            ) {
                Text("Photo evidence saved", style = Type.bodyBold, color = Tokens.p.text)
            }

            if (reading) {
                ReadingMark(word = "Reading photo")
            } else if (proposalIds.isNotEmpty()) {
                SectionTitle(text = "Check each item")
                proposalIds.forEach { id ->
                    val item = ws.item(id)
                    if (item != null) {
                        CardBox(modifier = Modifier.fillMaxWidth()) {
                            Column(verticalArrangement = Arrangement.spacedBy(Tokens.inner)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(text = item.name, style = Type.bodyBold, color = Tokens.p.text)
                                    SourceChip(side = item.source)
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(Tokens.gap)
                                ) {
                                    SandbagButton(
                                        text = "Keep",
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            core.keep(listOf(item.id), damageState = "damaged")
                                            proposalIds = proposalIds - item.id
                                        }
                                    )
                                    SandbagButton(
                                        text = "Drop",
                                        modifier = Modifier.weight(1f),
                                        kind = SandbagKind.Second,
                                        onClick = {
                                            core.drop(listOf(item.id))
                                            proposalIds = proposalIds - item.id
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                Text(
                    text = "All items from this photo accepted.",
                    style = Type.bodyBold,
                    color = Tokens.p.text
                )
            }

            SandbagButton(
                text = "Done",
                onClick = { nav.back() }
            )
        }
    }
}
