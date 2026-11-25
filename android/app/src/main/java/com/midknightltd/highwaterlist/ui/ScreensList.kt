package com.midknightltd.highwaterlist.ui

import androidx.compose.ui.unit.sp
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.FlowRow
import com.midknightltd.highwaterlist.data.proofDue
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.testTag
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.midknightltd.highwaterlist.data.Core
import com.midknightltd.highwaterlist.data.Format
import com.midknightltd.highwaterlist.data.addRoom
import com.midknightltd.highwaterlist.logic.bytesText
import androidx.compose.runtime.produceState
import com.midknightltd.highwaterlist.data.pairs
import com.midknightltd.highwaterlist.data.roomTotal
import com.midknightltd.highwaterlist.data.totals
import com.midknightltd.highwaterlist.data.undoMerge

/**
 * S3 List (home): the hero number, the rooms, one tap to add.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ListScreen(
    core: Core,
    nav: NavState,
    modifier: Modifier = Modifier
) {
    val ws by core.workspace.collectAsState()
    val t = core.totals
    val cur = ws.claim?.currency ?: "USD"
    val places = ws.claim?.currencyPlaces ?: 2
    var showAddRoom by remember { mutableStateOf(false) }
    val loadProblem by core.loadProblem.collectAsState()

    // The saved list could not be read: only the error and Try again, nothing that could save over it.
    if (loadProblem != null) {
        PageScroll(modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = Tokens.edge, vertical = Tokens.inner),
                verticalArrangement = Arrangement.spacedBy(Tokens.gap)
            ) {
                CardBox(modifier = Modifier.fillMaxWidth().testTag("load-error")) {
                    Text(text = S("err.load"), style = Type.body, color = Tokens.p.text)
                }
                SandbagButton(text = S("common.retry"), onClick = { core.reload() })
            }
        }
        return
    }

    PageScroll(modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = Tokens.edge, vertical = Tokens.inner),
            verticalArrangement = Arrangement.spacedBy(Tokens.gap),
        ) {
            // Hero Card
            HeroCard(
                items = t.items,
                documented = Format.money(t.documented, cur, places),
                checked = t.checked,
                fill = t.fill,
                estimated = if (t.estimates > 0) Format.money(t.estimated, cur, places) else null
            )

            // Sent bytes row (opens S21 What Goes Up)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = Tokens.touch)
                    .semantics { role = Role.Button }
                    .clickable { nav.to(Screen.WhatGoesUpScreen()) }
                    .padding(horizontal = 12.dp, vertical = Tokens.inner),
                contentAlignment = Alignment.CenterStart
            ) {
                val ws by core.workspace.collectAsState()
                val qc by core.queue.counts.collectAsState()
                val sent by produceState(0L, ws, qc) { value = core.ledger.sentBytes() }
                val kept = ws.photos.values.sumOf { it.originalBytes }
                Row(horizontalArrangement = Arrangement.spacedBy(Tokens.inner), verticalAlignment = Alignment.Top) {
                    AppIcon("mobile", tint = Tokens.p.secondText, size = 16.sp)
                    Text(
                        text = if (kept > 0) S("list.bytes", "kept" to bytesText(kept), "sent" to bytesText(sent)) else S("list.bytes_no_photos", "sent" to bytesText(sent)),
                        style = Type.small,
                        color = Tokens.p.secondText
                    )
                }
            }

            // Due line, only when a due date exists: amber at 14 days or fewer, flare at 3 or fewer (spec A S3).
            core.proofDue()?.let { d ->
                // The due date as a block with its icon: the wait colours (amber), or the error colour (flare).
                val dueFill = if (d.tone == "flare") Tokens.p.error else Tokens.p.waiting
                val dueInk = if (d.tone == "flare") Tokens.p.background else Tokens.p.waitingText
                Row(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(dueFill).padding(horizontal = 12.dp, vertical = 10.dp).testTag("list-due"),
                    horizontalArrangement = Arrangement.spacedBy(Tokens.inner),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AppIcon("event", tint = dueInk)
                    Text(text = S("list.due", "words" to d.words), style = Type.smallBold, color = dueInk)
                }
            }

            // Undo merge banner if active
            val undo = core.lastMerge
            if (undo != null && undo.expiresMs > core.env.clock.nowMs()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(Tokens.corner))
                        .padding(Tokens.inner),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = S("list.merged"),
                        style = Type.small,
                        color = Tokens.p.text
                    )
                    QuietButton(text = S("common.undo"), onClick = { core.undoMerge() })
                }
            }

            // Rooms or Empty State
            if (t.items == 0 && ws.proposalItems.isEmpty()) {
                EmptyStateView(
                    line = S("list.empty"),
                    picture = { RoomScene() }
                )
            } else {
                // The rooms are one grouped list: a tile with the room's icon, the name and count, the money, a chevron.
                ListCard {
                    ws.orderedRooms.forEachIndexed { index, room ->
                        val itemsInRoom = ws.itemsIn(room.id).filter { it.confirmed }
                        val roomAmt = core.roomTotal(room.id)
                        ListRow(
                            name = room.name,
                            sub = itemWords(itemsInRoom.size),
                            value = if (itemsInRoom.isNotEmpty()) Format.money(roomAmt, cur, places) else null,
                            lead = roomIcon(room.kind),
                            leadTint = Tokens.p.accentText,
                            divider = index > 0,
                            onClick = { nav.to(Screen.RoomDetail(room.id)) },
                        )
                    }
                }
            }

            // Check doubles pill if duplicates wait
            val pairsCount = core.pairs.size
            if (pairsCount > 0) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = Tokens.touch)
                        .semantics { role = Role.Button }
                        .clickable { nav.to(Screen.Doubles) }
                        .padding(horizontal = 12.dp, vertical = Tokens.inner),
                    contentAlignment = Alignment.CenterStart
                ) {
                    ChipView(text = "${S("list.check_doubles")} ($pairsCount)", kind = ChipKind.Waiting)
                }
            }

            // Add Items & Add Room buttons
            SandbagButton(
                text = S("list.add_items"),
                onClick = {
                    val lastRoom = ws.orderedRooms.firstOrNull()
                    if (lastRoom != null) {
                        nav.to(Screen.RoomDetail(lastRoom.id))
                    } else {
                        showAddRoom = true
                    }
                }
            )

            SandbagButton(
                text = S("list.add_room"),
                kind = SandbagKind.Second,
                onClick = { showAddRoom = true }
            )

            // Inline Add Room Dialog / Form
            if (showAddRoom) {
                AddRoomBox(
                    onAdd = { name, kind ->
                        core.addRoom(name, kind)
                        showAddRoom = false
                    },
                    onCancel = { showAddRoom = false }
                )
            }
        }
    }
}

/** As web S03: no rooms or items says "Nothing yet", one item "1 item", more "N items". */
private fun itemWords(n: Int): String = when (n) {
    0 -> S("list.nothing_yet")
    1 -> S("list.item_one")
    else -> S("list.items", "n" to n)
}

