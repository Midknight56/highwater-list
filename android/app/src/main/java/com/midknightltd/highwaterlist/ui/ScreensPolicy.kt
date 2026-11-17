package com.midknightltd.highwaterlist.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import com.midknightltd.highwaterlist.data.Format
import com.midknightltd.highwaterlist.data.RuleCard
import com.midknightltd.highwaterlist.data.card
import com.midknightltd.highwaterlist.data.deleteCard
import com.midknightltd.highwaterlist.data.dueChange
import com.midknightltd.highwaterlist.data.money
import com.midknightltd.highwaterlist.data.saveRuleCard
import com.midknightltd.highwaterlist.data.totals
import com.midknightltd.highwaterlist.data.useRule

@Composable
fun ScreensPolicy(
    core: Core,
    onOpenPage: () -> Unit,
    onOpenBooklet: () -> Unit,
    onOpenCard: (String) -> Unit,
    onAddLimit: () -> Unit,
    onAddDate: () -> Unit,
) {
    val ws by core.workspace.collectAsState()
    val priv by core.privateData.collectAsState()
    val page = priv.page
    val cards = ws.ruleCards.values.toList()

    val limits = cards.filter { it.kind == "sub_limit" }
    val dates = cards.filter { it.kind == "deadline" }
    val others = cards.filter { it.kind != "sub_limit" && it.kind != "deadline" }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = "Policy",
            style = AppType.title,
            color = AppTheme.pal.text,
        )

        // Your page card
        CardBox(
            modifier = Modifier.clickable { onOpenPage() },
        ) {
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
                        text = "Your page",
                        style = AppType.title,
                        color = AppTheme.pal.text,
                    )
                    ChipView(
                        text = "Stays on this device",
                        kind = ChipKind.Device,
                    )
                }

                if (page != null) {
                    val info = listOf(page.insuredName, if (page.policyNumber.isNotBlank()) "Policy ${page.policyNumber}" else "")
                        .filter { it.isNotBlank() }
                        .joinToString(", ")
                    if (info.isNotBlank()) {
                        Text(
                            text = info,
                            style = AppType.small,
                            color = AppTheme.pal.text,
                        )
                    }
                    if (page.contentsLimitMinor != null) {
                        val listed = core.totals.documented
                        val limit = page.contentsLimitMinor
                        val diff = kotlin.math.abs(listed - limit)
                        val status = when {
                            listed > limit -> "over by ${core.money(diff)}"
                            listed == limit -> "at the limit"
                            else -> "under by ${core.money(diff)}"
                        }
                        val statusColor = if (listed > limit) AppTheme.pal.error else AppTheme.pal.success
                        Text(
                            text = "Contents limit ${core.money(limit)}: ${core.money(listed)} listed, $status",
                            style = AppType.small,
                            color = statusColor,
                        )
                    }
                } else {
                    Text(
                        text = "Add your policy page",
                        style = AppType.small,
                        color = AppTheme.pal.secondText,
                    )
                }
            }
        }

        // Your booklet card
        CardBox {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Your booklet",
                    style = AppType.title,
                    color = AppTheme.pal.text,
                )
                Text(
                    text = "Review your booklet for rules the reader missed.",
                    style = AppType.small,
                    color = AppTheme.pal.secondText,
                )
                SandbagButton(
                    text = "Add the policy booklet (PDF)",
                    primary = true,
                    onClick = onOpenBooklet,
                )
            }
        }

        // Limits section
        if (limits.isNotEmpty()) {
            SectionTitle("Limits")
            limits.forEach { card ->
                CardBox(
                    modifier = Modifier.clickable { onOpenCard(card.id) },
                ) {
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
                                text = card.title,
                                style = AppType.title,
                                color = AppTheme.pal.text,
                            )
                            if (card.origin == "cloud") {
                                ChipView(text = "In the cloud", kind = ChipKind.Cloud)
                            } else {
                                ChipView(text = "Typed by you", kind = ChipKind.Plain)
                            }
                        }
                        if (card.amountMinor != null) {
                            Text(
                                text = "Limit: ${core.money(card.amountMinor)}",
                                style = AppType.small,
                                color = AppTheme.pal.secondText,
                            )
                        }
                    }
                }
            }
        }

        // Dates section
        if (dates.isNotEmpty()) {
            SectionTitle("Dates")
            dates.forEach { card ->
                CardBox(
                    modifier = Modifier.clickable { onOpenCard(card.id) },
                ) {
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
                                text = card.title,
                                style = AppType.title,
                                color = AppTheme.pal.text,
                            )
                            if (card.origin == "cloud") {
                                ChipView(text = "In the cloud", kind = ChipKind.Cloud)
                            } else {
                                ChipView(text = "Typed by you", kind = ChipKind.Plain)
                            }
                        }
                        if (card.exactDueDate != null) {
                            Text(
                                text = "Due: ${Format.date(card.exactDueDate)}",
                                style = AppType.small,
                                color = AppTheme.pal.warning,
                            )
                        } else if (card.days != null) {
                            Text(
                                text = "${card.days} days from loss",
                                style = AppType.small,
                                color = AppTheme.pal.secondText,
                            )
                        }
                    }
                }
            }
        }

        // Other rules section
        if (others.isNotEmpty()) {
            SectionTitle("Other rules")
            others.forEach { card ->
                CardBox(
                    modifier = Modifier.clickable { onOpenCard(card.id) },
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = card.title,
                            style = AppType.title,
                            color = AppTheme.pal.text,
                        )
                        if (card.quote != null) {
                            Text(
                                text = "\u201C${card.quote}\u201D",
                                style = AppType.small,
                                color = AppTheme.pal.secondText,
                            )
                        }
                    }
                }
            }
        }

        if (cards.isEmpty() && page == null) {
            Text(
                text = "Add your policy to see your limits.",
                style = AppType.body,
                color = AppTheme.pal.secondText,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SandbagButton(
                text = "Add a limit by hand",
                primary = false,
                modifier = Modifier.weight(1f),
                onClick = onAddLimit,
            )
            SandbagButton(
                text = "Add a date by hand",
                primary = false,
                modifier = Modifier.weight(1f),
                onClick = onAddDate,
            )
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
fun ScreensRuleCardDetail(
    core: Core,
    cardId: String,
    onBack: () -> Unit,
) {
    val card = core.card(cardId)

    ScreenFrame(
        title = "Rule",
        onBack = onBack,
        backLabel = "Back",
    ) {
        if (card == null) {
            Text(
                text = "This rule is gone.",
                style = AppType.body,
                color = AppTheme.pal.text,
            )
        } else {
            var inUse by remember { mutableStateOf(card.inUse) }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    text = card.title,
                    style = AppType.title,
                    color = AppTheme.pal.text,
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ChipView(
                        text = card.kind.replace("_", " "),
                        kind = ChipKind.Plain,
                    )
                    if (card.origin == "cloud") {
                        ChipView(text = "In the cloud", kind = ChipKind.Cloud)
                    } else {
                        ChipView(text = "Typed by you", kind = ChipKind.Plain)
                    }
                }

                if (card.quote != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(AppTheme.pal.raised)
                            .padding(12.dp),
                    ) {
                        Text(
                            text = "\u201C${card.quote}\u201D",
                            style = AppType.body,
                            color = AppTheme.pal.text,
                        )
                    }
                }

                if (card.amountMinor != null) {
                    CardBox {
                        Text(
                            text = "Amount: ${core.money(card.amountMinor)}",
                            style = AppType.title,
                            color = AppTheme.pal.text,
                        )
                    }
                }

                if (card.exactDueDate != null) {
                    CardBox {
                        Text(
                            text = "Due date: ${Format.date(card.exactDueDate)}",
                            style = AppType.title,
                            color = AppTheme.pal.text,
                        )
                    }
                }

                PalSwitch(
                    title = "In use on this claim",
                    line = if (inUse) "Included in checks and calculations" else "Not applied to this claim",
                    on = inUse,
                    onToggle = {
                        inUse = !inUse
                        core.saveRuleCard(card.copy(inUse = inUse, updatedAt = core.now()))
                    },
                )

                SandbagButton(
                    text = "Delete rule",
                    primary = false,
                    onClick = {
                        core.deleteCard(card)
                        onBack()
                    },
                )

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}
