package com.midknightltd.highwaterlist.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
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

    fun priceWords(item: Item): String = when (item.priceState) {
        "confirmed" -> item.unitPriceMinor?.let { Format.money(it, cur, places) } ?: "No price"
        "estimate" -> {
            val lo = item.estLowMinor
            val hi = item.estHighMinor
            if (lo != null && hi != null) "About ${Format.money((lo + hi) / 2L, cur, places)}" else "No price"
        }
        else -> "No price"
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Tokens.p.background)
    ) {
        // Room Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Tokens.edge, vertical = Tokens.inner)
                .heightIn(min = 52.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Tokens.gap)
            ) {
                Box(
                    modifier = Modifier
                        .size(Tokens.touch)
                        .clip(CircleShape)
                        .semantics { role = Role.Button }
                        .clickable { nav.back() },
                    contentAlignment = Alignment.Center
                ) {
                    Text("<", style = Type.title, color = Tokens.p.text)
                }

                Text(
                    text = room?.name ?: "Room",
                    style = Type.title,
                    color = Tokens.p.text,
                    modifier = Modifier.semantics { heading() }
                )
            }

            // Room actions: Move up, Move down, Rename, Delete
            Row(horizontalArrangement = Arrangement.spacedBy(Tokens.inner)) {
                QuietButton(text = "^", onClick = { core.moveRoom(roomId, -1) })
                QuietButton(text = "v", onClick = { core.moveRoom(roomId, 1) })
                QuietButton(text = "...", onClick = { renaming = !renaming })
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
                        label = "Rename room",
                        hint = room?.name ?: "",
                        text = renameText,
                        onValueChange = { renameText = it }
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(Tokens.gap)
                    ) {
                        SandbagButton(
                            text = "Save",
                            modifier = Modifier.weight(1f),
                            onClick = {
                                if (renameText.isNotBlank()) core.renameRoom(roomId, renameText.trim())
                                renaming = false
                            }
                        )
                        SandbagButton(
                            text = "Delete room",
                            kind = SandbagKind.Danger,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                val err = core.deleteRoom(roomId)
                                if (err == null) {
                                    nav.back()
                                } else {
                                    refusal = err
                                    renaming = false
                                }
                            }
                        )
                    }
                }
            }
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
                    SectionTitle(text = "Damage state for kept items")
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(Tokens.inner)
                    ) {
                        SandbagButton(
                            text = "Damaged",
                            modifier = Modifier.weight(1f),
                            onClick = {
                                core.keep(keepIds, damageState = "damaged")
                                keepingItem = null
                            }
                        )
                        SandbagButton(
                            text = "Destroyed",
                            modifier = Modifier.weight(1f),
                            onClick = {
                                core.keep(keepIds, damageState = "destroyed")
                                keepingItem = null
                            }
                        )
                    }
                }
            }
        }

        // Room content: Items list or Empty state
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Tokens.edge),
            verticalArrangement = Arrangement.spacedBy(Tokens.gap)
        ) {
            val unconfirmed = items.filter { !it.confirmed }
            if (unconfirmed.size > 1) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Tokens.gap)
                ) {
                    SandbagButton(
                        text = "Keep all",
                        modifier = Modifier.weight(1f),
                        onClick = { keepingItem = "ALL" }
                    )
                    SandbagButton(
                        text = "Drop all",
                        kind = SandbagKind.Danger,
                        modifier = Modifier.weight(1f),
                        onClick = { core.drop(unconfirmed.map { it.id }) }
                    )
                }
            }

            if (items.isEmpty()) {
                EmptyStateView(line = "What was in this room?")
            } else {
                items.forEach { item ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        CardBox(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 60.dp)
                                .semantics {
                                    role = Role.Button
                                    contentDescription = "${item.name}, ${priceWords(item)}"
                                }
                                .clickable { nav.to(Screen.ItemDetail(item.id)) }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(text = item.name, style = Type.bodyBold, color = Tokens.p.text)
                                        if (item.qty > 1) {
                                            Text(text = "x${item.qty}", style = Type.small, color = Tokens.p.secondText)
                                        }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(
                                            text = priceWords(item),
                                            style = Type.small,
                                            color = if (item.priceState == "none") Tokens.p.secondText else Tokens.p.text
                                        )
                                        SourceChip(side = item.source)
                                    }
                                }

                                QuietButton(
                                    text = "Delete",
                                    onClick = { core.deleteItem(item) }
                                )
                            }
                        }

                        if (!item.confirmed) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(Tokens.gap)
                            ) {
                                SandbagButton(
                                    text = "Keep",
                                    modifier = Modifier.weight(1f),
                                    onClick = { keepingItem = item.id }
                                )
                                SandbagButton(
                                    text = "Drop",
                                    kind = SandbagKind.Second,
                                    modifier = Modifier.weight(1f),
                                    onClick = { core.drop(listOf(item.id)) }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Add Bar at Bottom (Photo, Type, What else?, By hand)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Tokens.edge),
            verticalArrangement = Arrangement.spacedBy(Tokens.gap)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Tokens.gap)
            ) {
                SandbagButton(
                    text = "Photo",
                    modifier = Modifier.weight(1f),
                    onClick = { nav.to(Screen.PhotoReview(roomId)) }
                )
                SandbagButton(
                    text = "Type",
                    modifier = Modifier.weight(1f),
                    onClick = { nav.to(Screen.LineScreen(roomId)) }
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Tokens.gap)
            ) {
                SandbagButton(
                    text = "What else?",
                    kind = SandbagKind.Second,
                    modifier = Modifier.weight(1f),
                    onClick = { nav.to(Screen.WhatElse(roomId)) }
                )
                SandbagButton(
                    text = "By hand",
                    kind = SandbagKind.Second,
                    modifier = Modifier.weight(1f),
                    onClick = { nav.to(Screen.ItemDetail("new:$roomId")) }
                )
            }
        }
    }
}
