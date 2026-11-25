package com.midknightltd.highwaterlist.ui

import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.testTag
import com.midknightltd.highwaterlist.data.Format
import com.midknightltd.highwaterlist.data.Why
import com.midknightltd.highwaterlist.data.suggestPrices
import com.midknightltd.highwaterlist.data.applyPrices
import com.midknightltd.hybridkit.core.Side
import kotlinx.coroutines.launch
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
import com.midknightltd.highwaterlist.data.Money
import com.midknightltd.highwaterlist.data.markChecked
import com.midknightltd.highwaterlist.data.money
import com.midknightltd.highwaterlist.data.priceWords
import com.midknightltd.highwaterlist.data.saveItem
import com.midknightltd.highwaterlist.data.setTypedPrice
import com.midknightltd.highwaterlist.data.unconfirmedPriceItems
import com.midknightltd.highwaterlist.data.SendOut
import com.midknightltd.highwaterlist.data.sendPricesLater

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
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
    val scope = rememberCoroutineScope()
    var readJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }

    ScreenFrame(
        title = S("prices.title"),
        onBack = onDone,
        backLabel = S("common.done"),
    ) {
        if (rows.isEmpty()) {
            EmptyStateView(
                picture = { VectorScenes.Room(Modifier.padding(16.dp)) },
                line = S("prices.empty"),
                button = S("common.done"),
                onAction = onDone,
            )
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    text = S("prices.help"),
                    style = AppType.small,
                    color = AppTheme.pal.secondText,
                )

                val needingEstimate = rows.filter { it.priceState == "none" }
                if (busy) ReadingMark(word = S("common.reading"), onStop = { readJob?.cancel(); busy = false })
                note?.let { Text(text = it, style = AppType.small, color = AppTheme.pal.secondText, modifier = Modifier.testTag("prices-note")) }
                // Spec A "No signal", web S10: with no signal and no phone model the cloud only action becomes
                // "Send when connected"; on Send it queues a job that runs when the signal returns.
                val online by core.env.signal.online.collectAsState()
                val gateNow by core.gate.state.collectAsState()
                if (!online && gateNow !is com.midknightltd.hybridkit.gate.GateState.Ready) SandbagButton(
                    text = S("prices.when_connected"),
                    kind = SandbagKind.Dashed,
                    icon = "cloud",
                    modifier = Modifier.testTag("prices-later"),
                    enabled = needingEstimate.isNotEmpty() && !busy,
                    onClick = {
                        scope.launch {
                            if (core.sendPricesLater(needingEstimate) == SendOut.Queued) note = S("wait.signal")
                        }
                    },
                ) else SandbagButton(
                    text = S("prices.suggest"),
                    kind = SandbagKind.Dashed,
                    icon = "cloud",
                    modifier = Modifier.testTag("prices-suggest"),
                    enabled = needingEstimate.isNotEmpty() && !busy,
                    onClick = {
                        busy = true
                        note = null
                        readJob = scope.launch {
                            val out = core.suggestPrices(needingEstimate)
                            val skipped = core.applyPrices(needingEstimate, out)
                            note = when {
                                out.why == Why.QUOTA -> S("wait.cloud", "time" to Format.clock(out.nextTryMs ?: 0L))
                                skipped > 0 -> S("prices.changed")
                                out.noPrice.isNotEmpty() -> S("prices.error")
                                else -> null
                            }
                            busy = false
                        }
                    },
                )

                rows.forEach { item ->
                    CardBox {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            // A FlowRow: at the largest text on a small phone the source chip goes under the name instead of
                            // breaking its words (ScreensTest, 320 dp at 200%).
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                itemVerticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    modifier = Modifier.padding(end = Tokens.gap),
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
                                    SourceChip(side = if (item.priceOrigin == "cloud_estimate") "cloud" else "device")
                                }
                            }

                            if (item.priceState == "estimate" && item.estLowMinor != null && item.estHighMinor != null) {
                                Text(
                                    text = S("item.suggested", "low" to core.money(item.estLowMinor), "high" to core.money(item.estHighMinor)),
                                    style = AppType.small,
                                    color = AppTheme.pal.warningText,
                                )
                            } else if (item.priceState == "confirmed" && !item.priceChecked) {
                                Text(
                                    text = "${core.priceWords(item)}. ${S("item.accepted")}.",
                                    style = AppType.small,
                                    color = AppTheme.pal.warningText,
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                FieldBox(
                                    label = S("item.price"),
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
                                    text = S("common.save"),
                                    kind = SandbagKind.Second,
                                    // As wide as its word, at least 96: "Save" breaks in a fixed 96 at the largest text.
                                    modifier = Modifier.widthIn(min = 96.dp).width(androidx.compose.foundation.layout.IntrinsicSize.Max),
                                    onClick = {
                                        val raw = priceTexts[item.id] ?: ""
                                        if (raw.isNotBlank()) {
                                            val parsed = Money.parse(raw, core.claim?.currencyPlaces ?: 2)
                                            if (parsed.minor != null) {
                                                core.saveItem(core.setTypedPrice(item, parsed.minor!!))
                                                priceTexts.remove(item.id)
                                                rowErrors.remove(item.id)
                                            } else {
                                                rowErrors[item.id] = S("item.price_error")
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
                                    text = S("item.i_checked"),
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
