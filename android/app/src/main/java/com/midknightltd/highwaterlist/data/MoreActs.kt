package com.midknightltd.highwaterlist.data

import com.midknightltd.highwaterlist.logic.Shared
import com.midknightltd.hybridkit.base.SignInState
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** S19 account words, as web: "google" when linked, "anonymous" when signed in with no name, else "none". */
fun Core.accountKind(): String = when (val s = env.account.state.value) {
    is SignInState.SignedIn -> if (s.linkedEmail != null) "google" else "anonymous"
    else -> "none"
}

/** Changes made here that the account does not have yet (web pendingCount). */
fun Core.pendingChanges(): Int = workspace.value.unsynced.size

/** S19 Sign out, as web: the account signs out; the list stays on this device. */
suspend fun Core.signOutAccount() {
    env.account.signOut()
    telemetry.log("sign_out_end", mapOf("ok" to "1"))
}

/** S19 "Ask before each text send": every per feature yes is taken back. */
fun Core.askAgain() {
    savePrivate { it.copy(consent = (it.consent ?: Consent(updatedAt = now())).copy(textFeatures = emptyList(), updatedAt = now())) }
}

/** The copy's file name, as web: highwater-list-copy-<today>.json. */
fun Core.copyName(): String = "highwater-list-copy-${today()}.json"

private val CopyJson = Json { prettyPrint = true; prettyPrintIndent = "  "; encodeDefaults = true; explicitNulls = true }

/**
 * S19 "Save a copy" (16.A8), as web exportCopy: a local file with the records and the private fields. Photos stay here.
 * Logs save_copy_end.
 */
fun Core.copyArchive(): ByteArray {
    val ws = workspace.value
    val p = privateData.value
    val c = consent
    val o = buildJsonObject {
        put("format", "highwater-list-copy")
        put("version", 1)
        put("app_version", Shared.json("tables/app.json")["version"]?.jsonPrimitive?.content ?: "0")
        put("made_on", today())
        put("claim", ws.claim?.let { StoreJson.encodeToJsonElement(Claim.serializer(), it) } ?: JsonNull)
        put("rooms", StoreJson.encodeToJsonElement(ListSerializer(Room.serializer()), ws.rooms.values.sortedBy { it.order }))
        put("items", StoreJson.encodeToJsonElement(ListSerializer(Item.serializer()), ws.items.values.toList()))
        put("cards", StoreJson.encodeToJsonElement(ListSerializer(RuleCard.serializer()), ws.ruleCards.values.toList()))
        put("personal", p.page?.let { StoreJson.encodeToJsonElement(PersonalPage.serializer(), it) } ?: JsonNull)
        put("consent", buildJsonObject {
            put("adult", c.adult)
            put("current_country", c.currentCountry?.let { JsonPrimitive(it) } ?: JsonNull)
        })
    }
    telemetry.log("save_copy_end", mapOf("ok" to "1"))
    return CopyJson.encodeToString(kotlinx.serialization.json.JsonObject.serializer(), o).toByteArray()
}

/** Web proofDue: the earliest proof of loss due date of the cards in use, for this loss date. Null when none. */
fun Core.proofDueOn(lossDate: String): String? = cards
    .filter { it.kind == "deadline" && it.inUse && it.deadlineTask == "proof_of_loss" }
    .mapNotNull { c ->
        com.midknightltd.highwaterlist.logic.dueFor(
            com.midknightltd.highwaterlist.logic.DueInput(c.dateMode, com.midknightltd.highwaterlist.logic.startFor(c.countsFrom, c.startDate, lossDate), c.days, c.exactDueDate),
            today(),
        ).due
    }
    .minOrNull()
