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
            text = S("tab.send"),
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
                            text = S("send.add_first"),
                            style = AppType.title,
                            color = AppTheme.pal.text,
                        )
                    }
                } else if (r.ready && core.confirmedItems.none { it.damageState == null }) {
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
                            text = S("send.ready"),
                            style = AppType.title,
                            color = AppTheme.pal.success,
                        )
                    }
                } else {
                    Text(
                        text = S("send.not_ready"),
                        style = AppType.title,
                        color = AppTheme.pal.text,
                    )
                }

                if (r.unchecked_price > 0) {
                    FixRow(text = S("send.no_price", "n" to r.unchecked_price), onClick = onOpenPrices)
                }

                if (r.no_age > 0) {
                    val firstItem = core.confirmedItems.firstOrNull { it.ageYears == null }
                    FixRow(text = S("send.no_age", "n" to r.no_age), onClick = { firstItem?.let { onOpenItem(it.id) } })
                }

                if (r.unconfirmed > 0) {
                    val firstItem = ws.items.values.firstOrNull { !it.confirmed }
                    FixRow(text = S("send.unconfirmed", "n" to r.unconfirmed), onClick = { firstItem?.let { onOpenRoom(it.roomId) } })
                }

                if (r.pairs > 0) {
                    FixRow(text = S("send.doubles", "n" to r.pairs), onClick = onOpenDoubles)
                }

                val noState = core.confirmedItems.filter { it.damageState == null }
                if (noState.isNotEmpty()) {
                    FixRow(text = S("send.no_state", "n" to noState.size), onClick = { onOpenItem(noState.first().id) })
                }
            }
        }

        // Shown, but they do not block Ready to send (web S15 data-optional).
        val noCondition = core.confirmedItems.filter { it.condition == null }
        val noPhoto = core.confirmedItems.filter { it.photoIds.isEmpty() }
        if (!r.empty && (noCondition.isNotEmpty() || noPhoto.isNotEmpty())) {
            CardBox {
                Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(text = S("send.optional"), style = AppType.small, color = AppTheme.pal.secondText)
                    if (noCondition.isNotEmpty()) {
                        FixRow(text = S("send.no_condition", "n" to noCondition.size), onClick = { onOpenItem(noCondition.first().id) })
                    }
                    if (noPhoto.isNotEmpty()) {
                        FixRow(text = S("send.no_photo", "n" to noPhoto.size), onClick = { onOpenItem(noPhoto.first().id) })
                    }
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
                    text = S("send.letter"),
                    style = AppType.title,
                    color = AppTheme.pal.text,
                )
                Text(
                    text = priv.letter?.let { if (it.origin == "builtin") S("letter.standard") else S("letter.title") } ?: S("letter.write"),
                    style = AppType.small,
                    color = AppTheme.pal.secondText,
                )
                SandbagButton(
                    text = S("send.letter"),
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
                    text = S("send.export"),
                    style = AppType.title,
                    color = AppTheme.pal.text,
                )
                Text(
                    text = S("send.export_kinds"),
                    style = AppType.small,
                    color = AppTheme.pal.secondText,
                )
                SandbagButton(
                    text = S("send.export"),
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
                    text = S("send.offer"),
                    style = AppType.title,
                    color = AppTheme.pal.text,
                )
                Text(
                    text = S("offer.empty"),
                    style = AppType.small,
                    color = AppTheme.pal.secondText,
                )
                SandbagButton(
                    text = S("send.offer"),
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
