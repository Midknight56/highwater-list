import FoundationModels

/// The answer shapes the device model is guided by. The shared JSON Schemas in `shared/schemas/ai/` are the
/// truth the web and Android check; `SchemaParity` compares these types with them (test T09). Property names are the
/// JSON keys, so `age_years` is written the way the schema writes it. Types that can reach the cloud carry no limits
/// (no ranges, no most counts): `AnswerBounds` checks those after the answer. The device only F7 keeps its guide.

nonisolated enum Categories {
  nonisolated static let all = [
    "electronics", "appliances", "furniture", "kitchenware", "clothing_shoes", "bedding_linens", "tools_garden",
    "sports_outdoor", "toys_games", "books_media_software", "jewelry_watches", "art_antiques", "cash_papers",
    "food_pantry", "other",
  ]
}

@Generable
struct PhotoRowAnswer {
  var name: String
  var qty: Int
  @Guide(.anyOf(Categories.all)) var cat: String
}

@Generable
struct PhotoItemsAnswer {
  var items: [PhotoRowAnswer]
}

@Generable
struct LineRowAnswer {
  var name: String
  var qty: Int
  @Guide(.anyOf(Categories.all)) var cat: String
  var age_years: Int?
  var room: String?
}

@Generable
struct LineItemsAnswer {
  var items: [LineRowAnswer]
}

@Generable
struct RoomPromptsAnswer {
  @Guide(.maximumCount(8)) var suggestions: [String]
}

@Generable
struct PriceEntryAnswer {
  var n: Int
  var low: Int?
  var high: Int?
}

@Generable
struct PricesAnswer {
  var estimates: [PriceEntryAnswer]
}

@Generable
struct RuleCardAnswer {
  @Guide(.anyOf(["sub_limit", "deadline", "deductible", "valuation", "duty"])) var kind: String
  var title: String
  var quote: String
  var page: Int
  var amount_text: String?
  var timing_text: String?
}

@Generable
struct RuleCardsAnswer {
  var more_possible: Bool
  var cards: [RuleCardAnswer]
}
