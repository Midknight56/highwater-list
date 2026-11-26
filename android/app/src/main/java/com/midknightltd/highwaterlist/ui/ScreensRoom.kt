package com.midknightltd.highwaterlist.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.material3.TextButton
import com.midknightltd.highwaterlist.logic.rowValue
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.midknightltd.highwaterlist.data.cloudOpen
import com.midknightltd.highwaterlist.data.Core
import com.midknightltd.highwaterlist.data.Format
import com.midknightltd.highwaterlist.data.Item
import com.midknightltd.highwaterlist.data.deleteItem
import com.midknightltd.highwaterlist.data.deleteRoom
import com.midknightltd.highwaterlist.data.drop
import com.midknightltd.highwaterlist.data.keep
import com.midknightltd.highwaterlist.data.moveRoom
import com.midknightltd.highwaterlist.data.renameRoom

/**
 * S4 Room: everything in one room, and the four ways to add (Photo, Type, What else?, By hand).
 */
@Composable
fun RoomScreen(
    core: Core,
    roomId: String,
    nav: NavState,
    modifier: Modifier = Modifier
) {
    val ws by core.workspace.collectAsState()
    val room = ws.room(roomId)
    val cur = ws.claim?.currency ?: "USD"
    val places = ws.claim?.currencyPlaces ?: 2
    val items = ws.itemsIn(roomId)

    var renaming by remember { mutableStateOf(false) }
    var renameText by remember { mutableStateOf(room?.name ?: "") }
    var refusal by remember { mutableStateOf<String?>(null) }
    var keepingItem by remember { mutableStateOf<String?>(null) }
    // As web S4: a row action that did not save keeps itself; "Not saved, retry" on the row runs it again.
    var retries by remember { mutableStateOf<Map<String, () -> Boolean>>(emptyMap()) }
    fun saved(ids: List<String>, run: () -> Boolean) {
        retries = if (run()) retries - ids.toSet() else retries + ids.associateWith { { run() } }
    }

    // As web S04: "No price", or the row's value (shared rowValue, the same number the totals use).
    fun priceWords(item: Item): String =
        if (item.priceState == "none") S("room.no_price") else Format.money(rowValue(item.toPricedRow()), cur, places)
    var askDeleteRoom by remember { mutableStateOf(false) }
    var askingItem by remember { mutableStateOf<Item?>(null) }

    // Add Bar (Photo, Type, What else?, By hand): pinned at the bottom. Above 1.3 times text the whole room scrolls,
    // header and title too, with the add bar at its end: with the tabs in two rows the fixed parts left the rows a strip
    // 15 dp high on a 320 x 568 phone, and the pinned buttons were squeezed and cut.
    val looseBar = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f
    val AddBar: @androidx.compose.runtime.Composable (Modifier) -> Unit = { modifier ->
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(Tokens.gap)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Tokens.gap)
            ) {
                SandbagButton(
                    text = S("room.photo"),
                    modifier = Modifier.weight(1f),
                    onClick = { nav.to(Screen.PhotoReview(roomId)) }
                )
                SandbagButton(
                    text = S("room.type"),
                    modifier = Modifier.weight(1f),
                    onClick = { nav.to(Screen.LineScreen(roomId)) }
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Tokens.gap)
            ) {
                SandbagButton(
                    text = S("room.what_else"),
                    kind = SandbagKind.Second,
                    modifier = Modifier.weight(1f),
                    onClick = { nav.to(Screen.WhatElse(roomId)) }
                )
                SandbagButton(
                    text = S("room.by_hand"),
                    kind = SandbagKind.Second,
                    modifier = Modifier.weight(1f),
                    onClick = { nav.to(Screen.ItemDetail("new:$roomId")) }
                )
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Tokens.p.background)
            .then(if (looseBar) Modifier.verticalScroll(rememberScrollState()) else Modifier)
    ) {
        // Room Header: Back is in the shared header; the title is a button with the picker chevron, the Prices pill wraps under it.
        LocalPageHead.current?.invoke()
        HeaderBack(onBack = { nav.back() })
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Tokens.edge, vertical = Tokens.inner),
            horizontalArrangement = Arrangement.spacedBy(Tokens.gap),
            verticalArrangement = Arrangement.spacedBy(Tokens.gap),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button) { renameText = room?.name ?: ""; refusal = null; renaming = !renaming }
                    .padding(horizontal = 8.dp)
                    .testTag("room-title"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = room?.name ?: "",
                    style = Type.title,
                    color = Tokens.p.text,
                    modifier = Modifier.semantics { heading() },
                )
                AppIcon("keyboard_arrow_down", tint = Tokens.p.accentText)
            }
            // "Prices" when a kept row here has no checked price: S10 for this room only (spec A S4; web S04Room.tsx:110).
            if (items.any { it.confirmed && (it.priceState != "confirmed" || !it.priceChecked) }) {
                QuietButton(text = S("room.prices"), modifier = Modifier.testTag("room-prices"), onClick = { nav.to(Screen.RoomPrices(roomId)) })
            }
        }

        if (refusal != null) {
            ErrorLine(text = refusal!!, modifier = Modifier.padding(horizontal = Tokens.edge))
        }

        // Inline rename box
        if (renaming) {
            CardBox(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Tokens.edge),
                raised = true
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(Tokens.inner)) {
                    HintField(
                        label = S("room.rename"),
                        hint = room?.name ?: "",
                        text = renameText,
                        onValueChange = { renameText = it }
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(Tokens.gap)
                    ) {
                        SandbagButton(
                            text = S("common.save"),
                            modifier = Modifier.weight(1f),
                            onClick = {
                                if (renameText.isNotBlank()) core.renameRoom(roomId, renameText.trim())
                                renaming = false
                            }
                        )
                        SandbagButton(
                            text = S("common.delete"),
                            kind = SandbagKind.Danger,
                            modifier = Modifier.weight(1f),
                            onClick = { askDeleteRoom = true }
                        )
                    }
                    // Room order (spec A 16.A9): Move up and Move down, real buttons, so the keyboard reaches them.
                    val order = ws.orderedRooms.map { it.id }
                    val at = order.indexOf(roomId)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Tokens.gap)) {
                        SandbagButton(text = S("room.move_up"), kind = SandbagKind.Second, enabled = at > 0,
                            modifier = Modifier.weight(1f).testTag("room-move-up"), onClick = { core.moveRoom(roomId, -1) })
                        SandbagButton(text = S("room.move_down"), kind = SandbagKind.Second, enabled = at in 0 until order.size - 1,
                            modifier = Modifier.weight(1f).testTag("room-move-down"), onClick = { core.moveRoom(roomId, 1) })
                    }
                }
            }
        }

        if (askDeleteRoom && room != null) {
            ThemedDialog(
                onDismissRequest = { askDeleteRoom = false },
                title = { Text(S("room.delete_ask", "name" to room.name), style = Type.title) },
                confirmButton = {
                    TextButton(onClick = {
                        askDeleteRoom = false
                        val n = items.size
                        if (core.deleteRoom(roomId) == null) { renaming = false; nav.back() } else refusal = S("room.delete_refused", "n" to n)
                    }) { Text(S("common.delete"), color = Tokens.p.error) }
                },
                dismissButton = { TextButton(onClick = { askDeleteRoom = false }) { Text(S("common.cancel"), color = Tokens.p.text) } },
            )
        }

        askingItem?.let { gone ->
            ThemedDialog(
                onDismissRequest = { askingItem = null },
                title = { Text(S("room.delete_item", "name" to gone.name), style = Type.title) },
                confirmButton = { TextButton(onClick = { core.deleteItem(gone); askingItem = null }) { Text(S("common.delete"), color = Tokens.p.error) } },
                dismissButton = { TextButton(onClick = { askingItem = null }) { Text(S("common.cancel"), color = Tokens.p.text) } },
            )
        }

        // Keep damage selector dialog
        if (keepingItem != null) {
            val keepIds = if (keepingItem == "ALL") items.filter { !it.confirmed }.map { it.id } else listOf(keepingItem!!)
            CardBox(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Tokens.edge),
                raised = true
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(Tokens.inner)) {
                    SectionTitle(text = S("photo.what_happened"))
                    for (state in listOf("damaged", "destroyed", "missing")) {
                        SandbagButton(
                            text = S("damage_state.$state"),
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                saved(keepIds) { core.keep(keepIds, damageState = state) }
                                keepingItem = null
                            }
                        )
                    }
                }
            }
        }

        // Room content: Items list or Empty state
        Column(
            modifier = (if (looseBar) Modifier else Modifier.weight(1f).verticalScroll(rememberScrollState()))
                .padding(horizontal = Tokens.edge)
                .padding(top = Tokens.inner),
            verticalArrangement = Arrangement.spacedBy(Tokens.gap)
        ) {
            // Spec A 3a line 129, as iPhone S04Room.swift:85: the card scrolls with the room, above its rows.
            val gateNow by core.gate.state.collectAsState()
            // Read the saved consent as state, so the card follows the cloud setting while the room is open.
            val privNow by core.privateData.collectAsState()
            ModelMissingCard(
                gate = gateNow,
                cloud = privNow.let { core.online && core.cloudOpen() },
                onType = { nav.to(Screen.ItemDetail("new:$roomId")) },
                onCloud = { nav.to(Screen.LineScreen(roomId)) },
            )
            val unconfirmed = items.filter { !it.confirmed }
            if (unconfirmed.size > 1) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Tokens.gap)
                ) {
                    SandbagButton(
                        text = S("photo.keep_all"),
                        modifier = Modifier.weight(1f),
                        onClick = { keepingItem = "ALL" }
                    )
                    SandbagButton(
                        text = S("photo.drop_all"),
                        kind = SandbagKind.Danger,
                        modifier = Modifier.weight(1f),
                        onClick = { core.drop(unconfirmed.map { it.id }) }
                    )
                }
            }

            if (items.isEmpty()) {
                EmptyStateView(line = S("room.empty"))
            } else {
                val itemRow: @androidx.compose.runtime.Composable (Item) -> Unit = { item ->
                    Column(verticalArrangement = Arrangement.spacedBy(if (item.confirmed) 0.dp else Tokens.gap)) {
                        ItemBox(kept = item.confirmed,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 60.dp)
                                .semantics {
                                    role = Role.Button
                                    contentDescription = "${item.name}, ${priceWords(item)}"
                                }
                                .clickable { nav.to(Screen.ItemDetail(item.id)) }
                        ) {
                            // A FlowRow: on a small phone at the largest text, Delete goes under the item instead of
                            // squeezing the name and price until they break (ScreensTest, 320 dp at 200%).
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalArrangement = Arrangement.spacedBy(Tokens.gap),
                                itemVerticalAlignment = Alignment.CenterVertically
                            ) {
                              Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(end = Tokens.gap)) {
                                Thumb(core = core, photoId = item.photoIds.firstOrNull(), category = item.category)
                                Spacer(modifier = Modifier.width(Tokens.gap))
                                Column {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(text = item.name, style = Type.bodyBold, color = Tokens.p.text)
                                        if (item.qty > 1) {
                                            Text(text = "x${item.qty}", style = Type.small, color = Tokens.p.secondText)
                                        }
                                    }
                                    // A FlowRow: at a large font the source chip goes under the price instead of breaking words.
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(
                                            text = priceWords(item),
                                            style = Type.small,
                                            color = if (item.priceState == "none") Tokens.p.secondText else Tokens.p.text
                                        )
                                        SourceChip(side = item.source)
                                    }
                                }
                              }

                                QuietButton(
                                    text = S("common.delete"),
                                    onClick = { askingItem = item }
                                )
                            }
                        }

                        if (!item.confirmed) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(Tokens.gap)
                            ) {
                                SandbagButton(
                                    text = S("common.keep"),
                                    modifier = Modifier.weight(1f),
                                    // As web: a row that already has a damage state is kept without asking.
                                    onClick = { item.damageState?.let { d -> saved(listOf(item.id)) { core.keep(listOf(item.id), damageState = d) } } ?: run { keepingItem = item.id } }
                                )
                                SandbagButton(
                                    text = S("common.drop"),
                                    kind = SandbagKind.Second,
                                    modifier = Modifier.weight(1f),
                                    onClick = { saved(listOf(item.id)) { core.drop(listOf(item.id)) } }
                                )
                            }
                        }
                        retries[item.id]?.let { again ->
                            SandbagButton(
                                text = S("common.not_saved"),
                                kind = SandbagKind.Danger,
                                modifier = Modifier.fillMaxWidth().testTag("room-retry-${item.id}"),
                                onClick = { saved(listOf(item.id), again) }
                            )
                        }
                    }
                }
                // The model's proposals come first, each its own dashed card; the kept rows are one grouped list.
                val proposals = items.filter { !it.confirmed }
                val keptRows = items.filter { it.confirmed }
                Column(verticalArrangement = Arrangement.spacedBy(Tokens.gap)) { proposals.forEach { itemRow(it) } }
                if (keptRows.isNotEmpty()) ListCard { keptRows.forEachIndexed { index, it -> if (index > 0) HairLine(); itemRow(it) } }
            }
            if (looseBar) AddBar(Modifier.padding(vertical = Tokens.inner))
        }

        if (!looseBar) AddBar(Modifier.padding(Tokens.edge))
    }
}

/** One row's box: a kept row is flat inside the grouped list; a proposal is its own dashed card. */
@androidx.compose.runtime.Composable
private fun ItemBox(kept: Boolean, modifier: Modifier = Modifier, content: @androidx.compose.runtime.Composable () -> Unit) {
    if (kept) {
        Box(modifier = modifier.fillMaxWidth().padding(horizontal = Tokens.edge, vertical = Tokens.inner)) { content() }
    } else {
        Box(
            modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(Tokens.corner)).background(Tokens.p.surface)
                .dashedEdge(Tokens.p.line, Tokens.corner).padding(Tokens.gap),
        ) { content() }
    }
}

@androidx.compose.runtime.Composable
private fun HairLine() {
    Box(Modifier.fillMaxWidth().height(Tokens.hairline).background(Tokens.p.hair))
}
