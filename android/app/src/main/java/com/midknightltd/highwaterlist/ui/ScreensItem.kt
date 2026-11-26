package com.midknightltd.highwaterlist.ui

import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Arrangement
import com.midknightltd.highwaterlist.data.addPhoto
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.midknightltd.highwaterlist.logic.LINE_MAX
import com.midknightltd.highwaterlist.logic.parseMoney
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.midknightltd.highwaterlist.data.Core
import com.midknightltd.highwaterlist.data.Item
import com.midknightltd.highwaterlist.data.deleteItem
import com.midknightltd.highwaterlist.data.itemErrors
import com.midknightltd.highwaterlist.data.makeItem
import com.midknightltd.highwaterlist.data.saveItem
import com.midknightltd.highwaterlist.data.saveItemLogged
import com.midknightltd.highwaterlist.data.writeNote
import com.midknightltd.highwaterlist.data.Why
import com.midknightltd.hybridkit.core.Side
import com.midknightltd.hybridkit.gate.GateState
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import com.midknightltd.highwaterlist.data.Money
import com.midknightltd.highwaterlist.data.money
import com.midknightltd.highwaterlist.logic.mid
import androidx.compose.material3.TextButton

/**
 * S7 Item: see and fix one item.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ItemScreen(
    core: Core,
    itemId: String,
    nav: NavState,
    modifier: Modifier = Modifier
) {
    val ws by core.workspace.collectAsState()
    val gate by core.gate.state.collectAsState()
    val noteField = remember { FocusRequester() }
    val isNew = itemId.startsWith("new:")
    val targetRoomId = if (isNew) itemId.removePrefix("new:") else null

    val item = remember {
        if (isNew) {
            core.makeItem(targetRoomId ?: ws.orderedRooms.firstOrNull()?.id ?: "", "")
        } else {
            ws.item(itemId) ?: core.makeItem("", "")
        }
    }

    var name by remember { mutableStateOf(item.name) }
    var brandModel by remember { mutableStateOf(item.brandModel) }
    var qty by remember { mutableStateOf(item.qty) }
    var selectedRoomId by remember { mutableStateOf(item.roomId) }
    var category by remember { mutableStateOf(item.category) }
    var ageText by remember { mutableStateOf(item.ageYears?.toString() ?: "") }
    var condition by remember { mutableStateOf<String?>(item.condition) }
    var damageState by remember { mutableStateOf<String?>(item.damageState ?: "damaged") }
    var statePicked by remember { mutableStateOf(false) }
    var damageNote by remember { mutableStateOf(item.damageNote) }
    var noteWords by remember { mutableStateOf("") }
    var noteSide by remember { mutableStateOf<Side?>(null) }
    var noteRead by remember { mutableStateOf(true) }
    var noting by remember { mutableStateOf(false) }
    var noteTimedOut by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var readJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val startPrice = remember { item.unitPriceMinor?.let { Money.plainAmount(it, ws.claim?.currencyPlaces ?: 2) } ?: "" }
    val startPaid = remember { item.insurerPaidMinor?.let { Money.plainAmount(it, ws.claim?.currencyPlaces ?: 2) } ?: "" }
    var priceText by remember { mutableStateOf(startPrice) }
    var insurerPaidText by remember { mutableStateOf(startPaid) }
    // S7 as web S07Item.tsx: "Use {amount}" takes the middle of the estimate; only a typed price or
    // "I checked this price" makes the price checked (spec A S7, Rev: E24, A5).
    var usedEstimate by remember { mutableStateOf<Long?>(null) }
    var checked by remember { mutableStateOf(item.priceChecked) }
    var leaving by remember { mutableStateOf(false) }
    var askingDelete by remember { mutableStateOf(false) }
    var errors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var photoIds by remember { mutableStateOf(item.photoIds) }
    val photoActions = rememberPhotoActions { p ->
        if (p == null) return@rememberPhotoActions
        val rec = core.addPhoto(p.jpeg, selectedRoomId, "image/jpeg", p.bitmap.width, p.bitmap.height)
        if (photoIds.size < 12) photoIds = photoIds + rec.id
    }

    fun writeNote() {
        if (noting || noteWords.isBlank()) return
        noteTimedOut = false
        noting = true
        readJob = scope.launch {
            val state = if (statePicked) damageState else item.damageState
            val out = core.writeNote(item.copy(name = name.ifBlank { "item" }, damageState = state), noteWords.trim())
            damageNote = out.text
            noteSide = out.side
            noteRead = out.side == null
            noteTimedOut = out.why == Why.DEVICE_TIMEOUT
            noting = false
        }
    }

    val priceTyped = priceText != startPrice
    val dirty = name != item.name || brandModel != item.brandModel || qty != item.qty || selectedRoomId != item.roomId ||
        category != item.category || ageText != (item.ageYears?.toString() ?: "") || condition != item.condition ||
        damageState != (item.damageState ?: "damaged") || damageNote != item.damageNote || priceTyped ||
        insurerPaidText != startPaid || photoIds != item.photoIds || usedEstimate != null || checked != item.priceChecked

    // Back with unsaved changes asks Save, Discard or Keep editing (spec A S7, 16.A9); with none it just goes back.
    fun leave() { if (dirty) leaving = true else nav.back() }
    androidx.activity.compose.BackHandler(enabled = dirty && !leaving) { leaving = true }

    fun onSave() {
        val updated = item.copy(
            name = name.trim(),
            brandModel = brandModel.trim(),
            qty = qty,
            roomId = selectedRoomId,
            category = category,
            ageYears = ageText.toIntOrNull(),
            condition = condition,
            damageState = damageState,
            damageNote = damageNote.trim(),
            photoIds = photoIds,
            confirmed = true
        )
        // The field checks run in core; the words come from the shared table, as web S07's error lines.
        val ageBad = ageText.isNotEmpty() && (!ageText.all { it.isDigit() } || (ageText.toIntOrNull() ?: 100) > 99)
        val errs = core.itemErrors(updated, priceText).mapValues { (field, said) ->
            when (field) {
                "name" -> S("item.name_error")
                "qty" -> S("item.qty_error")
                "age" -> S("item.age_error")
                "state" -> S("item.state_error")
                "price" -> if (parseMoney(priceText, ws.claim?.currencyPlaces ?: 2).reason == "cap") S("item.price_cap") else S("item.price_error")
                else -> said
            }
        } + (if (ageBad) mapOf("age" to S("item.age_error")) else emptyMap()) +
            (if (insurerPaidText.isNotBlank() && !parseMoney(insurerPaidText, ws.claim?.currencyPlaces ?: 2, LINE_MAX).ok) mapOf("paid" to S("item.price_error")) else emptyMap()) +
            (if (!noteRead) mapOf("note" to S("item.read_note")) else emptyMap())
        if (errs.isNotEmpty()) {
            errors = errs
            return
        }
        val places = ws.claim?.currencyPlaces ?: 2
        val parsedPrice = Money.parse(priceText, places)
        val parsedPaid = if (insurerPaidText.isNotBlank()) Money.parse(insurerPaidText, places) else null

        val typedOk = priceTyped && parsedPrice != null && parsedPrice.ok
        val used = usedEstimate
        val withPrices = updated.copy(
            priceState = if (typedOk || used != null) "confirmed" else item.priceState,
            unitPriceMinor = if (typedOk) parsedPrice!!.minor else used ?: item.unitPriceMinor,
            priceOrigin = if (typedOk) "typed" else item.priceOrigin,
            priceChecked = if (typedOk) true else checked,
            insurerPaidMinor = if (parsedPaid != null && parsedPaid.ok) parsedPaid.minor else item.insurerPaidMinor
        )

        if (core.saveItemLogged(withPrices, isNew)) core.telemetry.log("item_edit", mapOf("made_by" to if (isNew) "manual" else withPrices.madeBy))
        nav.back()
    }

    ScreenFrame(
        title = if (isNew) S("item.new") else S("item.title"),
        modifier = modifier,
        onClose = { leave() },
        closeLabel = S("common.back"),
        // The next step, Save (and Delete), is pinned at the bottom; the tab bar steps aside.
        bottom = {
            Column(verticalArrangement = Arrangement.spacedBy(Tokens.gap)) {
                SandbagButton(
                    text = S("common.save"),
                    modifier = Modifier.testTag("item-save"),
                    onClick = { onSave() }
                )
                if (!isNew) {
                    SandbagButton(
                        text = S("common.delete"),
                        kind = SandbagKind.Danger,
                        onClick = { askingDelete = true }
                    )
                }
            }
        },
    ) {
        if (!item.confirmed && item.madeBy == "photo") SourceChip(side = item.source)
        HintField(
            label = S("item.name"),
            hint = "",
            text = name,
            onValueChange = {
                name = it
                errors = errors - "name"
            },
            error = errors["name"]
        )

        HintField(
            label = S("item.brand"),
            hint = "",
            text = brandModel,
            onValueChange = { brandModel = it }
        )

        // Quantity and Room share a row (the board); at a large text size, or on a narrow screen, the Room list goes
        // under the stepper. The Room box asks for room in dp that grows with the text size, so the row wraps in time.
        val fontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Tokens.gap),
            verticalArrangement = Arrangement.spacedBy(Tokens.gap),
        ) {
            Column(modifier = Modifier.testTag("item-qty")) {
                Text(text = S("item.qty"), style = Type.smallBold, color = Tokens.p.secondText)
                Spacer(Modifier.height(6.dp))
                QtyStepper(qty = qty, onChange = { qty = it })
                if (errors.containsKey("qty")) {
                    ErrorLine(text = errors["qty"]!!)
                }
            }
            DropdownRow(
                label = S("item.room"),
                options = ws.orderedRooms.map { it.id to it.name },
                selected = selectedRoomId,
                onSelect = { selectedRoomId = it },
                modifier = Modifier.weight(1f).widthIn(min = 176.dp * maxOf(1f, fontScale)).testTag("item-room"),
            )
        }

        // Category selection
        DropdownRow(
            modifier = Modifier.fillMaxWidth(),
            label = S("item.category"),
            options = listOf(
                "furniture" to S("category.furniture"),
                "electronics" to S("category.electronics"),
                "appliances" to S("category.appliances"),
                "kitchenware" to S("category.kitchenware"),
                "clothing_shoes" to S("category.clothing_shoes"),
                "other" to S("category.other")
            ),
            selected = category,
            onSelect = { category = it }
        )

        HintField(
            label = S("item.age"),
            hint = "",
            text = ageText,
            onValueChange = { ageText = it; errors = errors - "age" },
            error = errors["age"]
        )

        ChoiceRow(
            label = S("item.condition"),
            options = listOf(
                "new" to S("condition.new"),
                "good" to S("condition.good"),
                "worn" to S("condition.worn")
            ),
            selection = condition,
            onSelect = { condition = it }
        )

        ChoiceRow(
            label = S("item.state"),
            options = listOf(
                "destroyed" to S("damage_state.destroyed"),
                "damaged" to S("damage_state.damaged"),
                "missing" to S("damage_state.missing")
            ),
            selection = damageState,
            onSelect = { damageState = it; statePicked = true }
        )

        val low = item.estLowMinor
        val high = item.estHighMinor
        if (item.priceState == "estimate" && low != null && high != null && usedEstimate == null && !priceTyped) {
            CardBox(modifier = Modifier.fillMaxWidth().testTag("item-estimate")) {
                Column(verticalArrangement = Arrangement.spacedBy(Tokens.inner)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(Tokens.gap), verticalAlignment = Alignment.CenterVertically) {
                        Text(text = S("item.suggested", "low" to core.money(low), "high" to core.money(high)), style = Type.body, color = Tokens.p.text, modifier = Modifier.weight(1f))
                        SourceChip(side = if (item.priceOrigin == "cloud_estimate") "cloud" else "device")
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(Tokens.gap)) {
                        SandbagButton(text = S("item.use", "amount" to core.money(mid(low, high))), kind = SandbagKind.Second,
                            onClick = { usedEstimate = mid(low, high); checked = false })
                        QuietButton(text = S("item.type_own"), onClick = { priceText = ""; errors = errors - "price" })
                    }
                }
            }
        }
        val accepted = usedEstimate ?: item.unitPriceMinor.takeIf { item.priceState == "confirmed" && item.priceOrigin != "typed" }
        if (accepted != null && !priceTyped) {
            CardBox(modifier = Modifier.fillMaxWidth().testTag("item-accepted")) {
                Column(verticalArrangement = Arrangement.spacedBy(Tokens.inner)) {
                    Text(text = "${S("item.accepted")}: ${core.money(accepted)}", style = Type.body, color = Tokens.p.text)
                    if (!checked) SandbagButton(text = S("item.i_checked"), kind = SandbagKind.Second, onClick = { checked = true })
                    else Text(text = S("item.i_checked"), style = Type.small, color = Tokens.p.secondText)
                }
            }
        }

        HintField(
            label = S("item.price"),
            hint = "0.00",
            text = priceText,
            onValueChange = {
                priceText = it
                errors = errors - "price"
            },
            error = errors["price"]
        )
        val unitTyped = Money.parse(priceText, ws.claim?.currencyPlaces ?: 2)?.takeIf { it.ok }?.minor
        val unit = if (priceTyped || priceText.isNotBlank()) unitTyped else accepted
        if (unit != null) {
            Text(text = S("item.line_total", "amount" to core.money(unit * qty)), style = Type.small, color = Tokens.p.secondText)
        }

        HintField(
            label = S("item.note"),
            hint = S("item.note_words"),
            text = damageNote,
            onValueChange = { if (it.length <= 400) { damageNote = it; noteRead = true; noteSide = null } },
            error = errors["note"],
            modifier = Modifier.testTag("damage-note").focusRequester(noteField),
        )
        if (noteTimedOut) Text(S("err.device_timeout"), style = AppType.small, color = AppTheme.pal.error)
        noteSide?.let { side ->
            Row(horizontalArrangement = Arrangement.spacedBy(Tokens.gap), verticalAlignment = Alignment.CenterVertically) {
                SourceChip(side = if (side == Side.CLOUD) "cloud" else "device")
                if (!noteRead) SandbagButton(text = S("page.looks_right"), kind = SandbagKind.Second, onClick = { noteRead = true; errors = errors - "note" })
            }
        }
        HintField(
            label = S("item.note_words"),
            hint = S("item.note_words"),
            text = noteWords,
            onValueChange = { if (it.length <= 200) noteWords = it },
            modifier = Modifier.testTag("note-words"),
        )
        if (noting) {
            ReadingMark(word = S("common.writing"), onStop = { readJob?.cancel(); noting = false })
        } else if (gate is GateState.Ready) {
            SandbagButton(
                text = S("item.write_it"),
                kind = SandbagKind.Second,
                modifier = Modifier.testTag("note-write"),
                enabled = noteWords.isNotBlank(),
                onClick = { writeNote() }
            )
        }
        // The form opened to type a new item by hand says nothing about the model until there are words to write from.
        if (!isNew || noteWords.isNotBlank()) {
            ReadModelCard(core, onType = { noteField.requestFocus() }, onCloud = { writeNote() }, cloudEnabled = noteWords.isNotBlank() && !noting)
        }

        Text(text = S("item.photos"), style = Type.small, color = Tokens.p.secondText)
        FlowRow(
            modifier = Modifier.fillMaxWidth().testTag("item-photos"),
            horizontalArrangement = Arrangement.spacedBy(Tokens.gap),
            verticalArrangement = Arrangement.spacedBy(Tokens.gap),
        ) {
            photoIds.forEach { p ->
                Column(verticalArrangement = Arrangement.spacedBy(Tokens.inner)) {
                    Box(
                        modifier = Modifier
                            .semantics { role = Role.Button; contentDescription = S("viewer.title") }
                            .clickable { nav.to(Screen.PhotoScreen(p)) }
                            .testTag("item-photo-$p")
                    ) { Thumb(core = core, photoId = p, category = category, big = true) }
                    QuietButton(text = S("viewer.unlink"), onClick = { photoIds = photoIds - p })
                }
            }
            if (photoIds.size < 12) {
                QuietButton(text = S("item.add_photo"), modifier = Modifier.testTag("item-add-photo"), onClick = { photoActions.pick() })
            }
        }

        HintField(
            label = S("item.paid"),
            hint = "",
            text = insurerPaidText,
            onValueChange = { insurerPaidText = it; errors = errors - "paid" },
            error = errors["paid"]
        )

        if (errors.isNotEmpty()) {
            ErrorLine(text = S("item.fix_fields"))
        }

        if (askingDelete) {
            ThemedDialog(
                modifier = Modifier.testTag("item-delete-ask"),
                onDismissRequest = { askingDelete = false },
                title = { Text(S("room.delete_item", "name" to item.name), style = Type.title) },
                confirmButton = { TextButton(onClick = { askingDelete = false; core.deleteItem(item); nav.back() }) { Text(S("common.delete"), color = Tokens.p.error) } },
                dismissButton = { TextButton(onClick = { askingDelete = false }) { Text(S("common.cancel"), color = Tokens.p.text) } },
            )
        }
        if (leaving) {
            ThemedDialog(
                modifier = Modifier.testTag("item-unsaved"),
                onDismissRequest = { leaving = false },
                title = { Text(S("item.unsaved"), style = Type.title) },
                confirmButton = {
                    Column(horizontalAlignment = Alignment.End) {
                        TextButton(onClick = { leaving = false; onSave() }) { Text(S("common.save"), color = Tokens.p.text) }
                        TextButton(onClick = { leaving = false; nav.back() }) { Text(S("common.discard"), color = Tokens.p.text) }
                        TextButton(onClick = { leaving = false }) { Text(S("common.keep_editing"), color = Tokens.p.text) }
                    }
                },
            )
        }
    }
}
