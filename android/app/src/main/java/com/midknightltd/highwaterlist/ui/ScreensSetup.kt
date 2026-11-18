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
import androidx.compose.ui.platform.testTag
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import com.midknightltd.highwaterlist.data.Core
import com.midknightltd.highwaterlist.data.Format
import com.midknightltd.highwaterlist.data.claimErrors
import com.midknightltd.highwaterlist.data.loadWalkthrough
import com.midknightltd.highwaterlist.data.startClaim
import com.midknightltd.highwaterlist.logic.Shared
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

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
    // S2 Money as web S02Setup.tsx: the listed codes (shared/tables/currencies.json), the device's own first, and
    // "Other" with a 3 letter code and 0 to 3 decimal places (spec A S2, Rev: A5, E16).
    val table = remember { Shared.json("tables/currencies.json") }
    val listed = remember { table["listed"]!!.jsonArray.map { it.jsonPrimitive.content } }
    var pick by remember { mutableStateOf(localeCurrency().let { if (it in listed) it else listed.first() }) }
    var otherCode by remember { mutableStateOf("") }
    var otherPlaces by remember { mutableIntStateOf(2) }
    val currency = if (pick == "other") otherCode.trim().uppercase() else pick
    val currencyPlaces = if (pick == "other") otherPlaces else table["places"]?.jsonObject?.get(pick)?.jsonPrimitive?.intOrNull ?: 2
    val codeOk = currency.length == 3 && currency.all { it in 'A'..'Z' }
    val example = if (codeOk) {
        val p10 = (0 until currencyPlaces).fold(1L) { a, _ -> a * 10 }
        Format.money(1234L * p10 + (if (currencyPlaces > 0) 5L * p10 / 10 else 0L), currency, currencyPlaces)
    } else null
    var home by remember { mutableStateOf<String?>("house") }
    var errors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    val privateData by core.privateData.collectAsState()

    fun onStart() {
        val errs = core.claimErrors(lossDateText, currency, currencyPlaces).mapValues { (field, said) ->
            if (field == "currency") S("setup.other_code_error") else said
        }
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
        title = S("setup.title"),
        modifier = modifier
    ) {
        // Date of loss
        HintField(
            label = S("setup.date"),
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
            label = S("setup.cause"),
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
            label = S("setup.money"),
            options = listed.map { it to it } + ("other" to S("cause.other")),
            selection = pick,
            onSelect = {
                pick = it
                errors = errors - "currency"
            },
            modifier = Modifier.testTag("setup-money"),
        )
        if (pick == "other") {
            HintField(
                label = S("setup.other_code"),
                hint = "",
                text = otherCode,
                onValueChange = { if (it.length <= 3) { otherCode = it; errors = errors - "currency" } },
                error = errors["currency"],
                modifier = Modifier.testTag("setup-code"),
            )
            ChoiceRow(
                label = S("setup.places"),
                options = (0..3).map { it to it.toString() },
                selection = otherPlaces,
                onSelect = { otherPlaces = it },
                modifier = Modifier.testTag("setup-places"),
            )
        }
        if (example != null) {
            Text(text = S("setup.example", "amount" to example), style = AppType.small, color = AppTheme.pal.secondText)
        }

        // Home
        ChoiceRow(
            label = S("setup.home"),
            options = listOf(
                "house" to S("home_kind.house"),
                "apartment" to S("home_kind.apartment"),
                "other" to S("home_kind.other")
            ),
            selection = home,
            onSelect = { home = it }
        )

        // As web S02: with Sync my list on, setup says where the list goes.
        if (privateData.consent?.syncOn ?: core.consent.syncOn) {
            Text(
                text = S("setup.sync_line"),
                style = AppType.small,
                color = AppTheme.pal.secondText,
                modifier = Modifier.testTag("setup-sync-line"),
            )
        }

        // Action buttons
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = Tokens.gap),
            verticalArrangement = Arrangement.spacedBy(Tokens.gap)
        ) {
            SandbagButton(
                text = S("setup.start"),
                onClick = { onStart() }
            )
        }
    }
}

/** The device's own currency for S2's first pick, as web S02Setup.tsx `localeCurrency` (same regions); else USD. */
private val REGION_CURRENCY = mapOf(
    "CA" to "CAD", "US" to "USD", "JM" to "JMD", "GB" to "GBP", "AU" to "AUD", "BB" to "BBD", "BS" to "BSD", "TT" to "TTD",
    "MX" to "MXN", "IE" to "EUR", "FR" to "EUR", "DE" to "EUR", "ES" to "EUR", "IT" to "EUR", "NL" to "EUR",
    "AG" to "XCD", "DM" to "XCD", "GD" to "XCD", "KN" to "XCD", "LC" to "XCD", "VC" to "XCD",
)

fun localeCurrency(region: String = java.util.Locale.getDefault().country): String = REGION_CURRENCY[region.uppercase()] ?: "USD"
