import FoundationModels

/// The answer shapes the device model is guided by (spec 5c). The shared JSON Schemas in `shared/schemas/ai/` are the
/// truth the web and Android check; `SchemaParity` compares these types with them (test T09). Property names are the
/// JSON keys, so `age_years` is written the way the schema writes it.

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
  @Guide(.range(1...99)) var qty: Int
  @Guide(.anyOf(Categories.all)) var cat: String
}

@Generable
struct PhotoItemsAnswer {
  @Guide(.maximumCount(8)) var items: [PhotoRowAnswer]
}

@Generable
struct LineRowAnswer {
  var name: String
  @Guide(.range(1...999)) var qty: Int
  @Guide(.anyOf(Categories.all)) var cat: String
  @Guide(.range(0...99)) var age_years: Int?
  var room: String?
}

@Generable
struct LineItemsAnswer {
  @Guide(.maximumCount(10)) var items: [LineRowAnswer]
}

@Generable
struct RoomPromptsAnswer {
  @Guide(.maximumCount(8)) var suggestions: [String]
}

@Generable
struct PriceEntryAnswer {
  @Guide(.range(1...20)) var n: Int
  @Guide(.range(1...200_000)) var low: Int?
  @Guide(.range(1...200_000)) var high: Int?
}

@Generable
struct PricesAnswer {
  @Guide(.maximumCount(20)) var estimates: [PriceEntryAnswer]
}

@Generable
struct RuleCardAnswer {
  @Guide(.anyOf(["sub_limit", "deadline", "deductible", "valuation", "duty"])) var kind: String
  var title: String
  var quote: String
  @Guide(.range(1...1000)) var page: Int
  var amount_text: String?
  var timing_text: String?
}

@Generable
struct RuleCardsAnswer {
  var more_possible: Bool
  @Guide(.maximumCount(30)) var cards: [RuleCardAnswer]
}
