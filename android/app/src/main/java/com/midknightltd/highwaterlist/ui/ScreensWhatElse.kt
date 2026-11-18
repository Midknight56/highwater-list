package com.midknightltd.highwaterlist.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.midknightltd.highwaterlist.data.Core
import com.midknightltd.highwaterlist.data.addProposals
import com.midknightltd.highwaterlist.data.drop
import com.midknightltd.highwaterlist.data.roomPills

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScreensWhatElse(
    core: Core,
    roomId: String,
    onDone: () -> Unit,
) {
    val ws by core.workspace.collectAsState()
    val room = ws.rooms[roomId]
    val addedMap = remember { mutableStateMapOf<String, String>() }
    var askedMore by remember { mutableStateOf(false) }

    val pills = remember(room, askedMore) {
        core.roomPills(roomId)
    }

    ScreenFrame(
        title = "What else was here?",
        onBack = onDone,
        backLabel = "Done",
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SourceChip(side = "device")

            if (pills.isEmpty()) {
                Text(
                    text = "No more ideas for this room.",
                    style = AppType.body,
                    color = AppTheme.pal.secondText,
                )
            } else {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Tokens.gap),
                    verticalArrangement = Arrangement.spacedBy(Tokens.gap),
                ) {
                    pills.forEach { pill ->
                        val isAdded = addedMap.containsKey(pill.name)
                        val bg = if (isAdded) AppTheme.pal.main else AppTheme.pal.surface
                        val fg = if (isAdded) AppTheme.pal.mainText else AppTheme.pal.text
                        val border = if (isAdded) Color.Transparent else AppTheme.pal.line

                        Box(
                            modifier = Modifier
                                .heightIn(min = Tokens.touch)
                                .widthIn(min = Tokens.touch)
                                .clip(CircleShape)
                                .background(bg)
                                .border(1.dp, border, CircleShape)
                                .clickable {
                                    if (isAdded) {
                                        val id = addedMap.remove(pill.name)
                                        if (id != null) {
                                            core.drop(listOf(id))
                                        }
                                    } else {
                                        val created = core.addProposals(
                                            rows = listOf(com.midknightltd.highwaterlist.logic.LineRow(name = pill.name, qty = 1, cat = pill.category)),
                                            roomId = roomId,
                                            source = "builtin",
                                            madeBy = "prompt",
                                        )
                                        if (created.isNotEmpty()) {
                                            addedMap[pill.name] = created.first().id
                                        }
                                    }
                                }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = if (isAdded) "✓" else "+",
                                    style = AppType.small,
                                    color = fg,
                                )
                                Text(
                                    text = pill.name,
                                    style = AppType.small,
                                    color = fg,
                                )
                            }
                        }
                    }
                }
            }

            SandbagButton(
                text = "More",
                primary = false,
                onClick = { askedMore = !askedMore },
            )

            Spacer(modifier = Modifier.height(8.dp))

            SandbagButton(
                text = "Done",
                primary = true,
                onClick = onDone,
            )
        }
    }
}
