package com.midknightltd.highwaterlist.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import com.midknightltd.highwaterlist.data.Core
import com.midknightltd.highwaterlist.data.RuleCard
import com.midknightltd.highwaterlist.data.card
import com.midknightltd.highwaterlist.data.saveRuleCard
import com.midknightltd.highwaterlist.logic.CLAIM_MAX
import com.midknightltd.highwaterlist.logic.isRealDate
import com.midknightltd.highwaterlist.logic.parseMoney
import com.midknightltd.highwaterlist.logic.plainAmount
import java.util.UUID

/** The id S11 passes for a new typed card ("card/new?kind=..." on web). */
const val NEW_CARD = "new"

/**
 * S14 Rule card: the exact words, the amount or date rule, what it applies to. "Use this rule" only after every check.
 * A new card (from Add a limit or Add a date) is typed by the person and has no quote. The same steps as web S14.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScreensCard(
    core: Core,
    cardId: String,
    kind: String?,
    onBack: () -> Unit,
) {
    val ws by core.workspace.collectAsState()
    val isNew = cardId == NEW_CARD
    val saved = if (isNew) null else core.card(cardId)
    val places = ws.claim?.currencyPlaces ?: 2
    if (!isNew && saved == null) {
        ScreenFrame(title = S("tab.policy"), onBack = onBack, backLabel = S("common.back")) {}
        onBack()
        return
    }
    val start = remember {
        saved ?: run {
            val t = core.now()
            val date = kind == "deadline"
            RuleCard(
                id = UUID.randomUUID().toString(),
                kind = if (date) "deadline" else "sub_limit",
                title = "",
                origin = "typed",
                scope = "whole_claim",
                dateMode = if (date) "calendar_days" else null,
                countsFrom = if (date) "loss_date" else null,
                deadlineTask = if (date) "proof_of_loss" else null,
                createdAt = t,
                updatedAt = t,
            )
        }
    }
    var c by remember { mutableStateOf(start) }
    var amountText by remember { mutableStateOf(start.amountMinor?.let { plainAmount(it, places) } ?: "") }
    var daysText by remember { mutableStateOf(start.days?.toString() ?: "") }
    var readQuote by remember { mutableStateOf(start.quote == null) }
    var tick by remember { mutableStateOf(false) }
    fun set(change: (RuleCard) -> RuleCard) { c = change(c).let { n -> if (c.origin == "cloud") n.copy(edited = true) else n } }

    val isLimit = c.kind == "sub_limit"
    val isDate = c.kind == "deadline"
    val amount = if (amountText.isBlank()) null else parseMoney(amountText, places, CLAIM_MAX)
    val amountErr = if (isLimit && (amount == null || !amount.ok)) S("item.price_error") else null
    val days = daysText.toLongOrNull()
    val daysErr = if (isDate && c.dateMode == "calendar_days" && (!Regex("^\\d+$").matches(daysText) || days == null || days < 1 || days > 3650)) S("item.qty_error") else null
    val exactErr = if (isDate && c.dateMode == "exact_date" && !isRealDate(c.exactDueDate)) S("setup.date_error") else null
    val scopeErr = if (isLimit && c.scope == "selected_items" && c.itemIds.isEmpty()) S("card.select") else null
    val titleErr = if (c.title.isBlank()) S("item.name_error") else null
    // Spec A S14: a limit is used only with Whole claim or items picked. Spec A 6d: a deadline only with Calendar days
    // or Exact date; "Words only" cannot be in use and shows the quote. The cloud schema and the Firestore rules refuse
    // both in use, so such a card would never sync. As web logic/ruleCard.ts useBlock.
    val limitBlock = isLimit && c.scope == "quote_only"
    val dateBlock = isDate && c.dateMode != "calendar_days" && c.dateMode != "exact_date"
    val ready = readQuote && tick && !limitBlock && !dateBlock && amountErr == null && daysErr == null && exactErr == null && scopeErr == null && titleErr == null
    val items = ws.items.values.filter { it.confirmed }

    fun store(inUse: Boolean) {
        val card = c.copy(
            title = c.title.trim().take(80),
            inUse = inUse,
            scopeConfirmed = inUse || c.scopeConfirmed,
            amountMinor = if (isLimit && amount != null && amount.ok) amount.minor else c.amountMinor,
            days = if (isDate && c.dateMode == "calendar_days") days else null,
            scope = if (isLimit) c.scope else "quote_only",
            // The "What is due" choice shows Other while nothing is picked: save what it shows.
            deadlineTask = if (isDate) c.deadlineTask ?: "other" else c.deadlineTask,
        )
        if (isLimit && inUse) core.telemetry.log("limit_scope_start", mapOf("scope" to if (card.scope == "whole_claim") "whole_claim" else "selected_items"))
        core.saveRuleCard(card)
        core.telemetry.log(if (inUse) "rule_use" else "rule_not_mine", mapOf("kind" to card.kind))
        if (isLimit && inUse) core.telemetry.log("limit_scope_end", mapOf("scope" to if (card.scope == "whole_claim") "whole_claim" else "selected_items", "ok" to "1"))
        onBack()
    }

    ScreenFrame(title = S("tab.policy"), onBack = onBack, backLabel = S("common.back")) {
        Column(modifier = Modifier.fillMaxWidth().testTag("card-screen"), verticalArrangement = Arrangement.spacedBy(Tokens.gap)) {
            HintField(
                label = S("card.title_field"),
                hint = "",
                text = c.title,
                onValueChange = { v -> if (v.length <= 80) set { it.copy(title = v) } },
                error = titleErr.takeIf { c.title.isNotEmpty() || !isNew },
                modifier = Modifier.testTag("card-title"),
            )
            c.quote?.let { q ->
                Row(horizontalArrangement = Arrangement.spacedBy(Tokens.inner)) {
                    Text(
                        text = if (c.endPage != null) S("card.pages", "a" to (c.page ?: ""), "b" to c.endPage) else S("card.page", "n" to (c.page ?: "")),
                        style = AppType.small,
                        color = AppTheme.pal.secondText,
                    )
                    SourceChip(side = "cloud")
                }
                CardBox { Text(text = q, style = AppType.body, color = AppTheme.pal.text) }
                Text(text = S("card.found"), style = AppType.small, color = AppTheme.pal.secondText)
                TickLine(text = S("card.read_quote"), on = readQuote, tag = "card-read") { readQuote = it }
            }
            if (c.origin == "typed") Text(text = S("policy.typed"), style = AppType.small, color = AppTheme.pal.secondText)
            if (c.edited) Text(text = S("card.edited"), style = AppType.small, color = AppTheme.pal.secondText)

            if (isLimit) {
                c.amountText?.let { Text(text = it, style = AppType.small, color = AppTheme.pal.secondText) }
                HintField(
                    label = S("card.amount"),
                    hint = "",
                    text = amountText,
                    onValueChange = { amountText = it; set { x -> x } },
                    error = if (amountText.isNotEmpty()) amountErr else null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.testTag("card-amount"),
                )
                ChoiceRow(
                    label = S("card.applies"),
                    options = listOf("whole_claim" to S("card.whole"), "selected_items" to S("card.select")),
                    selected = c.scope.takeIf { it != "quote_only" },
                    onSelect = { v -> set { it.copy(scope = v) } },
                )
                if (c.scope == "selected_items") {
                    val cats = items.map { it.category }.distinct()
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Tokens.gap), verticalArrangement = Arrangement.spacedBy(Tokens.gap)) {
                        cats.forEach { k ->
                            SandbagButton(text = S.label("category", k), primary = false, onClick = {
                                set { x -> x.copy(itemIds = (x.itemIds + items.filter { it.category == k }.map { it.id }).distinct().take(500)) }
                            })
                        }
                    }
                    items.forEach { i ->
                        TickLine(text = i.name, on = c.itemIds.contains(i.id), tag = "card-item-${i.id}") { on ->
                            set { x -> x.copy(itemIds = if (on) x.itemIds + i.id else x.itemIds - i.id) }
                        }
                    }
                }
            }

            if (isDate) {
                c.timingText?.let { Text(text = it, style = AppType.small, color = AppTheme.pal.secondText) }
                ChoiceRow(
                    label = S("card.due_what"),
                    options = listOf("proof_of_loss", "inventory", "repair", "other").map { it to S("card.task_$it") },
                    selected = c.deadlineTask ?: "other",
                    onSelect = { v -> set { it.copy(deadlineTask = v) } },
                )
                ChoiceRow(
                    label = S("card.how"),
                    options = listOf("calendar_days" to S("card.calendar"), "exact_date" to S("card.exact"), "quote_only" to S("card.words")),
                    selected = c.dateMode,
                    onSelect = { v -> set { it.copy(dateMode = v) } },
                )
                if (c.dateMode == "calendar_days") {
                    HintField(
                        label = S("card.days"),
                        hint = "",
                        text = daysText,
                        onValueChange = { daysText = it; set { x -> x } },
                        error = if (daysText.isNotEmpty()) daysErr else null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.testTag("card-days"),
                    )
                    ChoiceRow(
                        label = S("card.from"),
                        options = listOf("loss_date" to S("setup.date"), "insurer_request" to S("card.from_insurer_request"), "payment" to S("card.from_payment"), "other" to S("card.from_other")),
                        selected = c.countsFrom ?: "loss_date",
                        onSelect = { v -> set { it.copy(countsFrom = v) } },
                    )
                    if ((c.countsFrom ?: "loss_date") != "loss_date") {
                        HintField(
                            label = S("page.start"),
                            hint = core.today(),
                            text = c.startDate ?: "",
                            onValueChange = { v -> set { it.copy(startDate = v.ifBlank { null }) } },
                            error = if (!c.startDate.isNullOrEmpty() && !isRealDate(c.startDate)) S("setup.date_error") else null,
                        )
                    }
                }
                if (c.dateMode == "exact_date") {
                    HintField(
                        label = S("card.exact"),
                        hint = core.today(),
                        text = c.exactDueDate ?: "",
                        onValueChange = { v -> set { it.copy(exactDueDate = v.ifBlank { null }) } },
                        error = if (!c.exactDueDate.isNullOrEmpty()) exactErr else null,
                        modifier = Modifier.testTag("card-exact"),
                    )
                }
            }

            TickLine(text = S("card.tick"), on = tick, tag = "card-tick") { tick = it }
            if (isDate && c.dateMode == "quote_only") Text(S("card.no_math"), style = AppType.small, color = AppTheme.pal.secondText, modifier = Modifier.testTag("card-no-math"))
            if (readQuote && limitBlock) Text(S("card.why_limit"), style = AppType.small, color = AppTheme.pal.secondText, modifier = Modifier.testTag("card-why-limit"))
            if (readQuote && dateBlock && c.dateMode != "quote_only") Text(S("card.why_date"), style = AppType.small, color = AppTheme.pal.secondText, modifier = Modifier.testTag("card-why-date"))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Tokens.gap)) {
                SandbagButton(text = S("card.use"), primary = true, enabled = ready, modifier = Modifier.weight(1f).testTag("card-use"), onClick = { store(true) })
                if (!isNew) SandbagButton(text = S("card.not_mine"), primary = false, modifier = Modifier.weight(1f), onClick = { store(false) })
            }
        }
    }
}
