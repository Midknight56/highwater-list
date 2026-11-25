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
    onOpenPage: () -> Unit = {},
    onOpenList: () -> Unit = {},
) {
    val ws by core.workspace.collectAsState()
    val priv by core.privateData.collectAsState()
    val r = core.ready
    // As web S15: a letter that needs a policy number blocks Ready to send, like the other fixes.
    val needsPolicyNumber = priv.letter != null && priv.page?.policyNumber.isNullOrBlank()

    PageScroll(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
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
                    // Web S15: empty says add first with Add items; ready with no fix says ready; else only the fix lines.
                    if (r.empty) {
                        Text(text = S("send.add_first"), style = AppType.title, color = AppTheme.pal.text)
                        SandbagButton(text = S("list.add_items"), primary = true, onClick = onOpenList)
                    } else if (r.ready && core.confirmedItems.none { it.damageState == null } && !needsPolicyNumber) {
                        Text(text = S("send.ready"), style = AppType.title, color = AppTheme.pal.successText)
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

                    if (needsPolicyNumber) {
                        FixRow(text = S("send.policy_number"), onClick = onOpenPage)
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
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            style = AppType.body,
            color = AppTheme.pal.text,
            modifier = Modifier.weight(1f),
        )
        AppIcon("chevron_right", tint = AppTheme.pal.secondText)
    }
}
