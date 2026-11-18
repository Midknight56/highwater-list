package com.midknightltd.highwaterlist.data

import com.midknightltd.highwaterlist.logic.DoubleRow
import com.midknightltd.highwaterlist.logic.OfferItem
import com.midknightltd.highwaterlist.logic.PersonalValues
import com.midknightltd.highwaterlist.logic.PricedRow
import com.midknightltd.highwaterlist.logic.ReadyItem
import com.midknightltd.highwaterlist.logic.SimpleDoubleRow
import com.midknightltd.highwaterlist.logic.SimpleOfferItem
import com.midknightltd.highwaterlist.logic.SimplePricedRow
import com.midknightltd.highwaterlist.logic.SimpleReadyItem
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class Claim(
    @SerialName("schema_version") val schemaVersion: Int = 1,
    val id: String,
    @SerialName("loss_date") val lossDate: String,
    val cause: String = "hurricane",
    val currency: String = "USD",
    @SerialName("currency_places") val currencyPlaces: Int = 2,
    @SerialName("home_kind") val homeKind: String = "house",
    val country: String? = null,
    val revision: Int = 1,
    @SerialName("created_at") val createdAt: String,
    @SerialName("updated_at") val updatedAt: String,
)

@Serializable
data class Room(
    @SerialName("schema_version") val schemaVersion: Int = 1,
    val id: String,
    val name: String,
    val kind: String = "other",
    val order: Int = 0,
    val revision: Int = 1,
    @SerialName("created_at") val createdAt: String,
    @SerialName("updated_at") val updatedAt: String,
)

@Serializable
data class Item(
    @SerialName("schema_version") val schemaVersion: Int = 1,
    val id: String,
    @SerialName("room_id") val roomId: String,
    val name: String,
    @SerialName("brand_model") val brandModel: String = "",
    val qty: Long = 1L,
    val category: String = "other",
    @SerialName("age_years") val ageYears: Int? = null,
    val condition: String? = null,
    @SerialName("damage_state") val damageState: String? = null,
    @SerialName("damage_note") val damageNote: String = "",
    @SerialName("unit_price_minor") val unitPriceMinor: Long? = null,
    @SerialName("price_state") val priceState: String = "none",
    @SerialName("est_low_minor") val estLowMinor: Long? = null,
    @SerialName("est_high_minor") val estHighMinor: Long? = null,
    @SerialName("price_origin") val priceOrigin: String = "none",
    @SerialName("price_checked") val priceChecked: Boolean = false,
    val source: String = "typed",
    @SerialName("made_by") val madeBy: String = "manual",
    val confirmed: Boolean = true,
    @SerialName("photo_ids") val photoIds: List<String> = emptyList(),
    @SerialName("not_double_of") val notDoubleOf: List<String> = emptyList(),
    @SerialName("insurer_paid_minor") val insurerPaidMinor: Long? = null,
    @SerialName("original_words") val originalWords: String = "",
    val revision: Int = 1,
    @SerialName("created_at") val createdAt: String,
    @SerialName("updated_at") val updatedAt: String,
) {
    val lineTotalMinor: Long?
        get() = unitPriceMinor?.let { it * qty }

    fun toPricedRow(): PricedRow = SimplePricedRow(
        qty = qty,
        confirmed = confirmed,
        price_state = priceState,
        unit_price_minor = unitPriceMinor,
        est_low_minor = estLowMinor,
        est_high_minor = estHighMinor,
        price_checked = priceChecked,
    )

    fun toDoubleRow(): DoubleRow = SimpleDoubleRow(
        id = id,
        room_id = roomId,
        name = name,
        confirmed = confirmed,
        not_double_of = notDoubleOf,
        photo_ids = photoIds,
        made_by = madeBy,
    )

    fun toReadyItem(): ReadyItem = SimpleReadyItem(
        confirmed = confirmed,
        price_state = priceState,
        price_checked = priceChecked,
        age_years = ageYears,
        condition = condition,
        photo_ids = photoIds,
    )

    fun toOfferItem(): OfferItem = SimpleOfferItem(
        id = id,
        qty = qty,
        confirmed = confirmed,
        price_state = priceState,
        unit_price_minor = unitPriceMinor,
        insurer_paid_minor = insurerPaidMinor,
        category = category,
    )
}

@Serializable
data class RuleCard(
    @SerialName("schema_version") val schemaVersion: Int = 1,
    val id: String,
    val kind: String = "sub_limit",
    val title: String,
    val quote: String? = null,
    val page: Int? = null,
    @SerialName("end_page") val endPage: Int? = null,
    val origin: String = "typed",
    @SerialName("source_id") val sourceId: String? = null,
    @SerialName("source_sha256") val sourceSha256: String? = null,
    @SerialName("quote_sha256") val quoteSha256: String? = null,
    @SerialName("amount_text") val amountText: String? = null,
    @SerialName("timing_text") val timingText: String? = null,
    @SerialName("amount_minor") val amountMinor: Long? = null,
    val scope: String = "quote_only",
    @SerialName("item_ids") val itemIds: List<String> = emptyList(),
    @SerialName("scope_confirmed") val scopeConfirmed: Boolean = false,
    @SerialName("deadline_task") val deadlineTask: String? = null,
    @SerialName("date_mode") val dateMode: String? = null,
    val days: Long? = null,
    @SerialName("counts_from") val countsFrom: String? = null,
    @SerialName("start_date") val startDate: String? = null,
    @SerialName("exact_due_date") val exactDueDate: String? = null,
    @SerialName("in_use") val inUse: Boolean = false,
    val edited: Boolean = false,
    val model: String? = null,
    val revision: Int = 1,
    @SerialName("created_at") val createdAt: String,
    @SerialName("updated_at") val updatedAt: String,
)

