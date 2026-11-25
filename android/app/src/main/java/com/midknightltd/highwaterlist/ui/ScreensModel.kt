package com.midknightltd.highwaterlist.ui

import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.midknightltd.highwaterlist.data.Core
import com.midknightltd.highwaterlist.data.TryOut
import com.midknightltd.highwaterlist.data.cloudOpen
import com.midknightltd.highwaterlist.data.tryCloud
import com.midknightltd.highwaterlist.data.tryDevice
import com.midknightltd.hybridkit.core.Side
import com.midknightltd.hybridkit.gate.GateState
import kotlinx.coroutines.launch

/** S20 On device model: the real gate state, Get the model, and a one sentence test on the device or the cloud. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScreensModel(
    core: Core,
    onBack: () -> Unit,
) {
    val gate by core.gate.state.collectAsState()
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var out by remember { mutableStateOf<TryOut?>(null) }
    // After a press of Check again that still finds no model, say so by the button; TalkBack reads it out.
    var stillNone by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { core.gate.refresh() }
    // As web S20: the state is logged each time it changes; Checking is not a state web has.
    LaunchedEffect(gate) { gateWord(gate)?.let { core.telemetry.log("model_state", mapOf("platform" to "android", "state" to it)) } }

    val words = gateLine(gate)

    ScreenFrame(
        title = S("more.model"),
        onBack = onBack,
        backLabel = S("common.back"),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(Tokens.gap),
        ) {
            CardBox {
                Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Tokens.inner)) {
                    Text(text = words, style = AppType.title, color = AppTheme.pal.text, modifier = Modifier.testTag("gate-words"))
                    (gate as? GateState.Ready)?.modelName?.let {
                        Text(text = it, style = AppType.small, color = AppTheme.pal.secondText)
                    }
                }
            }

            when (gate) {
                is GateState.CanDownload -> SandbagButton(text = S("gate.get"), primary = true, onClick = { scope.launch { core.telemetry.log("model_get_start", mapOf("platform" to "android")); core.gate.download(); core.telemetry.log("model_get_end", mapOf("platform" to "android", "ok" to if (core.gate.state.value is GateState.Ready) "1" else "0")) } })
                is GateState.DownloadFailed, GateState.Missing -> {
                    SandbagButton(text = S("gate.check"), primary = false, onClick = {
                        stillNone = false
                        scope.launch {
                            core.gate.refresh()
                            val now = core.gate.state.value
                            stillNone = now is GateState.Missing || now is GateState.DownloadFailed
                        }
                    })
                    if (stillNone) Text(text = S("gate.still_none"), style = AppType.small, color = AppTheme.pal.secondText, modifier = Modifier.testTag("gate-still-none").semantics { liveRegion = LiveRegionMode.Polite })
                }
                else -> Unit
            }

            if (gate is GateState.Ready) {
                SandbagButton(
                    text = S("gate.try"),
                    primary = true,
                    modifier = Modifier.testTag("gate-try"),
                    enabled = !busy,
                    onClick = {
                        busy = true
                        scope.launch {
                            out = core.tryDevice(S("gate.test_prompt"))
                            busy = false
                        }
                    },
                )
            }
            if (core.online && core.cloudOpen()) {
                SandbagButton(
                    text = S("gate.try_cloud"),
                    primary = false,
                    enabled = !busy,
                    onClick = {
                        busy = true
                        scope.launch {
                            core.tryCloud(S("gate.test_prompt"))?.let { out = it }
                            busy = false
                        }
                    },
                )
            }
            if (busy) ReadingMark(word = S("common.reading"))

            when (val o = out) {
                is TryOut.Answer -> CardBox(raised = true) {
                    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Tokens.inner)) {
                        Text(text = o.text, style = AppType.body, color = AppTheme.pal.text, modifier = Modifier.testTag("try-answer"))
                        // The time line never breaks inside: it stays on one line and moves under the chip when both do not fit.
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(Tokens.inner), verticalArrangement = Arrangement.spacedBy(Tokens.inner)) {
                            SourceChip(side = if (o.side == Side.CLOUD) "cloud" else "device")
                            Text(text = S("gate.took", "ms" to String.format(java.util.Locale.US, "%.1f s", o.ms / 1000.0)).replace(' ', '\u00A0'), style = AppType.small, color = AppTheme.pal.secondText,
                                maxLines = 1, softWrap = false, modifier = Modifier.align(Alignment.CenterVertically))
                        }
                    }
                }
                is TryOut.Error -> Text(text = S("gate.no_answer"), style = AppType.body, color = AppTheme.pal.error, modifier = Modifier.testTag("try-error"))
                null -> Unit
            }
        }
    }
}

/** Web's model_state words for the gate state. */
internal fun gateWord(g: GateState): String? = when (g) {
    GateState.Checking -> null
    GateState.Missing -> "unavailable"
    is GateState.CanDownload -> "downloadable"
    is GateState.Downloading -> "downloading"
    is GateState.Ready -> "available"
    is GateState.DownloadFailed -> "error"
}
