package com.midknightltd.highwaterlist.ui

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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.midknightltd.highwaterlist.data.Core
import com.midknightltd.highwaterlist.data.Item
import com.midknightltd.highwaterlist.data.deleteItem
import com.midknightltd.highwaterlist.data.itemErrors
import com.midknightltd.highwaterlist.data.makeItem
import com.midknightltd.highwaterlist.data.saveItem
import com.midknightltd.highwaterlist.data.writeNote
import com.midknightltd.hybridkit.core.Side
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import com.midknightltd.highwaterlist.data.Money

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
    var damageNote by remember { mutableStateOf(item.damageNote) }
    var noteWords by remember { mutableStateOf("") }
    var noteSide by remember { mutableStateOf<Side?>(null) }
    var noteRead by remember { mutableStateOf(true) }
    var noting by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var priceText by remember {
        mutableStateOf(item.unitPriceMinor?.let { Money.plainAmount(it, ws.claim?.currencyPlaces ?: 2) } ?: "")
    }
    var insurerPaidText by remember {
        mutableStateOf(item.insurerPaidMinor?.let { Money.plainAmount(it, ws.claim?.currencyPlaces ?: 2) } ?: "")
    }
    var errors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var photoIds by remember { mutableStateOf(item.photoIds) }
    val photoActions = rememberPhotoActions { p ->
        if (p == null) return@rememberPhotoActions
        val rec = core.addPhoto(p.jpeg, selectedRoomId, "image/jpeg", p.bitmap.width, p.bitmap.height)
        if (photoIds.size < 12) photoIds = photoIds + rec.id
    }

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

        val withPrices = updated.copy(
            priceState = if (parsedPrice != null && parsedPrice.ok) "confirmed" else item.priceState,
            unitPriceMinor = if (parsedPrice != null && parsedPrice.ok) parsedPrice.minor else item.unitPriceMinor,
            priceOrigin = if (parsedPrice != null && parsedPrice.ok) "typed" else item.priceOrigin,
            priceChecked = if (parsedPrice != null && parsedPrice.ok) true else item.priceChecked,
            insurerPaidMinor = if (parsedPaid != null && parsedPaid.ok) parsedPaid.minor else item.insurerPaidMinor
        )

        if (core.saveItem(withPrices)) core.telemetry.log("item_edit", mapOf("made_by" to if (isNew) "manual" else withPrices.madeBy))
        nav.back()
    }

    ScreenFrame(
        title = if (isNew) S("item.new") else S("item.title"),
        modifier = modifier,
        onClose = { nav.back() },
        closeLabel = S("common.back")
    ) {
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

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Tokens.gap)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = S("item.qty"), style = Type.smallBold, color = Tokens.p.secondText)
                QtyStepper(qty = qty, onChange = { qty = it })
                if (errors.containsKey("qty")) {
                    ErrorLine(text = errors["qty"]!!)
                }
            }
        }

        // Category selection
        ChoiceRow(
            label = S("item.category"),
            options = listOf(
                "furniture" to S("category.furniture"),
                "electronics" to S("category.electronics"),
                "appliances" to S("category.appliances"),
                "kitchenware" to S("category.kitchenware"),
                "clothing_shoes" to S("category.clothing_shoes"),
                "other" to S("category.other")
            ),
            selection = category,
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
            onSelect = { damageState = it }
        )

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

        HintField(
            label = S("item.note"),
            hint = S("item.note_words"),
            text = damageNote,
            onValueChange = { if (it.length <= 400) { damageNote = it; noteRead = true; noteSide = null } },
            error = errors["note"]
        )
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
            ReadingMark(word = S("common.writing"))
        } else {
            SandbagButton(
                text = S("item.write_it"),
                kind = SandbagKind.Second,
                modifier = Modifier.testTag("note-write"),
                enabled = noteWords.isNotBlank(),
                onClick = {
                    noting = true
                    scope.launch {
                        val out = core.writeNote(item.copy(name = name.ifBlank { "item" }, damageState = damageState), noteWords.trim())
                        damageNote = out.text
                        noteSide = out.side
                        noteRead = out.side == null
                        noting = false
                    }
                }
            )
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

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = Tokens.gap),
            verticalArrangement = Arrangement.spacedBy(Tokens.gap)
        ) {
            SandbagButton(
                text = S("common.save"),
                modifier = Modifier.testTag("item-save"),
                onClick = { onSave() }
            )

            if (!isNew) {
                SandbagButton(
                    text = S("common.delete"),
                    kind = SandbagKind.Danger,
                    onClick = {
                        core.deleteItem(item)
                        nav.back()
                    }
                )
            }
        }
    }
}
