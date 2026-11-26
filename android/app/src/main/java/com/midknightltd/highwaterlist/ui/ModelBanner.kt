package com.midknightltd.highwaterlist.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.midknightltd.highwaterlist.data.Core
import com.midknightltd.highwaterlist.data.cloudOpen
import com.midknightltd.hybridkit.gate.GateState
import kotlinx.coroutines.launch

/** The S20 sentence for a gate state (spec A 11); the card below gives it as the reason. */
fun gateLine(g: GateState): String = when (g) {
    GateState.Checking -> S("common.reading")
    GateState.Missing -> S("gate.phone_none")
    is GateState.CheckFailed -> S("gate.check_failed")
    is GateState.CanDownload -> S("gate.downloadable")
    is GateState.Downloading -> S("gate.downloading", "pct" to downloadPct(g))
    is GateState.Ready -> S("gate.available")
    is GateState.DownloadFailed -> S("gate.error")
}

fun downloadPct(g: GateState.Downloading): Long = g.bytesTotal?.takeIf { it > 0 }?.let { g.bytesDownloaded * 100 / it } ?: 0

/** Spec A 3a, line 128: while the model downloads, a slim bar under the top bar; capture stays usable by hand. */
@Composable
fun ModelBar(gate: GateState) {
    if (gate !is GateState.Downloading) return
    Text(
        text = S("gate.bar", "pct" to downloadPct(gate)),
        style = Type.small,
        color = Tokens.p.text,
        modifier = Modifier.fillMaxWidth().background(Tokens.p.surface).padding(horizontal = Tokens.edge, vertical = 6.dp).testTag("model-bar"),
    )
}

/**
 * Spec A 3a, line 129: with no on device model, a card on the capture surface with the reason and the two ways on,
 * "Type it in" and, when online and allowed, "Use the cloud". Not while checking, downloading (the bar) or ready.
 */
@Composable
fun ModelMissingCard(gate: GateState, cloud: Boolean, onType: () -> Unit, onCloud: () -> Unit) {
    if (gate is GateState.Ready || gate is GateState.Checking || gate is GateState.Downloading) return
    CardBox(modifier = Modifier.fillMaxWidth().testTag("model-missing")) {
        Column(verticalArrangement = Arrangement.spacedBy(Tokens.gap)) {
            val checkFailed = gate is GateState.CheckFailed
            Text(text = if (checkFailed) gateLine(gate) else S("gate.missing"), style = Type.bodyBold, color = Tokens.p.text)
            if (!checkFailed) Text(text = gateLine(gate), style = Type.small, color = Tokens.p.secondText)
            // Stacked: a button fills its row, so two on one row left Use the cloud with no width.
            SandbagButton(text = S("gate.type_it"), onClick = onType, modifier = Modifier.fillMaxWidth().testTag("model-type"))
            if (cloud) SandbagButton(text = S("gate.use_cloud"), kind = SandbagKind.Second, onClick = onCloud, modifier = Modifier.fillMaxWidth().testTag("model-cloud"))
        }
    }
}

@Composable
internal fun canReadInCloud(core: Core): Boolean {
    val online by core.env.signal.online.collectAsState()
    val priv by core.privateData.collectAsState()
    return online && priv.let { core.cloudOpen() }
}

@Composable
internal fun ReadModelCard(
    core: Core,
    onType: () -> Unit,
    deviceOnly: Boolean = false,
    deviceMissing: Boolean = false,
) {
    val gate by core.gate.state.collectAsState()
    val cloud = canReadInCloud(core)
    if ((!deviceOnly && cloud) || gate is GateState.Checking || (gate is GateState.Ready && !deviceMissing)) return
    CardBox(modifier = Modifier.fillMaxWidth().testTag("model-missing")) {
        Column(verticalArrangement = Arrangement.spacedBy(Tokens.gap)) {
            Text(text = gateLine(if (gate is GateState.Ready) GateState.Missing else gate), style = Type.bodyBold, color = Tokens.p.text)
            SandbagButton(text = S("gate.type_it"), onClick = onType, modifier = Modifier.fillMaxWidth().testTag("model-type"))
            if (gate is GateState.CanDownload) {
                SandbagButton(text = S("gate.get"), kind = SandbagKind.Second, modifier = Modifier.testTag("model-get"), onClick = {
                    core.env.scope.launch {
                        if (core.gate.state.value !is GateState.CanDownload) return@launch
                        core.telemetry.log("model_get_start", mapOf("platform" to "android"))
                        val result = core.gate.download()
                        core.telemetry.log("model_get_end", mapOf("platform" to "android", "ok" to if (result is GateState.Ready) "1" else "0"))
                    }
                })
            }
        }
    }
}
