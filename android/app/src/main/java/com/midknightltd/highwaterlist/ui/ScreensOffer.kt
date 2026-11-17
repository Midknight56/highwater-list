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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.midknightltd.highwaterlist.data.Core
import com.midknightltd.highwaterlist.data.money
import com.midknightltd.highwaterlist.data.offerCheckSummary
import com.midknightltd.highwaterlist.logic.offerRow

@Composable
fun ScreensOffer(
    core: Core,
    onBack: () -> Unit,
) {
    val ws by core.workspace.collectAsState()
    val itemsWithPaid = ws.items.values.filter { it.insurerPaidMinor != null && it.confirmed }
    val summary = core.offerCheckSummary

    ScreenFrame(
        title = "Offer check",
        onBack = onBack,
        backLabel = "Done",
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = "Information, not advice. Your policy's words decide.",
                style = AppType.small,
                color = AppTheme.pal.secondText,
            )

            if (itemsWithPaid.isEmpty()) {
                EmptyStateView(
                    picture = { VectorScenes.Room(Modifier.padding(16.dp)) },
                    line = "Type what the insurer paid for an item to see the cut.",
                    button = "Done",
                    onAction = onBack,
                )
            } else {
                CardBox(raised = true) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "Offer summary",
                            style = AppType.title,
                            color = AppTheme.pal.text,
                        )
                        Text(
                            text = "Difference: ${core.money(summary.heldBack)}",
                            style = AppType.money,
                            color = AppTheme.pal.warning,
                        )
                    }
                }

                if (summary.flat) {
                    CardBox {
                        Text(
                            text = "The insurer cut every item by the same percentage. Ask for the line by line adjuster sheet.",
                            style = AppType.small,
                            color = AppTheme.pal.warning,
                        )
                    }
                }

                if (summary.notCut.isNotEmpty()) {
                    CardBox {
                        Text(
                            text = "Items like food, medicine or standard clothing are not usually cut. Ask why.",
                            style = AppType.small,
                            color = AppTheme.pal.warning,
                        )
                    }
                }

                SectionTitle("Items compared")

                itemsWithPaid.forEach { item ->
                    val line = (item.unitPriceMinor ?: 0L) * item.qty
                    val paid = item.insurerPaidMinor ?: 0L
                    val rowResult = offerRow(line, paid)

                    CardBox {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = item.name,
                                    style = AppType.title,
                                    color = AppTheme.pal.text,
                                )
                                if (rowResult.paidInFull) {
                                    ChipView(text = "Paid in full", kind = ChipKind.Device)
                                } else {
                                    ChipView(text = "${rowResult.cutPctText}% less", kind = ChipKind.Waiting)
                                }
                            }

                            if (!rowResult.paidInFull) {
                                Text(
                                    text = "Difference from your listed price: ${core.money(rowResult.cut)}",
                                    style = AppType.small,
                                    color = AppTheme.pal.secondText,
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
