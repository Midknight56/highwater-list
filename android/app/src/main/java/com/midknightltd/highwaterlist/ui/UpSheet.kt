package com.midknightltd.highwaterlist.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import com.midknightltd.highwaterlist.data.Core
import com.midknightltd.highwaterlist.data.modelKeyOf
import com.midknightltd.highwaterlist.data.answerEligibility
import com.midknightltd.highwaterlist.data.grantText
import com.midknightltd.highwaterlist.data.setCloudHelp
import com.midknightltd.highwaterlist.logic.bytesText
import com.midknightltd.hybridkit.base.CloudState
import com.midknightltd.hybridkit.preview.Decision

/** The countries offered on the sheet: the open list first (shared rules/cloud-regions.json), then the rest. */
private val OTHER = listOf("GB", "IE", "FR", "DE", "MX", "BS", "BB", "TT", "ZZ")

/** Why the cloud is closed, the same names as web closedReason(); null when it is open. */
fun Core.closedReason(): String? {
    val c = consent
    return when {
        !c.cloudHelpOn -> "off"
        c.adult == "unknown" || c.currentCountry == null -> "questions"
        c.adult != "yes" -> "age"
        c.currentCountry !in cloudCountries -> "country"
        else -> when (config.cloudState(true)) {
            CloudState.NOT_CHECKED -> "fetch"
            CloudState.ON -> if (allowedListMatches()) null else "allowed_list"
            else -> "release_off"
        }
    }
}

fun reasonWords(why: String): String = S(
    when (why) {
        "country" -> "more.cloud_reason_country"
        "age" -> "more.cloud_reason_age"
        "fetch" -> "more.cloud_reason_fetch"
        "release_off", "allowed_list" -> "more.cloud_reason_off"
        "questions" -> "more.cloud_reason_none"
        else -> "err.cloud_help_off"
    }
)

/** The feature's name from the shared words (up.feature_<id>); the id itself when the table has none. */
fun featureWords(feature: String): String = S("up.feature_$feature").takeUnless { it == "up.feature_$feature" } ?: feature

