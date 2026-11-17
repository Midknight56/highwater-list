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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.midknightltd.highwaterlist.data.Core
import com.midknightltd.highwaterlist.data.Money
import com.midknightltd.highwaterlist.data.PersonalPage
import com.midknightltd.highwaterlist.data.savePage
import com.midknightltd.highwaterlist.logic.isRealDate

@Composable
fun ScreensPage(
    core: Core,
    onBack: () -> Unit,
) {
    val priv by core.privateData.collectAsState()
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

    ScreenFrame(
        title = "Your page",
        onBack = onBack,
        backLabel = "Back",
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            ChipView(
                text = "This page never leaves this device.",
                kind = ChipKind.Device,
            )

            Text(
                text = "Type it",
                style = AppType.title,
                color = AppTheme.pal.text,
            )

            HintField(
                label = "Name",
                value = name,
                onValueChange = { name = it },
                placeholder = "Name on the policy",
                error = errors["name"],
            )

            HintField(
                label = "Address",
                value = address,
                onValueChange = { address = it },
                placeholder = "Street, town",
                error = errors["address"],
            )

            HintField(
                label = "Policy number",
                value = policyNumber,
                onValueChange = { policyNumber = it },
                placeholder = "As printed",
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                error = errors["policyNumber"],
            )

            HintField(
                label = "Claim number",
                value = claimNumber,
                onValueChange = { claimNumber = it },
                placeholder = "If you have one",
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                error = errors["claimNumber"],
            )

            HintField(
                label = "Contents limit",
                value = limitText,
                onValueChange = { limitText = it },
                placeholder = "50000.00",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                error = errors["limit"],
            )

            HintField(
                label = "Deductible",
                value = deductibleText,
                onValueChange = { deductibleText = it },
                placeholder = "1000.00",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                error = errors["deductible"],
            )

            HintField(
                label = "Policy start (YYYY-MM-DD)",
                value = startText,
                onValueChange = { startText = it },
                placeholder = "2026-01-01",
                error = errors["start"],
            )

            HintField(
                label = "Policy end (YYYY-MM-DD)",
                value = endText,
                onValueChange = { endText = it },
                placeholder = "2027-01-01",
                error = errors["end"],
            )

            SandbagButton(
                text = "Save",
                primary = true,
                onClick = {
                    errors.clear()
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
