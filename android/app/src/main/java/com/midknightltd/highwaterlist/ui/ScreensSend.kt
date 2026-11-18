package com.midknightltd.highwaterlist.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.midknightltd.highwaterlist.data.Core
import com.midknightltd.highwaterlist.data.ready

@Composable
fun ScreensSend(
    core: Core,
    onOpenLetter: () -> Unit,
    onOpenExport: () -> Unit,
    onOpenOfferCheck: () -> Unit,
    onOpenPrices: () -> Unit,
    onOpenDoubles: () -> Unit,
    onOpenRoom: (String) -> Unit,
    onOpenItem: (String) -> Unit,
) {
    val ws by core.workspace.collectAsState()
    val priv by core.privateData.collectAsState()
    val r = core.ready

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = "Send",
            style = AppType.title,
            color = AppTheme.pal.text,
        )

        // Ready card
        CardBox(raised = true) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(Tokens.gap),
            ) {
                if (r.empty) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "i",
                            style = AppType.title,
                            color = AppTheme.pal.secondText,
                        )
                        Text(
                            text = "Add an item first.",
                            style = AppType.title,
                            color = AppTheme.pal.text,
                        )
                    }
                } else if (r.ready) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "✓",
                            style = AppType.title,
                            color = AppTheme.pal.success,
                        )
                        Text(
                            text = "Ready to send.",
                            style = AppType.title,
                            color = AppTheme.pal.success,
                        )
                    }
                } else {
                    Text(
                        text = "Not ready yet",
                        style = AppType.title,
                        color = AppTheme.pal.text,
                    )
                }

                if (r.unchecked_price > 0) {
                    val word = if (r.unchecked_price == 1) "item has" else "items have"
                    FixRow(
                        text = "${r.unchecked_price} $word no checked price",
                        onClick = onOpenPrices,
                    )
                }

                if (r.no_age > 0) {
                    val word = if (r.no_age == 1) "item has" else "items have"
                    val firstItem = core.confirmedItems.firstOrNull { it.ageYears == null }
                    FixRow(
                        text = "${r.no_age} $word no age",
                        onClick = { firstItem?.let { onOpenItem(it.id) } },
                    )
                }

                if (r.unconfirmed > 0) {
                    val word = if (r.unconfirmed == 1) "item is" else "items are"
                    val firstItem = ws.items.values.firstOrNull { !it.confirmed }
                    FixRow(
                        text = "${r.unconfirmed} $word not confirmed",
                        onClick = { firstItem?.let { onOpenRoom(it.roomId) } },
                    )
                }

                if (r.pairs > 0) {
                    val word = if (r.pairs == 1) "pair" else "pairs"
                    FixRow(
                        text = "${r.pairs} $word of doubles to check",
                        onClick = onOpenDoubles,
                    )
                }

                if (r.no_condition > 0) {
                    val word = if (r.no_condition == 1) "item has" else "items have"
                    Text(
                        text = "${r.no_condition} $word no condition",
                        style = AppType.small,
                        color = AppTheme.pal.secondText,
                    )
                }

                if (r.no_photo > 0) {
                    val word = if (r.no_photo == 1) "item has" else "items have"
                    Text(
                        text = "${r.no_photo} $word no photo",
                        style = AppType.small,
                        color = AppTheme.pal.secondText,
                    )
                }
            }
        }

        // Letter card
        CardBox {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Letter",
                    style = AppType.title,
                    color = AppTheme.pal.text,
                )
                Text(
                    text = if (priv.letter == null) "Not written yet" else "A draft is saved",
                    style = AppType.small,
                    color = AppTheme.pal.secondText,
                )
                SandbagButton(
                    text = "Letter",
                    primary = false,
                    onClick = onOpenLetter,
                )
            }
        }

        // Export card
        CardBox {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Export",
                    style = AppType.title,
                    color = AppTheme.pal.text,
                )
                Text(
                    text = "PDF, CSV or both",
                    style = AppType.small,
                    color = AppTheme.pal.secondText,
                )
                SandbagButton(
                    text = "Export",
                    primary = true,
                    onClick = onOpenExport,
                )
            }
        }

        // Offer check card
        CardBox {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Offer check",
                    style = AppType.title,
                    color = AppTheme.pal.text,
                )
                Text(
                    text = "After the insurer answers",
                    style = AppType.small,
                    color = AppTheme.pal.secondText,
                )
                SandbagButton(
                    text = "Offer check",
                    primary = false,
                    onClick = onOpenOfferCheck,
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun FixRow(
    text: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = Tokens.touch)
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = Tokens.inner),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            style = AppType.body,
            color = AppTheme.pal.text,
        )
        Text(
            text = ">",
            style = AppType.title,
            color = AppTheme.pal.main,
        )
    }
}
