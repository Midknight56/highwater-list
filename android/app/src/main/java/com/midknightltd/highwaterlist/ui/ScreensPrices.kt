package com.midknightltd.highwaterlist.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.midknightltd.highwaterlist.data.Core
import com.midknightltd.highwaterlist.data.Format
import com.midknightltd.highwaterlist.data.Money
import com.midknightltd.highwaterlist.data.markChecked
import com.midknightltd.highwaterlist.data.money
import com.midknightltd.highwaterlist.data.priceWords
import com.midknightltd.highwaterlist.data.saveItem
import com.midknightltd.highwaterlist.data.setTypedPrice
import com.midknightltd.highwaterlist.data.unconfirmedPriceItems

@Composable
fun ScreensPrices(
    core: Core,
    roomId: String? = null,
    onDone: () -> Unit,
) {
    val ws by core.workspace.collectAsState()
    val rows = remember(ws, roomId) {
        core.unconfirmedPriceItems(roomId)
    }

    val priceTexts = remember { mutableStateMapOf<String, String>() }
    val rowErrors = remember { mutableStateMapOf<String, String>() }

    ScreenFrame(
        title = "Prices",
        onBack = onDone,
        backLabel = "Done",
    ) {
        if (rows.isEmpty()) {
            EmptyStateView(
                picture = { VectorScenes.Room(Modifier.padding(16.dp)) },
                line = "Every item has your price.",
                button = "Done",
                onAction = onDone,
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    text = "Use the price to buy it new at an ordinary store.",
                    style = AppType.small,
                    color = AppTheme.pal.secondText,
                )

                val needingEstimate = rows.filter { it.priceState == "none" }
                SandbagButton(
                    text = "Suggest prices",
                    enabled = needingEstimate.isNotEmpty(),
                    onClick = {
                        // Provide sample estimates for items needing estimate
                        needingEstimate.forEach { item ->
                            val sampleLow = 15000L
                            val sampleHigh = 25000L
                            val updated = item.copy(
                                priceState = "estimate",
                                estLowMinor = sampleLow,
                                estHighMinor = sampleHigh,
                                priceOrigin = "device",
                                updatedAt = core.now(),
                            )
                            core.saveItem(updated)
                        }
                    },
                )

                rows.forEach { item ->
                    CardBox {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = item.name,
                                        style = AppType.title,
                                        color = AppTheme.pal.text,
                                    )
                                    if (item.qty > 1) {
                                        Text(
                                            text = "x${item.qty}",
                                            style = AppType.money,
                                            color = AppTheme.pal.secondText,
                                        )
                                    }
                                }
                                if (item.priceState == "estimate") {
                                    SourceChip(side = item.priceOrigin)
                                }
                            }

                            if (item.priceState == "estimate" && item.estLowMinor != null && item.estHighMinor != null) {
                                Text(
                                    text = "${core.money(item.estLowMinor)} to ${core.money(item.estHighMinor)}. Suggested range. Check a store price.",
                                    style = AppType.small,
                                    color = AppTheme.pal.warning,
                                )
                            } else if (item.priceState == "confirmed" && !item.priceChecked) {
                                Text(
                                    text = "${core.priceWords(item)}. Estimate you accepted.",
                                    style = AppType.small,
                                    color = AppTheme.pal.warning,
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                FieldBox(
                                    label = "Price, each",
                                    modifier = Modifier.weight(1f),
                                ) {
                                    val currentText = priceTexts[item.id] ?: ""
                                    TextField(
                                        value = currentText,
                                        onValueChange = { priceTexts[item.id] = it },
                                        placeholder = {
                                            Text(
                                                text = "0.00",
                                                style = AppType.body,
                                                color = AppTheme.pal.secondText,
                                            )
                                        },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        colors = TextFieldDefaults.colors(
                                            focusedContainerColor = Color.Transparent,
                                            unfocusedContainerColor = Color.Transparent,
                                            focusedIndicatorColor = Color.Transparent,
                                            unfocusedIndicatorColor = Color.Transparent,
                                        ),
                                    )
                                }

                                SandbagButton(
                                    text = "Set",
                                    kind = SandbagKind.Second,
                                    modifier = Modifier.width(96.dp),
                                    onClick = {
                                        val raw = priceTexts[item.id] ?: ""
                                        if (raw.isNotBlank()) {
                                            val parsed = Money.parse(raw, core.claim?.currencyPlaces ?: 2)
                                            if (parsed.minor != null) {
                                                core.saveItem(core.setTypedPrice(item, parsed.minor!!))
                                                priceTexts.remove(item.id)
                                                rowErrors.remove(item.id)
                                            } else {
                                                rowErrors[item.id] = "Use a valid price"
                                            }
                                        }
                                    },
                                )
                            }

                            rowErrors[item.id]?.let { err ->
                                ErrorLine(text = err)
                            }

                            if (item.priceState == "confirmed" && !item.priceChecked) {
                                SandbagButton(
                                    text = "I checked this price",
                                    kind = SandbagKind.Second,
                                    onClick = {
                                        core.saveItem(core.markChecked(item))
                                    },
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}
