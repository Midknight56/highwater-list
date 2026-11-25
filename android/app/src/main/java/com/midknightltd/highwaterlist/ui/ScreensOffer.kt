package com.midknightltd.highwaterlist.ui

import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.input.KeyboardType
import com.midknightltd.highwaterlist.data.Item
import com.midknightltd.highwaterlist.data.saveItem
import com.midknightltd.highwaterlist.logic.LINE_MAX
import com.midknightltd.highwaterlist.logic.OfferRowDetail
import com.midknightltd.highwaterlist.logic.parseMoney
import com.midknightltd.highwaterlist.logic.plainAmount

@Composable
fun ScreensOffer(
    core: Core,
    onBack: () -> Unit,
    onOpenAbout: (() -> Unit)? = null,
) {
    // S18, as web S18Offer.tsx: each kept row with a checked price takes what the insurer paid for the whole row;
    // the summary shows the amount held back and the 6h flags with the rows they compared.
    val ws by core.workspace.collectAsState()
    val rows = ws.items.values.filter { it.confirmed && it.priceState == "confirmed" && it.unitPriceMinor != null }
    val summary = core.offerCheckSummary
    val byId = summary.rows.associateBy { it.id }
    fun name(id: String) = ws.items[id]?.name.orEmpty()
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { core.telemetry.log("offer_check_end", mapOf("rows_with_paid" to minOf(summary.rows.size, 999), "flat_flag" to if (summary.flat) "1" else "0")) }
    }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        core.telemetry.log("offer_check_start", mapOf("rows_with_paid" to minOf(summary.rows.size, 999), "flat_flag" to if (summary.flat) "1" else "0"))
    }

    ScreenFrame(
        title = S("offer.title"),
        onBack = onBack,
        backLabel = S("common.back"),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (summary.rows.isEmpty()) {
                Text(text = S("offer.empty"), style = AppType.body, color = AppTheme.pal.text)
            } else {
                CardBox(raised = true) {
                    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(text = S("offer.held_back", "amount" to core.money(summary.heldBack)), style = AppType.money, color = AppTheme.pal.text)
                        if (summary.flat) {
                            Text(text = S("offer.flat"), style = AppType.bodyBold, color = AppTheme.pal.warningText)
                            Text(text = summary.flatRows.joinToString(", ") { name(it) }, style = AppType.small, color = AppTheme.pal.secondText)
                        }
                        if (summary.notCut.isNotEmpty()) {
                            Text(text = S("offer.not_cut", "n" to summary.notCut.size), style = AppType.bodyBold, color = AppTheme.pal.warningText)
                            Text(text = summary.notCut.joinToString(", ") { name(it) }, style = AppType.small, color = AppTheme.pal.secondText)
                        }
                        if (onOpenAbout != null) QuietButton(text = S("about.sources"), onClick = onOpenAbout)
                    }
                }
            }

            rows.forEach { item -> PaidRow(core, item, byId[item.id]) }

            Text(text = S("offer.foot"), style = AppType.small, color = AppTheme.pal.secondText)
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun PaidRow(core: Core, item: Item, cut: OfferRowDetail?) {
    val places = core.workspace.value.claim?.currencyPlaces ?: 2
    var text by remember(item.id) { mutableStateOf(item.insurerPaidMinor?.let { plainAmount(it, places) } ?: "") }
    var bad by remember(item.id) { mutableStateOf(false) }
    // Saved when the field loses focus, as web saves on blur: empty clears it, a bad amount is marked and not saved.
    fun save() {
        if (text.isBlank()) {
            if (item.insurerPaidMinor != null) core.saveItem(item.copy(insurerPaidMinor = null))
            bad = false
            return
        }
        val r = parseMoney(text, places, LINE_MAX)
        bad = !r.ok
        if (r.ok && r.minor != item.insurerPaidMinor) core.saveItem(item.copy(insurerPaidMinor = r.minor))
    }
    CardBox {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            // A FlowRow: at the largest text on a small phone the amount goes under the name instead of breaking it.
            FlowRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
                Text(text = item.name, style = AppType.bodyBold, color = AppTheme.pal.text, modifier = Modifier.padding(end = Tokens.gap))
                Text(text = core.money(item.qty * (item.unitPriceMinor ?: 0L)), style = AppType.money, color = AppTheme.pal.text)
            }
            HintField(
                label = S("offer.paid_row"),
                hint = "",
                text = text,
                onValueChange = { text = it },
                error = if (bad) "" else null, // marked, no words, as web aria-invalid
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.onFocusChanged { if (!it.hasFocus) save() },
            )
            if (cut != null && cut.cut > 0) {
                Text(
                    text = "${S("offer.less", "pct" to "${cut.cutPctText}%")}. ${S("offer.diff", "amount" to core.money(cut.cut))}",
                    style = AppType.small,
                    color = AppTheme.pal.warningText,
                )
            }
        }
    }
}
