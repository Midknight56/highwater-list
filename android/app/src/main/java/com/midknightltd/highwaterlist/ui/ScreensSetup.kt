package com.midknightltd.highwaterlist.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.midknightltd.highwaterlist.data.Core
import com.midknightltd.highwaterlist.data.Format
import com.midknightltd.highwaterlist.data.claimErrors
import com.midknightltd.highwaterlist.data.loadWalkthrough
import com.midknightltd.highwaterlist.data.startClaim

/**
 * S2 Claim setup: the four facts the rest needs.
 */
@Composable
fun SetupScreen(
    core: Core,
    nav: NavState,
    modifier: Modifier = Modifier
) {
    var lossDateText by remember { mutableStateOf(core.today()) }
    var cause by remember { mutableStateOf<String?>("hurricane") }
    var currency by remember { mutableStateOf("USD") }
    var currencyPlaces by remember { mutableIntStateOf(2) }
    var home by remember { mutableStateOf<String?>("house") }
    var errors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }

    fun onStart() {
        val errs = core.claimErrors(lossDateText, currency, currencyPlaces)
        if (errs.isNotEmpty()) {
            errors = errs
            return
        }
        val ok = core.startClaim(
            lossDate = lossDateText,
            cause = cause ?: "hurricane",
            currency = currency,
            places = currencyPlaces,
            home = home ?: "house"
        )
        if (ok) {
            nav.replace(Screen.Main(MainTab.List))
        }
    }

    ScreenFrame(
        title = S("setup_title"),
        modifier = modifier
    ) {
        // Date of loss
        HintField(
            label = S("setup_loss_date"),
            hint = Format.date(core.today()),
            text = Format.date(lossDateText),
            onValueChange = {
                lossDateText = it
                errors = errors - "date"
            },
            error = errors["date"]
        )

        // Cause
        ChoiceRow(
            label = S("setup_cause"),
            options = listOf(
                "hurricane" to S("cause.hurricane"),
                "flood" to S("cause.flood"),
                "wind" to S("cause.wind"),
                "fire" to S("cause.fire"),
                "other" to S("cause.other")
            ),
            selection = cause,
            onSelect = { cause = it }
        )

        // Currency
        ChoiceRow(
            label = S("setup_currency"),
            options = listOf(
                "USD" to "USD ($)",
                "EUR" to "EUR (€)",
                "GBP" to "GBP (£)",
                "CAD" to "CAD ($)",
                "AUD" to "AUD ($)"
            ),
            selection = currency,
            onSelect = {
                currency = it
                currencyPlaces = if (it == "JPY") 0 else 2
                errors = errors - "currency"
            }
        )

        // Home
        ChoiceRow(
            label = S("setup_home"),
            options = listOf(
                "house" to S("home_kind.house"),
                "apartment" to S("home_kind.apartment"),
                "other" to S("home_kind.other")
            ),
            selection = home,
            onSelect = { home = it }
        )

        // Action buttons
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = Tokens.gap),
            verticalArrangement = Arrangement.spacedBy(Tokens.gap)
        ) {
            SandbagButton(
                text = S("setup_start"),
                onClick = { onStart() }
            )

            SandbagButton(
                text = S("setup_walkthrough"),
                kind = SandbagKind.Second,
                onClick = {
                    if (core.loadWalkthrough()) {
                        nav.replace(Screen.Main(MainTab.List))
                    }
                }
            )
        }
    }
}
