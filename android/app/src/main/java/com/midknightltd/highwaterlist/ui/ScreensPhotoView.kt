package com.midknightltd.highwaterlist.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.midknightltd.highwaterlist.data.saveItem

@Composable
fun ScreensPhotoView(
    core: Core,
    photoId: String,
    onBack: () -> Unit,
) {
    val ws by core.workspace.collectAsState()
    val photo = ws.photos[photoId]
    var confirmDelete by remember { mutableStateOf(false) }

    ScreenFrame(
        title = "Photo",
        onBack = onBack,
        backLabel = "Back",
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(240.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(AppTheme.pal.surface),
                contentAlignment = Alignment.Center,
            ) {
                VectorScenes.Room(Modifier.padding(24.dp))
            }

            Text(
                text = "Added Nov 17, 2026",
                style = AppType.money,
                color = AppTheme.pal.secondText,
            )

            val linkedRoom = photo?.roomId?.let { ws.rooms[it] }
            val linkedItems = ws.items.values.filter { it.photoIds.contains(photoId) }

            CardBox {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SectionTitle("Linked to")
                    Text(
                        text = "Room: ${linkedRoom?.name ?: "None"}",
                        style = AppType.body,
                        color = AppTheme.pal.text,
                    )
                    linkedItems.forEach { item ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = item.name,
                                style = AppType.body,
                                color = AppTheme.pal.text,
                            )
                            QuietButton(
                                text = "Remove link",
                                onClick = {
                                    val nextPhotos = item.photoIds - photoId
                                    core.saveItem(item.copy(photoIds = nextPhotos, updatedAt = core.now()))
                                },
                            )
                        }
                    }
                    if (linkedItems.isEmpty()) {
                        Text(
                            text = "No items yet.",
                            style = AppType.small,
                            color = AppTheme.pal.secondText,
                        )
                    }
                }
            }

            SandbagButton(
                text = "Export original",
                primary = false,
                onClick = {},
            )

            Text(
                text = "This file leaves the device when you share it.",
                style = AppType.small,
                color = AppTheme.pal.secondText,
            )

            SandbagButton(
                text = "Delete photo",
                primary = false,
                onClick = { confirmDelete = true },
            )

            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete photo?", style = AppType.title) },
            text = { Text("This will permanently remove this photo from your claim.", style = AppType.body) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        onBack()
                    },
                ) {
                    Text("Delete", color = AppTheme.pal.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text("Cancel", color = AppTheme.pal.text)
                }
            },
        )
    }
}