@Serializable
data class PhotoRec(
    @SerialName("schema_version") val schemaVersion: Int = 1,
    val id: String,
    @SerialName("room_id") val roomId: String,
    @SerialName("original_file") val originalFile: String,
    @SerialName("original_mime") val originalMime: String = "image/jpeg",
    @SerialName("original_bytes") val originalBytes: Long,
    @SerialName("original_sha256") val originalSha256: String,
    val file: String,
    @SerialName("thumb_file") val thumbFile: String,
    val width: Int,
    val height: Int,
    @SerialName("taken_at") val takenAt: String,
    @SerialName("shared_crop") val sharedCrop: Boolean = false,
)

typealias Photo = PhotoRec

@Serializable
data class PolicySource(
    @SerialName("schema_version") val schemaVersion: Int = 1,
    val id: String,
    @SerialName("source_sha256") val sourceSha256: String,
    val file: String,
    @SerialName("original_pages") val originalPages: Int,
    @SerialName("sent_pages") val sentPages: List<Int> = emptyList(),
    @SerialName("excluded_pages") val excludedPages: List<Int> = emptyList(),
    val status: String = "pending",
    val error: String? = null,
    @SerialName("parts_total") val partsTotal: Int = 0,
    @SerialName("parts_read") val partsRead: Int = 0,
    @SerialName("rules_found") val rulesFound: Int = 0,
    @SerialName("rules_dropped") val rulesDropped: Int = 0,
)

@Serializable
data class PersonalPage(
    @SerialName("schema_version") val schemaVersion: Int = 1,
    @SerialName("insured_name") val insuredName: String = "",
    val address: String = "",
    @SerialName("policy_number") val policyNumber: String = "",
    @SerialName("claim_number") val claimNumber: String = "",
    @SerialName("contents_limit_minor") val contentsLimitMinor: Long? = null,
    @SerialName("deductible_minor") val deductibleMinor: Long? = null,
    @SerialName("period_start") val periodStart: String? = null,
    @SerialName("period_end") val periodEnd: String? = null,
    @SerialName("updated_at") val updatedAt: String,
) {
    val values: PersonalValues
        get() = PersonalValues(
            insured_name = insuredName.ifBlank { null },
            address = address.ifBlank { null },
            policy_number = policyNumber.ifBlank { null },
            claim_number = claimNumber.ifBlank { null },
        )
}

@Serializable
data class LetterRec(
    @SerialName("schema_version") val schemaVersion: Int = 1,
    val body: String,
    val asks: List<String> = emptyList(),
    val origin: String = "builtin",
    val model: String? = null,
    val edited: Boolean = false,
    @SerialName("updated_at") val updatedAt: String,
)

@Serializable
data class Prefs(
    @SerialName("schema_version") val schemaVersion: Int = 1,
    @SerialName("device_id") val deviceId: String,
    @SerialName("tour_done") val tourDone: Boolean = false,
    @SerialName("last_room_id") val lastRoomId: String? = null,
    @SerialName("shown_prompts") val shownPrompts: Map<String, List<String>> = emptyMap(),
    val paper: String? = null,
    @SerialName("export_names") val exportNames: List<String> = emptyList(),
    @SerialName("private_device") val privateDevice: String = "unknown",
)

@Serializable
data class FileGrant(
    @SerialName("work_id") val workId: String,
    @SerialName("payload_sha256") val payloadSha256: String,
    @SerialName("prompt_version") val promptVersion: Int,
    @SerialName("granted_at") val grantedAt: String,
)

@Serializable
data class Consent(
    @SerialName("schema_version") val schemaVersion: Int = 1,
    @SerialName("owner_key") val ownerKey: String = "device",
    @SerialName("sync_on") val syncOn: Boolean = false,
    @SerialName("cloud_help_on") val cloudHelpOn: Boolean = false,
    val adult: String = "unknown",
    @SerialName("current_country") val currentCountry: String? = null,
    @SerialName("text_features") val textFeatures: List<String> = emptyList(),
    @SerialName("file_grants") val fileGrants: List<FileGrant> = emptyList(),
    @SerialName("updated_at") val updatedAt: String = "",
)

@Serializable
data class PayloadLogRec(
    val id: String,
    val feature: String,
    @SerialName("model_name") val modelName: String,
    val bytes: Long,
    val direction: String = "up",
    val at: String,
)
