package com.midknightltd.highwaterlist.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.testTag
import com.midknightltd.highwaterlist.data.readPage
import kotlinx.coroutines.launch
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.midknightltd.highwaterlist.data.Core
import com.midknightltd.highwaterlist.data.Money
import com.midknightltd.highwaterlist.data.PersonalPage
import com.midknightltd.highwaterlist.data.savePage
import com.midknightltd.highwaterlist.logic.isRealDate
import com.midknightltd.hybridkit.gate.GateState

@Composable
fun ScreensPage(
    core: Core,
    onBack: () -> Unit,
) {
    val priv by core.privateData.collectAsState()
    val gate by core.gate.state.collectAsState()
    var missingWhileReady by remember(gate) { mutableStateOf(false) }
    val nameField = remember { FocusRequester() }
    val initialPage = priv.page ?: PersonalPage(updatedAt = core.now())

    var name by remember { mutableStateOf(initialPage.insuredName) }
    var address by remember { mutableStateOf(initialPage.address) }
    var policyNumber by remember { mutableStateOf(initialPage.policyNumber) }
    var claimNumber by remember { mutableStateOf(initialPage.claimNumber) }
    var limitText by remember {
        mutableStateOf(initialPage.contentsLimitMinor?.let { Money.plainAmount(it, core.claim?.currencyPlaces ?: 2) } ?: "")
    }
    var deductibleText by remember {
        mutableStateOf(initialPage.deductibleMinor?.let { Money.plainAmount(it, core.claim?.currencyPlaces ?: 2) } ?: "")
    }
    var startText by remember { mutableStateOf(initialPage.periodStart ?: "") }
    var endText by remember { mutableStateOf(initialPage.periodEnd ?: "") }

    val errors = remember { mutableStateMapOf<String, String>() }
    val marks = remember { mutableStateMapOf<String, Boolean>() }
    val scope = rememberCoroutineScope()
    var reading by remember { mutableStateOf(false) }
    var readNote by remember { mutableStateOf<String?>(null) }
    val places = core.claim?.currencyPlaces ?: 2
    fun mark(key: String) = if (marks[key] == true) S("page.check_me") else null
    val actions = rememberPhotoActions { p ->
        if (p == null || !core.gate.isReady) return@rememberPhotoActions
        reading = true
        readNote = null
        scope.launch {
            var unavailable = false
            val r = core.readPage(p.bitmap, p.jpeg.size) { unavailable = true }
            reading = false
            if (r == null) {
                if (unavailable) missingWhileReady = true
                else if (core.gate.isReady) readNote = S("page.error")
                return@launch
            }
            val f = r.form
            if (f.insured_name.isNotBlank()) name = f.insured_name
            if (f.address.isNotBlank()) address = f.address
            if (f.policy_number.isNotBlank()) policyNumber = f.policy_number
            f.contents_limit_minor?.let { limitText = Money.plainAmount(it, places) }
            f.deductible_minor?.let { deductibleText = Money.plainAmount(it, places) }
            f.period_start?.let { startText = it }
            f.period_end?.let { endText = it }
            marks.clear()
            r.marks.forEach { marks[it] = true }
        }
    }

    ScreenFrame(
        title = S("page.title"),
        onBack = onBack,
        backLabel = S("common.back"),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            ChipView(
                text = S("page.never"),
                kind = ChipKind.Device,
            )

            if (gate is GateState.Ready && !missingWhileReady) {
                if (reading) ReadingMark(word = S("common.reading"))
                else SandbagButton(text = S("page.read_photo"), primary = false, onClick = actions.pick, modifier = Modifier.testTag("page-read"))
            }
            ReadModelCard(core, onType = { nameField.requestFocus() }, missingWhileReady = missingWhileReady)
            if (gate is GateState.Ready) readNote?.let { ErrorLine(text = it) }
            if (marks.values.any { it }) {
                SandbagButton(text = S("page.looks_right"), primary = false, onClick = { marks.clear() }, modifier = Modifier.testTag("page-looks-right"))
            }
            Text(
                text = S("page.type_it"),
                style = AppType.title,
                color = AppTheme.pal.text,
            )

            HintField(
                label = S("page.name"),
                value = name,
                onValueChange = { name = it; marks.remove("insured_name") },
                placeholder = S("page.name_hint"),
                modifier = Modifier.focusRequester(nameField),
                error = errors["name"] ?: mark("insured_name"),
            )

            HintField(
                label = S("page.address"),
                value = address,
                onValueChange = { address = it; marks.remove("address") },
                placeholder = "",
                error = errors["address"] ?: mark("address"),
            )

            HintField(
                label = S("page.policy_number"),
                value = policyNumber,
                onValueChange = { policyNumber = it; marks.remove("policy_number") },
                placeholder = S("page.policy_number_hint"),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                error = errors["policyNumber"] ?: mark("policy_number"),
            )

            HintField(
                label = S("page.claim_number"),
                value = claimNumber,
                onValueChange = { claimNumber = it },
                placeholder = S("page.claim_number_hint"),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                error = errors["claimNumber"],
            )

            HintField(
                label = S("page.contents_limit"),
                value = limitText,
                onValueChange = { limitText = it; marks.remove("contents_limit_minor") },
                placeholder = "",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                error = errors["limit"] ?: mark("contents_limit_minor"),
            )

            HintField(
                label = S("page.deductible"),
                value = deductibleText,
                onValueChange = { deductibleText = it; marks.remove("deductible_minor") },
                placeholder = "",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                error = errors["deductible"] ?: mark("deductible_minor"),
            )

            HintField(
                label = S("page.start"),
                value = startText,
                onValueChange = { startText = it; marks.remove("period_start") },
                placeholder = "",
                error = errors["start"] ?: mark("period_start"),
            )

            HintField(
                label = S("page.end"),
                value = endText,
                onValueChange = { endText = it; marks.remove("period_end") },
                placeholder = "",
                error = errors["end"] ?: mark("period_end"),
            )

            SandbagButton(
                text = S("common.save"),
                primary = true,
                onClick = {
                    errors.clear()
                    if (marks.values.any { it }) {
                        readNote = S("page.marks_left")
                        return@SandbagButton
                    }
                    val places = core.claim?.currencyPlaces ?: 2
                    var limitMinor: Long? = null
                    if (limitText.isNotBlank()) {
                        val parsed = Money.parse(limitText, places)
                        if (parsed.minor != null) {
                            limitMinor = parsed.minor
                        } else {
                            errors["limit"] = "Use a valid amount"
                        }
                    }

                    var deductibleMinor: Long? = null
                    if (deductibleText.isNotBlank()) {
                        val parsed = Money.parse(deductibleText, places)
                        if (parsed.minor != null) {
                            deductibleMinor = parsed.minor
                        } else {
                            errors["deductible"] = "Use a valid amount"
                        }
                    }

                    if (startText.isNotBlank() && !isRealDate(startText)) {
                        errors["start"] = "Type a real date"
                    }
                    if (endText.isNotBlank() && !isRealDate(endText)) {
                        errors["end"] = "Type a real date"
                    }
                    if (startText.isNotBlank() && endText.isNotBlank() &&
                        isRealDate(startText) && isRealDate(endText) &&
                        startText >= endText
                    ) {
                        errors["end"] = "The end is after the start"
                    }

                    if (errors.isEmpty()) {
                        val updated = initialPage.copy(
                            insuredName = name.trim(),
                            address = address.trim(),
                            policyNumber = policyNumber.trim(),
                            claimNumber = claimNumber.trim(),
                            contentsLimitMinor = limitMinor,
                            deductibleMinor = deductibleMinor,
                            periodStart = startText.ifBlank { null },
                            periodEnd = endText.ifBlank { null },
                            updatedAt = core.now(),
                        )
                        core.savePage(updated)
                        onBack()
                    }
                },
            )

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
