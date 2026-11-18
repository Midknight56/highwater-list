package com.midknightltd.highwaterlist.ui

import com.midknightltd.highwaterlist.logic.Shared
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Words on screen, loaded from shared tables (labels.json, etc.) and UI strings.
 * Supports {name|one|many} template forms and variable expansion.
 */
object S {
    private val labels: JsonObject by lazy {
        Shared.json("tables/labels.json")
    }

    private val screenStrings: Map<String, String> = mapOf(
        // S1 Tour
        "tour_skip" to "Skip",
        "tour_next" to "Next",
        "tour_start" to "Start",
        "tour_card_1_head" to "Storm hit your home?",
        "tour_card_1_line" to "List what you lost, room by room.",
        "tour_card_2_head" to "No signal? Keep listing.",
        "tour_card_2_line_device" to "This phone can read your notes itself.",
        "tour_card_2_line_plain" to "Type items by hand. Save photos as proof.",
        "tour_card_3_head" to "You choose what leaves.",
        "tour_card_3_line" to "Photos stay here unless you send one. Your list is saved to your account.",

        // S2 Setup
        "setup_title" to "Your list",
        "setup_loss_date" to "Date of loss",
        "setup_cause" to "What happened",
        "setup_currency" to "Money",
        "setup_home" to "Home",
        "setup_start" to "Start my list",
        "setup_walkthrough" to "Look at a walkthrough claim",

        // S3 List
        "list_title" to "Highwater List",
        "list_items_empty" to "No items listed yet",
        "list_add_room" to "Add room",
        "list_all_rooms" to "All rooms",
        "list_totals_items" to "{n|item|items}",
        "list_totals_documented" to "Documented",
        "list_totals_estimated" to "Estimated",
        "list_totals_checked" to "Checked",

        // S4 Room
        "room_take_photo" to "Take photo",
        "room_type_row" to "Type row",
        "room_what_else" to "What else?",
        "room_empty" to "No items in this room yet",

        // S5 Photo & S6 Line
        "photo_scan" to "Read photo",
        "line_add" to "Add items",

        // S7 Item
        "item_edit" to "Edit item",
        "item_name" to "Name",
        "item_qty" to "Quantity",
        "item_category" to "Category",
        "item_condition" to "Condition",
        "item_damage" to "Damage",
        "item_price" to "Price",
        "item_delete" to "Delete item",

        // S8 Doubles
        "doubles_title" to "Possible doubles",
        "doubles_merge" to "Merge",
        "doubles_keep_both" to "Keep both",
        "doubles_undo" to "Undo merge",

        // S9 What Else
        "what_else_title" to "What else was in this room?",

        // S10 Prices
        "prices_title" to "Prices to check",
        "prices_accept" to "Accept estimate",
        "prices_type" to "Type my price",

        // S11 Policy & Rules
        "policy_title" to "Policy & Limits",
        "policy_booklet" to "Booklet",
        "policy_page" to "Personal page",
        "policy_cards" to "Sub-limits",
        "policy_deadlines" to "Deadlines",

        // S15 Send & S16 Letter & S18 Offer
        "send_title" to "Send your list",
        "send_letter" to "Proof of loss letter",
        "send_offer" to "Check insurance offer",
        "send_export" to "Export spreadsheet and photos",

        // S19 More
        "more_title" to "More",
        "more_account" to "Account",
        "more_device_model" to "On-device model",
        "more_what_goes_up" to "What goes to the cloud",
        "more_ledger" to "Ledger",
        "more_about" to "About Highwater List",
        "more_delete_all" to "Delete all my data",
    )

    /** The shared words: shared/tables/strings.en.json, the one file all three platforms read. */
    private val shared: JsonObject by lazy { Shared.json("tables/strings.en.json") }

    operator fun invoke(key: String, vararg args: Pair<String, Any?>): String {
        val p = key.split('.')
        val raw = shared[key]?.jsonPrimitive?.content ?: if (p.size == 2 && labels.containsKey(p[0])) {
            labels[p[0]]?.jsonObject?.get(p[1])?.jsonPrimitive?.content ?: key
        } else {
            screenStrings[key] ?: key
        }
        var text = fillForms(raw, args.toMap())
        for ((name, value) in args) {
            text = text.replace("{$name}", value?.toString() ?: "")
        }
        return text
    }

    private val formRegex = Regex("""\{(\w+)\|([^|{}]*)\|([^|{}]*)\}""")

    fun fillForms(text: String, args: Map<String, Any?>): String = formRegex.replace(text) { m ->
        val (name, one, many) = m.destructured
        if (!args.containsKey(name)) m.value
        else if (args[name]?.toString()?.trim()?.toDoubleOrNull() == 1.0) one else many
    }

    fun label(group: String, key: String): String {
        return labels[group]?.jsonObject?.get(key)?.jsonPrimitive?.content ?: key
    }
}

fun counted(n: Int, word: String, plural: String? = null): String {
    return if (n == 1) "$n $word" else "$n ${plural ?: (word + "s")}"
}