/** The two questions: 18 or older, and the country. Saved on this device only. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CloudQuestions(core: Core, onDone: () -> Unit) {
    val c = core.consent
    var adult by remember { mutableStateOf(if (c.adult == "unknown") null else c.adult) }
    var country by remember { mutableStateOf(c.currentCountry) }
    Column(verticalArrangement = Arrangement.spacedBy(Tokens.gap), modifier = Modifier.testTag("up-questions")) {
        ChoiceRow(
            label = S("up.adult"),
            options = listOf("yes" to S("common.yes"), "no" to S("common.no")),
            selected = adult ?: "",
            onSelect = { adult = it },
        )
        Text(text = S("up.country"), style = AppType.bodyBold, color = AppTheme.pal.text)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Tokens.gap), verticalArrangement = Arrangement.spacedBy(Tokens.gap)) {
            (core.cloudCountries + OTHER).distinct().forEach { code ->
                val on = country == code
                Box(
                    modifier = Modifier
                        .heightIn(min = Tokens.touch)
                        .background(if (on) AppTheme.pal.main else AppTheme.pal.surface)
                        .clickable { country = code }
                        .padding(horizontal = Tokens.gap, vertical = Tokens.inner)
                        .testTag("country-$code"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(text = S("country.$code"), style = AppType.small, color = if (on) AppTheme.pal.mainText else AppTheme.pal.text)
                }
            }
        }
        SandbagButton(
            text = S("up.continue"),
            primary = true,
            enabled = adult != null && country != null,
            onClick = {
                core.answerEligibility(adult == "yes", country)
                core.setCloudHelp(true)
                onDone()
            },
        )
    }
}

/** The What goes up sheet over every screen while a model call waits for the person's answer. */
@Composable
fun UpSheetHost(core: Core) {
    val req by core.sheetFlow.collectAsState()
    val r = req ?: return
    val p = r.payload
    val isPhoto = p.attachments.any { it.kind == "image" }
    val isPdf = p.attachments.any { it.kind == "pdf" }
    val isText = !isPhoto && !isPdf
    val canRemember = isText && core.whatGoesUp.canRemember(p.feature)
    var ticked by remember(r) { mutableStateOf(false) }
    var dontAsk by remember(r) { mutableStateOf(false) }
    val model = core.config.models(core.modelKeyOf(p.feature)).firstOrNull() ?: ""

    fun answer(d: Decision) {
        if (d == Decision.SEND && dontAsk && canRemember) core.grantText(p.feature)
        r.answer.complete(d)
    }

    // The keyboard from the screen behind (Type, a note) would cover Send and Not now: take the focus and close it.
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    androidx.compose.runtime.LaunchedEffect(r) {
        focus.clearFocus(force = true)
        keyboard?.hide()
    }
    // Back on the sheet is Not now, as a tap outside a sheet is on most apps; it never moves the screen behind.
    androidx.activity.compose.BackHandler { answer(Decision.NOT_NOW) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.4f))
            // Swallows taps so nothing behind the sheet can be pressed; it is not a control itself.
            .pointerInput(Unit) { detectTapGestures { } }
            .safeDrawingPadding(),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(AppTheme.pal.background)
                .verticalScroll(rememberScrollState())
                .padding(Tokens.edge)
                .testTag("up-sheet"),
            verticalArrangement = Arrangement.spacedBy(Tokens.gap),
        ) {
            SectionTitle(S("up.title"))
            val why = core.closedReason()
            when {
                why == "questions" -> CloudQuestions(core) { }
                why != null -> {
                    Text(text = S("up.blocked", "why" to reasonWords(why)), style = AppType.body, color = AppTheme.pal.text, modifier = Modifier.testTag("up-blocked"))
                    if (why == "off") SandbagButton(text = S("more.cloud"), primary = false, onClick = { core.setCloudHelp(true) })
                    SandbagButton(text = S("up.not_now"), primary = false, onClick = { answer(Decision.NOT_NOW) })
                }
                else -> {
                    UpRow(S("up.feature"), featureWords(p.feature))
                    UpRow(S("up.model"), model)
                    UpRow(S("up.size"), bytesText(p.totalBytes.toLong()))
                    p.attachments.forEach { a -> Text(text = "${a.label}, ${bytesText(a.bytes.toLong())}", style = AppType.small, color = AppTheme.pal.secondText) }
                    CardBox { Text(text = p.text, style = AppType.small, color = AppTheme.pal.text, modifier = Modifier.testTag("up-payload")) }
                    Text(text = S("up.free_line"), style = AppType.small, color = AppTheme.pal.secondText)
                    if (isPhoto) TickLine(S("up.image_tick"), ticked, "up-tick") { ticked = it }
                    if (isPdf) Text(text = S("booklet.check_every"), style = AppType.small, color = AppTheme.pal.secondText)
                    if (canRemember) TickLine(S("up.dont_ask"), dontAsk, "up-dont-ask") { dontAsk = it }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Tokens.gap)) {
                        SandbagButton(text = S("up.send"), primary = true, enabled = !isPhoto || ticked, modifier = Modifier.weight(1f).testTag("up-send"), onClick = { answer(Decision.SEND) })
                        SandbagButton(text = S("up.not_now"), primary = false, modifier = Modifier.weight(1f).testTag("up-not-now"), onClick = { answer(Decision.NOT_NOW) })
                    }
                }
            }
        }
    }
}

@Composable
private fun UpRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Tokens.gap)) {
        Text(text = label, style = AppType.bodyBold, color = AppTheme.pal.text)
        // A model name breaks after its hyphens (a zero width break point in the drawn words only).
        Text(text = value.replace("-", "-\u200B"), style = AppType.body, color = AppTheme.pal.text, modifier = Modifier.weight(1f).asWritten(value))
    }
}

@Composable
fun TickLine(text: String, on: Boolean, tag: String, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = Tokens.touch)
            .toggleable(value = on, role = androidx.compose.ui.semantics.Role.Checkbox, onValueChange = onChange)
            .padding(horizontal = Tokens.inner)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Tokens.inner),
    ) {
        // The whole row is the one touch target; the box only shows the state.
        Checkbox(checked = on, onCheckedChange = null)
        Text(text = text, style = AppType.small, color = AppTheme.pal.text, modifier = Modifier.weight(1f))
    }
}
