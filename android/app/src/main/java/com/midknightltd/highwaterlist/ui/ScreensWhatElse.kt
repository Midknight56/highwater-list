package com.midknightltd.highwaterlist.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.midknightltd.highwaterlist.data.Core
import com.midknightltd.highwaterlist.data.addProposals
import com.midknightltd.highwaterlist.data.drop
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import com.midknightltd.highwaterlist.data.Prefs
import com.midknightltd.highwaterlist.data.whatElse
import com.midknightltd.highwaterlist.data.Why
import com.midknightltd.highwaterlist.data.makeItem
import com.midknightltd.highwaterlist.data.saveItemLogged
import com.midknightltd.highwaterlist.logic.Pill
import com.midknightltd.hybridkit.core.Side
import com.midknightltd.hybridkit.gate.GateState
import kotlinx.coroutines.launch

/** S9 What else was here? Up to 8 pills (F7, then the built in reminders); a tap adds an unconfirmed row, a second tap takes it away. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScreensWhatElse(
    core: Core,
    roomId: String,
    onDone: () -> Unit,
) {
    val ws by core.workspace.collectAsState()
    val gate by core.gate.state.collectAsState()
    val customField = remember { FocusRequester() }
    val room = ws.rooms[roomId]
    val scope = rememberCoroutineScope()
    var readJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val addedMap = remember { mutableStateMapOf<String, String>() }
    var pills by remember { mutableStateOf<List<Pill>>(emptyList()) }
    var side by remember { mutableStateOf<Side?>(null) }
    var busy by remember { mutableStateOf(false) }
    var timedOut by remember(roomId) { mutableStateOf(false) }
    var customName by remember(roomId) { mutableStateOf("") }

    fun ask(localOnly: Boolean = !core.gate.isReady) {
        val r = room ?: return
        busy = true
        readJob = scope.launch {
            val onList = ws.itemsIn(roomId).map { it.name }
            val shown = core.prefs.shownPrompts[roomId].orEmpty()
            val out = core.whatElse(r, onList, shown, localOnly)
            pills = out.pills
            side = out.side
            timedOut = out.why == Why.DEVICE_TIMEOUT
            core.savePrivate { p ->
                val pr = p.prefs ?: Prefs(deviceId = core.env.deviceId)
                p.copy(prefs = pr.copy(shownPrompts = pr.shownPrompts + (roomId to (shown + out.pills.map { it.name }).takeLast(200))))
            }
            busy = false
        }
    }
    LaunchedEffect(roomId) { ask() }

    ScreenFrame(
        title = S("else.title"),
        onBack = onDone,
        backLabel = S("common.done"),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(Tokens.gap),
        ) {
            ReadModelCard(core, onType = { customField.requestFocus() }, onCloud = { ask(false) }, cloudEnabled = !busy)
            if (busy) {
                ReadingMark(word = S("common.reading"), onStop = { readJob?.cancel(); busy = false })
            } else {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Tokens.gap),
                    verticalArrangement = Arrangement.spacedBy(Tokens.gap),
                ) {
                    pills.forEach { pill ->
                        val isAdded = addedMap.containsKey(pill.name)
                        val bg = if (isAdded) AppTheme.pal.main else AppTheme.pal.surface
                        val fg = if (isAdded) AppTheme.pal.mainText else AppTheme.pal.text
                        val border = if (isAdded) Color.Transparent else AppTheme.pal.line
                        val source = if (pill.source == "model") (if (side == Side.CLOUD) "cloud" else "device") else "builtin"
                        Box(
                            modifier = Modifier
                                .heightIn(min = Tokens.touch)
                                .widthIn(min = Tokens.touch)
                                .clip(CircleShape)
                                .background(bg)
                                .border(Tokens.hairline, border, CircleShape)
                                .clickable {
                                    if (isAdded) {
                                        addedMap.remove(pill.name)?.let { core.drop(listOf(it)) }
                                    } else {
                                        val created = core.addProposals(
                                            rows = listOf(com.midknightltd.highwaterlist.logic.LineRow(name = pill.name, qty = 1, cat = pill.category)),
                                            roomId = roomId,
                                            source = source,
                                            madeBy = "prompt",
                                        )
                                        created.firstOrNull()?.let { addedMap[pill.name] = it.id }
                                    }
                                }
                                .padding(horizontal = Tokens.gap, vertical = Tokens.inner),
                            contentAlignment = Alignment.Center,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Tokens.inner)) {
                                Text(text = if (isAdded) "✓" else "+", style = AppType.small, color = fg)
                                Text(text = pill.name, style = AppType.small, color = fg)
                                if (source != "builtin") SourceChip(side = source)
                            }
                        }
                    }
                }
            }

            if (gate !is GateState.Ready || customName.isNotEmpty() || (!busy && timedOut)) {
                if (timedOut) Text(S("err.device_timeout"), style = AppType.small, color = AppTheme.pal.error)
                HintField(
                    label = S("item.name"),
                    hint = S("item.name"),
                    text = customName,
                    onValueChange = { if (it.length <= 80) customName = it },
                    modifier = Modifier.testTag("else-custom").focusRequester(customField),
                )
                SandbagButton(
                    text = S("else.add_item"),
                    primary = false,
                    enabled = customName.isNotBlank(),
                    modifier = Modifier.testTag("else-add"),
                    onClick = {
                        val item = core.makeItem(roomId, name = customName.trim(), confirmed = false)
                        if (core.saveItemLogged(item, isNew = true)) customName = ""
                    },
                )
            }

            SandbagButton(text = S("else.more"), primary = false, enabled = !busy, onClick = { ask() })
            SandbagButton(text = S("common.done"), primary = true, onClick = onDone)
        }
    }
}