@Composable
fun AddRoomBox(
    onAdd: (String, String) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    // As web S03 AddRoom: a name of 1 to 40 letters and a kind from shared/tables/labels.json.
    var name by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf("other") }
    val ok = name.trim().length in 1..40
    val kinds = listOf("living_room", "kitchen", "bedroom", "bathroom", "dining_room", "office", "garage", "basement", "laundry", "outdoor", "storage", "other")

    CardBox(modifier = modifier.fillMaxWidth(), raised = true) {
        Column(verticalArrangement = Arrangement.spacedBy(Tokens.gap)) {
            SectionTitle(text = S("list.add_room"))
            HintField(
                label = S("list.room_name"),
                hint = "",
                text = name,
                onValueChange = { name = it.take(40) }
            )
            ChoiceRow(
                label = S("list.room_kind"),
                options = kinds.map { it to S("room_kind.$it") },
                selection = kind,
                onSelect = { kind = it }
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Tokens.gap)
            ) {
                SandbagButton(
                    text = S("list.add_room"),
                    modifier = Modifier.weight(1f),
                    enabled = ok,
                    onClick = { onAdd(name.trim(), kind) }
                )
                SandbagButton(
                    text = S("common.cancel"),
                    modifier = Modifier.weight(1f),
                    kind = SandbagKind.Second,
                    onClick = onCancel
                )
            }
        }
    }
}

/** The room's icon: the board draws these five; any other kind takes the first. */
internal fun roomIcon(kind: String): String = when (kind) {
    "kitchen" -> "kitchen"
    "bedroom" -> "bed"
    "bathroom" -> "bathtub"
    "office" -> "desk"
    else -> "weekend"
}
