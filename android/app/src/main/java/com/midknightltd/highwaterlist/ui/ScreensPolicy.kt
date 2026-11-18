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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.platform.testTag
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
import com.midknightltd.highwaterlist.logic.DueInput
import com.midknightltd.highwaterlist.logic.LimitCard
import com.midknightltd.highwaterlist.logic.SimpleIdentifiedPricedRow
import com.midknightltd.highwaterlist.logic.dueFor
import com.midknightltd.highwaterlist.logic.limitListed
import com.midknightltd.highwaterlist.logic.limitStatus
import com.midknightltd.highwaterlist.logic.rowValue
import com.midknightltd.highwaterlist.logic.startFor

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
    val others = cards.filter { it.kind in listOf("deductible", "valuation", "duty") }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // S11, as web S11Policy.tsx: page, booklet, limits (each with its own scope, never added together), dates,
        // other rules. Rules not in use wait in their own list with "Use this rule".
        Text(text = S("tab.policy"), style = AppType.title, color = AppTheme.pal.text)

        CardBox(modifier = Modifier.heightIn(min = 48.dp).clickable { onOpenPage() }) {
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(text = S("policy.page"), style = AppType.title, color = AppTheme.pal.text)
                Text(
                    text = page?.let { "${it.insuredName} ${it.policyNumber}".trim().ifEmpty { S("policy.page") } } ?: S("policy.add_page"),
                    style = AppType.body,
                    color = AppTheme.pal.text,
                )
                ChipView(text = S("policy.stays"), kind = ChipKind.Device)
            }
        }

        CardBox {
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(text = S("policy.booklet"), style = AppType.title, color = AppTheme.pal.text)
                SandbagButton(text = S("policy.add_booklet"), primary = true, onClick = onOpenBooklet)
                if (cards.any { it.origin == "cloud" }) {
                    Text(text = S("policy.review_booklet"), style = AppType.small, color = AppTheme.pal.secondText)
                }
            }
        }

        if (page == null && cards.isEmpty()) {
            Text(text = S("policy.empty"), style = AppType.body, color = AppTheme.pal.secondText)
        }

        val waiting = cards.filter { !it.inUse && (it.kind == "sub_limit" || it.kind == "deadline") }
        waiting.forEach { card ->
            CardBox(modifier = Modifier.heightIn(min = 48.dp).clickable { onOpenCard(card.id) }) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(text = card.title, style = AppType.body, color = AppTheme.pal.text, modifier = Modifier.weight(1f))
                    Text(text = S("card.use"), style = AppType.small, color = AppTheme.pal.secondText)
                }
            }
        }

        SectionTitle(S("policy.limits"))
        limitRows(core, page?.contentsLimitMinor, limits.filter { it.inUse }).forEach { row ->
            CardBox(modifier = Modifier.heightIn(min = 48.dp).clickable { row.id?.let(onOpenCard) ?: onOpenPage() }) {
                Text(
                    text = row.text,
                    style = AppType.body,
                    color = when (row.tone) {
                        "over" -> AppTheme.pal.error
                        "under" -> AppTheme.pal.success
                        "at" -> AppTheme.pal.warning
                        "nothing" -> AppTheme.pal.secondText
                        else -> AppTheme.pal.text
                    },
                )
            }
        }
        SandbagButton(
            text = S("policy.add_limit"),
            primary = false,
            modifier = Modifier.fillMaxWidth().testTag("policy-add-limit"),
            onClick = onAddLimit,
        )

        SectionTitle(S("policy.dates"))
        val loss = ws.claim?.lossDate
        dates.filter { it.inUse }.forEach { card ->
            CardBox(modifier = Modifier.heightIn(min = 48.dp).clickable { onOpenCard(card.id) }) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(text = if (loss != null) dateRow(card, loss) else card.title, style = AppType.body, color = AppTheme.pal.text, modifier = Modifier.weight(1f))
                    if (card.origin == "typed") Text(text = S("policy.typed"), style = AppType.small, color = AppTheme.pal.secondText)
                }
            }
        }
        SandbagButton(
            text = S("policy.add_date"),
            primary = false,
            modifier = Modifier.fillMaxWidth().testTag("policy-add-date"),
            onClick = onAddDate,
        )

        if (others.isNotEmpty()) {
            SectionTitle(S("policy.other"))
            others.forEach { card ->
                CardBox(modifier = Modifier.heightIn(min = 48.dp).clickable { onOpenCard(card.id) }) {
                    Text(text = card.title, style = AppType.body, color = AppTheme.pal.text)
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}

private data class LimitRow(val id: String?, val text: String, val tone: String)

/** The limit words of 6g, as web limitWords: over by, at the limit, under by, nothing listed. */
private fun limitWords(core: Core, label: String, status: String, diff: Long, listed: Long, limit: Long?): Pair<String, String> = when (status) {
    "nothing" -> S("policy.nothing", "label" to label) to "nothing"
    "over" -> S("policy.over", "label" to label, "listed" to core.money(listed), "limit" to core.money(limit ?: 0L), "over" to core.money(diff)) to "over"
    "at" -> S("policy.at", "label" to label, "listed" to core.money(listed)) to "at"
    else -> S("policy.under", "label" to label, "listed" to core.money(listed), "limit" to core.money(limit ?: 0L), "under" to core.money(diff)) to "under"
}

/** As web limitRows: the contents limit from the personal page, then each sub limit in use with its own scope. */
private fun limitRows(core: Core, contentsLimit: Long?, inUse: List<RuleCard>): List<LimitRow> {
    val items = core.workspace.value.items.values.toList()
    val rows = mutableListOf<LimitRow>()
    if (contentsLimit != null) {
        val kept = items.filter { it.confirmed }
        val listed = kept.sumOf { rowValue(it.toPricedRow()) }
        val st = limitStatus(listed, contentsLimit, kept.size)
        val (text, tone) = limitWords(core, S("policy.contents_limit"), st.status, st.diff, listed, contentsLimit)
        rows += LimitRow(null, text, tone)
    }
    val priced = items.map { val r = it.toPricedRow(); SimpleIdentifiedPricedRow(it.id, r.qty, r.confirmed, r.price_state, r.unit_price_minor, r.est_low_minor, r.est_high_minor, r.price_checked) }
    for (c in inUse) {
        val r = limitListed(LimitCard(c.scope, c.itemIds, c.amountMinor), priced)
        if (r == null) { rows += LimitRow(c.id, c.title, "plain"); continue }
        val (text, tone) = limitWords(core, S("policy.limit_label", "label" to c.title, "n" to r.covered), r.status, r.diff, r.listed, c.amountMinor)
        rows += LimitRow(c.id, if (r.missing > 0) "$text ${S("policy.missing", "n" to r.missing)}" else text, tone)
    }
    return rows
}

/** As web dateRow: "<title>: <date>, N days left", or the words for a rule with no date yet. */
private fun dateRow(c: RuleCard, loss: String): String {
    if (c.dateMode == null || c.dateMode == "quote_only") return c.timingText ?: c.title
    val d = dueFor(DueInput(c.dateMode, startFor(c.countsFrom, c.startDate, loss), c.days, c.exactDueDate), java.time.LocalDate.now().toString())
    if (d.due != null) return "${c.title}: ${S("policy.left", "date" to Format.date(d.due), "days" to (d.left ?: 0L))}"
    val words = when (c.dateMode) { "exact_date" -> S("policy.needs_date"); "calendar_days" -> S("policy.needs_start"); else -> S("policy.read_rule") }
    return "${c.title}: $words"
}
