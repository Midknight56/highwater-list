package com.midknightltd.highwaterlist.data

import com.google.firebase.ai.annotations.Generable
import com.google.firebase.ai.annotations.Guide
import kotlinx.serialization.Serializable

// The answer shapes the models fill. Each matches its file in shared/schemas/ai; the answer is checked against that
// file (bounds included) before it is used.

@Serializable
@Generable(description = "One item seen in the photo")
data class PhotoItemAnswer(
    @Guide(description = "A short plain item name")
    val name: String,
    @Guide(description = "How many of the item are seen")
    val qty: Int,
    @Guide(description = "The category", enumValues = ["electronics", "appliances", "furniture", "kitchenware", "clothing_shoes", "bedding_linens", "tools_garden", "sports_outdoor", "toys_games", "books_media_software", "jewelry_watches", "art_antiques", "cash_papers", "food_pantry", "other"])
    val cat: String,
) {
    companion object
}

@Serializable
@Generable(description = "The items seen in one photo")
data class PhotoAnswer(val items: List<PhotoItemAnswer>) {
    companion object
}

@Serializable
@Generable(description = "One row made from the typed line")
data class LineItemAnswer(
    @Guide(description = "A short plain item name, with the size or type if the line gives it")
    val name: String,
    @Guide(description = "The count in the line, or 1 if it gives none")
    val qty: Int,
    @Guide(description = "The category", enumValues = ["electronics", "appliances", "furniture", "kitchenware", "clothing_shoes", "bedding_linens", "tools_garden", "sports_outdoor", "toys_games", "books_media_software", "jewelry_watches", "art_antiques", "cash_papers", "food_pantry", "other"])
    val cat: String,
    @Guide(description = "The age in whole years if the line gives it")
    val age_years: Int? = null,
    @Guide(description = "The room if the line names one")
    val room: String? = null,
) {
    companion object
}

@Serializable
@Generable(description = "The rows made from one typed line")
data class LineAnswer(val items: List<LineItemAnswer>) {
    companion object
}

@Serializable
@Generable(description = "Things often owned in this kind of room")
data class RoomAnswer(
    @Guide(description = "Short plain item names")
    val suggestions: List<String>,
) {
    companion object
}

@Serializable
@Generable(description = "A replacement price range for one numbered row")
data class PriceItemAnswer(
    @Guide(description = "The row number that was sent")
    val n: Int,
    @Guide(description = "The low end in whole currency units")
    val low: Int? = null,
    @Guide(description = "The high end in whole currency units")
    val high: Int? = null,
) {
    companion object
}

@Serializable
@Generable(description = "Price ranges for the numbered rows")
data class PriceAnswer(val estimates: List<PriceItemAnswer>) {
    companion object
}

@Serializable
@Generable(description = "The fields read from the policy page")
data class PageReadAnswer(
    val insured_name: String? = null,
    val address: String? = null,
    val policy_number: String? = null,
    val contents_limit_text: String? = null,
    val deductible_text: String? = null,
    val period_start: String? = null,
    val period_end: String? = null,
) {
    companion object
}

@Serializable
@Generable(description = "One rule found in the policy booklet")
data class CardAnswer(
    @Guide(description = "The kind of rule", enumValues = ["sub_limit", "deadline", "deductible", "valuation", "duty"])
    val kind: String,
    @Guide(description = "A short title")
    val title: String,
    @Guide(description = "The exact words from the booklet")
    val quote: String,
    @Guide(description = "The page number")
    val page: Int,
    @Guide(description = "The amount as the booklet writes it")
    val amount_text: String? = null,
    @Guide(description = "The time limit as the booklet writes it")
    val timing_text: String? = null,
) {
    companion object
}

@Serializable
@Generable(description = "The rules found in the policy booklet")
data class BookletAnswer(
    val cards: List<CardAnswer>,
    @Guide(description = "True if the booklet may hold more rules than were returned")
    val more_possible: Boolean,
) {
    companion object
}
