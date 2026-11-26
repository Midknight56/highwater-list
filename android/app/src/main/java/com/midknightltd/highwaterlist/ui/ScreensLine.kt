package com.midknightltd.highwaterlist.ui

import com.midknightltd.highwaterlist.data.saveItem
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import com.midknightltd.highwaterlist.data.Core
import com.midknightltd.highwaterlist.data.Format
import com.midknightltd.highwaterlist.data.Why
import com.midknightltd.highwaterlist.data.addProposals
import com.midknightltd.highwaterlist.data.drop
import com.midknightltd.highwaterlist.data.keep
import com.midknightltd.highwaterlist.data.readLine
import com.midknightltd.highwaterlist.logic.LeftRow
import com.midknightltd.highwaterlist.logic.LineRow
import com.midknightltd.hybridkit.gate.GateState
import com.midknightltd.hybridkit.core.Side
import kotlinx.coroutines.launch

/** S6 Typed line: a few typed words in, rows out (F2). A row the checks left out is shown with its reason. */
@Composable
fun LineScreen(
    core: Core,
    roomId: String,
    nav: NavState,
    modifier: Modifier = Modifier,
    photoId: String? = null,
) {
    val ws by core.workspace.collectAsState()
    val scope = rememberCoroutineScope()
    val gate by core.gate.state.collectAsState()
    val cloud = canReadInCloud(core)
    val field = remember { FocusRequester() }
    var readJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var text by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var proposalIds by remember { mutableStateOf<List<String>>(emptyList()) }
    var note by remember { mutableStateOf<String?>(null) }
    var left by remember { mutableStateOf<List<LeftRow>>(emptyList()) }
    var showLeft by remember { mutableStateOf(false) }
    // As web: the first Keep asks "What happened to these items?"; later Keeps on this screen use the same answer.
    var damage by remember { mutableStateOf<String?>(null) }
    var askFor by remember { mutableStateOf<String?>(null) }
    // A line that names another room puts the row there and says so, with Undo (spec S6).
    var putIn by remember { mutableStateOf<String?>(null) }

    fun submit() {
        val line = text.trim()
        if (line.isEmpty() || busy) return
        busy = true
        note = null
        readJob = scope.launch {
            val out = core.readLine(line)
            note = when {
                out.why == Why.PERSONAL -> S("line.personal")
                out.why == Why.QUOTA -> S("wait.cloud", "time" to Format.clock(out.nextTryMs ?: 0L))
                out.plain && out.why == Why.CHECKS -> S("line.error")
                else -> null
            } ?: core.deviceNote.value // spec A 11: the phone model's words after busy or its battery share
            val source = when (out.side) {
                Side.DEVICE -> "device"
                Side.CLOUD -> "cloud"
                else -> "typed"
            }
            val byRoom = out.rows.groupBy { r -> r.room_id?.takeIf { id -> ws.rooms.containsKey(id) } ?: roomId }
            val added = byRoom.flatMap { (room, rows) ->
                core.addProposals(
                    rows.map { LineRow(it.name, it.qty, it.cat, it.age_years, it.room) },
                    room,
                    source = source,
                    madeBy = "line",
                    originalWords = if (out.plain) line else "",
                    photoIds = listOfNotNull(photoId),
                )
            }
            proposalIds = added.map { it.id } + proposalIds
            putIn = added.lastOrNull { it.roomId != roomId }?.id
            left = out.left
            if (!out.plain && out.rows.isEmpty() && out.left.isEmpty()) note = S("line.none") else text = ""
            busy = false
        }
    }

    ScreenFrame(
        title = S("line.title"),
        modifier = modifier,
        onClose = { nav.back() },
        closeLabel = S("common.done")
    ) {
        HintField(
            label = S("line.title"),
            hint = S("line.hint"),
            text = text,
            onValueChange = { if (it.length <= 300) text = it },
            modifier = Modifier.testTag("line-text").focusRequester(field),
        )

        if (busy) {
            ReadingMark(word = S("common.reading"), onStop = { readJob?.cancel(); busy = false })
        } else {
            SandbagButton(
                text = S("line.add"),
                enabled = text.isNotBlank(),
                modifier = Modifier.testTag("line-add"),
                onClick = { submit() }
            )
        }
        ReadModelCard(core, onType = { field.requestFocus() })

        note?.takeUnless { it == S("line.error") && gate !is GateState.Ready && !cloud }?.let { Text(text = it, style = Type.small, color = Tokens.p.secondText, modifier = Modifier.testTag("line-note")) }

        putIn?.let { id -> ws.item(id) }?.takeIf { it.roomId != roomId }?.let { moved ->
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Tokens.inner)) {
                Text(
                    text = S("line.put_in", "room" to (ws.rooms[moved.roomId]?.name ?: "")),
                    style = Type.small,
                    color = Tokens.p.text,
                    modifier = Modifier.testTag("line-put-in"),
                )
                SandbagButton(
                    text = S("common.undo"),
                    kind = SandbagKind.Second,
                    modifier = Modifier.testTag("line-undo"),
                    onClick = { core.saveItem(moved.copy(roomId = roomId)); putIn = null }
                )
            }
        }

        if (left.isNotEmpty()) {
            Text(
                text = S(if (left.any { it.why == "measurement" }) "line.left_count" else "line.left_out", "n" to left.size),
                style = Type.bodyBold,
                color = Tokens.p.text,
                modifier = Modifier.fillMaxWidth().clickable { showLeft = !showLeft }.testTag("line-left"),
            )
            if (showLeft) {
                SectionTitle(text = S("line.left_title"))
                left.forEach { r ->
                    CardBox(modifier = Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(Tokens.inner)) {
                            Text(text = r.name.ifBlank { S("line.no_name") }, style = Type.bodyBold, color = Tokens.p.text)
                            Text(
                                text = when (r.why) {
                                    "qty" -> S("line.why_qty", "qty" to r.qty)
                                    "age" -> S("line.why_age", "age" to (r.age_years ?: ""))
                                    "measurement" -> S("line.why_measurement")
                                    else -> S("line.why_name")
                                },
                                style = Type.small,
                                color = Tokens.p.secondText,
                            )
                        }
                    }
                }
            }
        }

        askFor?.let { id ->
            CardBox(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(Tokens.inner)) {
                    SectionTitle(text = S("photo.what_happened"))
                    for (state in listOf("damaged", "destroyed", "missing")) {
                        SandbagButton(
                            text = S("damage_state.$state"),
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                damage = state
                                core.keep(listOf(id), damageState = state)
                                proposalIds = proposalIds - id
                                askFor = null
                            }
                        )
                    }
                }
            }
        }

        proposalIds.forEach { id ->
            val item = ws.item(id)
            if (item != null && !item.confirmed) {
                CardBox(modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(Tokens.inner)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(text = item.name, style = Type.bodyBold, color = Tokens.p.text, modifier = Modifier.weight(1f))
                            SourceChip(side = item.source)
                        }
                        HintField(
                            label = S("line.age"),
                            value = item.ageYears?.toString() ?: "",
                            onValueChange = { v -> core.saveItem(item.copy(ageYears = v.filter(Char::isDigit).take(2).toIntOrNull())) },
                            placeholder = S("line.age"),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.testTag("row-age-${item.id}"),
                        )
                        if (item.originalWords.isNotBlank()) {
                            Text(text = "${S("line.original")}: ${item.originalWords}", style = Type.small, color = Tokens.p.secondText)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(Tokens.gap)
                        ) {
                            SandbagButton(
                                text = S("common.keep"),
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    val d = damage
                                    if (d == null) askFor = item.id
                                    else {
                                        core.keep(listOf(item.id), damageState = d)
                                        proposalIds = proposalIds - item.id
                                    }
                                }
                            )
                            SandbagButton(
                                text = S("common.drop"),
                                modifier = Modifier.weight(1f),
                                kind = SandbagKind.Second,
                                onClick = {
                                    core.drop(listOf(item.id))
                                    proposalIds = proposalIds - item.id
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
