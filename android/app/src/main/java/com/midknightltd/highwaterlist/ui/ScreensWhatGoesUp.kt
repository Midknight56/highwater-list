package com.midknightltd.highwaterlist.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.midknightltd.highwaterlist.data.Core

@Composable
fun ScreensWhatGoesUp(
    core: Core,
    onBack: () -> Unit,
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val ws by core.workspace.collectAsState()

    ScreenFrame(
        title = "What goes up",
        onBack = onBack,
        backLabel = "Back",
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            ChoiceRow(
                label = "View",
                options = listOf("model" to "Model", "sync" to "Sync"),
                selected = if (selectedTab == 0) "model" else "sync",
                onSelect = { selectedTab = if (it == "model") 0 else 1 },
            )

            if (selectedTab == 0) {
                CardBox {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "38 KB sent",
                            style = AppType.money,
                            color = AppTheme.pal.text,
                        )
                        Text(
                            text = "212 MB of photos never sent",
                            style = AppType.body,
                            color = AppTheme.pal.text,
                        )
                        Text(
                            text = "Content size, not total network traffic.",
                            style = AppType.small,
                            color = AppTheme.pal.secondText,
                        )
                    }
                }

                SectionTitle("Recent sends")

                CardBox {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "F8 Price suggestion",
                                style = AppType.title,
                                color = AppTheme.pal.text,
                            )
                            Text(
                                text = "1.2 KB",
                                style = AppType.money,
                                color = AppTheme.pal.secondText,
                            )
                        }
                        Text(
                            text = "gemini-2.5-flash",
                            style = AppType.small,
                            color = AppTheme.pal.secondText,
                        )
                        Text(
                            text = "{\"items\": [{\"name\": \"television\", \"category\": \"electronics\"}]}",
                            style = AppType.small,
                            color = AppTheme.pal.text,
                        )
                    }
                }
            } else {
                CardBox {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "What sync sends",
                            style = AppType.title,
                            color = AppTheme.pal.text,
                        )
                        Text(
                            text = "Rooms: ${ws.rooms.size}",
                            style = AppType.body,
                            color = AppTheme.pal.text,
                        )
                        Text(
                            text = "Items: ${ws.items.size}",
                            style = AppType.body,
                            color = AppTheme.pal.text,
                        )
                        Text(
                            text = "Rule cards: ${ws.ruleCards.size}",
                            style = AppType.body,
                            color = AppTheme.pal.text,
                        )
                        Text(
                            text = "Photos and your personal policy page never sync to the account.",
                            style = AppType.small,
                            color = AppTheme.pal.secondText,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
