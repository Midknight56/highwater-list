import Foundation

/// The stored records of spec 4b. Keys are the schema's snake case words. Every nullable field is written as an
/// explicit null, because the schemas list them under `required`.

public enum PriceState: String, Codable, Sendable, Equatable {
  case none, estimate, confirmed
}

/// The few fields the money logic reads from a row (spec 6b, 6c).
public struct PricedRow: Codable, Sendable, Equatable {
  public var id: String
  public var qty: Int
  public var confirmed: Bool
  public var priceState: PriceState
  public var unitPriceMinor: Int?
  public var estLowMinor: Int?
  public var estHighMinor: Int?
  public var priceChecked: Bool

  public init(id: String = "", qty: Int, confirmed: Bool, priceState: PriceState, unitPriceMinor: Int? = nil,
              estLowMinor: Int? = nil, estHighMinor: Int? = nil, priceChecked: Bool = false) {
    self.id = id
    self.qty = qty
    self.confirmed = confirmed
    self.priceState = priceState
    self.unitPriceMinor = unitPriceMinor
    self.estLowMinor = estLowMinor
    self.estHighMinor = estHighMinor
    self.priceChecked = priceChecked
  }

  enum CodingKeys: String, CodingKey {
    case id, qty, confirmed
    case priceState = "price_state"
    case unitPriceMinor = "unit_price_minor"
    case estLowMinor = "est_low_minor"
    case estHighMinor = "est_high_minor"
    case priceChecked = "price_checked"
  }

  public init(from decoder: Decoder) throws {
    let c = try decoder.container(keyedBy: CodingKeys.self)
    id = try c.decodeIfPresent(String.self, forKey: .id) ?? ""
    qty = try c.decode(Int.self, forKey: .qty)
    confirmed = try c.decode(Bool.self, forKey: .confirmed)
    priceState = try c.decode(PriceState.self, forKey: .priceState)
    unitPriceMinor = try c.decodeIfPresent(Int.self, forKey: .unitPriceMinor)
    estLowMinor = try c.decodeIfPresent(Int.self, forKey: .estLowMinor)
    estHighMinor = try c.decodeIfPresent(Int.self, forKey: .estHighMinor)
    priceChecked = try c.decodeIfPresent(Bool.self, forKey: .priceChecked) ?? false
  }
}

public struct Claim: Codable, Sendable, Equatable, Identifiable {
  public var id: String
  public var schemaVersion = 1
  public var lossDate: String
  public var cause: String
  public var currency: String
  public var currencyPlaces: Int
  public var homeKind: String
  public var country: String?
  public var revision: Int
  public var createdAt: String
  public var updatedAt: String

  public init(id: String, lossDate: String, cause: String, currency: String, currencyPlaces: Int, homeKind: String,
              country: String? = nil, revision: Int = 1, createdAt: String, updatedAt: String) {
    self.id = id
    self.lossDate = lossDate
    self.cause = cause
    self.currency = currency
    self.currencyPlaces = currencyPlaces
    self.homeKind = homeKind
    self.country = country
    self.revision = revision
    self.createdAt = createdAt
    self.updatedAt = updatedAt
  }

  enum CodingKeys: String, CodingKey {
    case id
    case schemaVersion = "schema_version"
    case lossDate = "loss_date"
    case cause, currency
    case currencyPlaces = "currency_places"
    case homeKind = "home_kind"
    case country, revision
    case createdAt = "created_at"
    case updatedAt = "updated_at"
  }

  public func encode(to encoder: Encoder) throws {
    var c = encoder.container(keyedBy: CodingKeys.self)
    try c.encode(id, forKey: .id)
    try c.encode(schemaVersion, forKey: .schemaVersion)
    try c.encode(lossDate, forKey: .lossDate)
    try c.encode(cause, forKey: .cause)
    try c.encode(currency, forKey: .currency)
    try c.encode(currencyPlaces, forKey: .currencyPlaces)
    try c.encode(homeKind, forKey: .homeKind)
    try c.encode(country, forKey: .country)
    try c.encode(revision, forKey: .revision)
    try c.encode(createdAt, forKey: .createdAt)
    try c.encode(updatedAt, forKey: .updatedAt)
  }
}

public struct Room: Codable, Sendable, Equatable, Identifiable {
  public var id: String
  public var schemaVersion = 1
  public var name: String
  public var kind: String
  public var order: Int
  public var revision: Int
  public var createdAt: String
  public var updatedAt: String

  public init(id: String, name: String, kind: String, order: Int, revision: Int = 1, createdAt: String, updatedAt: String) {
    self.id = id
    self.name = name
    self.kind = kind
    self.order = order
    self.revision = revision
    self.createdAt = createdAt
    self.updatedAt = updatedAt
  }

  enum CodingKeys: String, CodingKey {
    case id
    case schemaVersion = "schema_version"
    case name, kind, order, revision
    case createdAt = "created_at"
    case updatedAt = "updated_at"
  }
}

public struct Item: Codable, Sendable, Equatable, Identifiable {
  public var id: String
  public var schemaVersion = 1
  public var roomId: String
  public var name: String
  public var brandModel: String
  public var qty: Int
  public var category: String
  public var ageYears: Int?
  public var condition: String?
  public var damageState: String?
  public var damageNote: String
  public var unitPriceMinor: Int?
  public var priceState: PriceState
  public var estLowMinor: Int?
  public var estHighMinor: Int?
  public var priceOrigin: String
  public var priceChecked: Bool
  public var source: String
  public var madeBy: String
  public var confirmed: Bool
  public var photoIds: [String]
  public var notDoubleOf: [String]
  public var insurerPaidMinor: Int?
  public var originalWords: String
  public var revision: Int
  public var createdAt: String
  public var updatedAt: String

  public init(id: String, roomId: String, name: String, brandModel: String = "", qty: Int = 1, category: String = "other",
              ageYears: Int? = nil, condition: String? = nil, damageState: String? = nil, damageNote: String = "",
              unitPriceMinor: Int? = nil, priceState: PriceState = .none, estLowMinor: Int? = nil, estHighMinor: Int? = nil,
              priceOrigin: String = "none", priceChecked: Bool = false, source: String = "typed", madeBy: String = "manual",
              confirmed: Bool = true, photoIds: [String] = [], notDoubleOf: [String] = [], insurerPaidMinor: Int? = nil,
              originalWords: String = "", revision: Int = 1, createdAt: String, updatedAt: String) {
    self.id = id
    self.roomId = roomId
    self.name = name
    self.brandModel = brandModel
    self.qty = qty
    self.category = category
    self.ageYears = ageYears
    self.condition = condition
    self.damageState = damageState
    self.damageNote = damageNote
    self.unitPriceMinor = unitPriceMinor
    self.priceState = priceState
    self.estLowMinor = estLowMinor
    self.estHighMinor = estHighMinor
    self.priceOrigin = priceOrigin
    self.priceChecked = priceChecked
    self.source = source
    self.madeBy = madeBy
    self.confirmed = confirmed
    self.photoIds = photoIds
    self.notDoubleOf = notDoubleOf
    self.insurerPaidMinor = insurerPaidMinor
    self.originalWords = originalWords
    self.revision = revision
    self.createdAt = createdAt
    self.updatedAt = updatedAt
  }

  enum CodingKeys: String, CodingKey {
    case id
    case schemaVersion = "schema_version"
    case roomId = "room_id"
    case name
    case brandModel = "brand_model"
    case qty, category
    case ageYears = "age_years"
    case condition
    case damageState = "damage_state"
    case damageNote = "damage_note"
    case unitPriceMinor = "unit_price_minor"
    case priceState = "price_state"
    case estLowMinor = "est_low_minor"
    case estHighMinor = "est_high_minor"
    case priceOrigin = "price_origin"
    case priceChecked = "price_checked"
    case source
    case madeBy = "made_by"
    case confirmed
    case photoIds = "photo_ids"
    case notDoubleOf = "not_double_of"
    case insurerPaidMinor = "insurer_paid_minor"
    case originalWords = "original_words"
    case revision
    case createdAt = "created_at"
    case updatedAt = "updated_at"
  }

  public func encode(to encoder: Encoder) throws {
    var c = encoder.container(keyedBy: CodingKeys.self)
    try c.encode(id, forKey: .id)
    try c.encode(schemaVersion, forKey: .schemaVersion)
    try c.encode(roomId, forKey: .roomId)
    try c.encode(name, forKey: .name)
    try c.encode(brandModel, forKey: .brandModel)
    try c.encode(qty, forKey: .qty)
    try c.encode(category, forKey: .category)
    try c.encode(ageYears, forKey: .ageYears)
    try c.encode(condition, forKey: .condition)
    try c.encode(damageState, forKey: .damageState)
    try c.encode(damageNote, forKey: .damageNote)
    try c.encode(unitPriceMinor, forKey: .unitPriceMinor)
    try c.encode(priceState, forKey: .priceState)
    try c.encode(estLowMinor, forKey: .estLowMinor)
    try c.encode(estHighMinor, forKey: .estHighMinor)
    try c.encode(priceOrigin, forKey: .priceOrigin)
    try c.encode(priceChecked, forKey: .priceChecked)
    try c.encode(source, forKey: .source)
    try c.encode(madeBy, forKey: .madeBy)
    try c.encode(confirmed, forKey: .confirmed)
    try c.encode(photoIds, forKey: .photoIds)
    try c.encode(notDoubleOf, forKey: .notDoubleOf)
    try c.encode(insurerPaidMinor, forKey: .insurerPaidMinor)
    try c.encode(originalWords, forKey: .originalWords)
    try c.encode(revision, forKey: .revision)
    try c.encode(createdAt, forKey: .createdAt)
    try c.encode(updatedAt, forKey: .updatedAt)
  }

  public var priced: PricedRow {
    PricedRow(id: id, qty: qty, confirmed: confirmed, priceState: priceState, unitPriceMinor: unitPriceMinor,
              estLowMinor: estLowMinor, estHighMinor: estHighMinor, priceChecked: priceChecked)
  }
}

public struct RuleCard: Codable, Sendable, Equatable, Identifiable {
  public var id: String
  public var schemaVersion = 1
  public var kind: String
  public var title: String
  public var quote: String?
  public var page: Int?
  public var endPage: Int?
  public var origin: String
  public var sourceId: String?
  public var sourceSha256: String?
  public var quoteSha256: String?
  public var amountText: String?
  public var timingText: String?
  public var amountMinor: Int?
  public var scope: String
  public var itemIds: [String]
  public var scopeConfirmed: Bool
  public var deadlineTask: String?
  public var dateMode: String?
  public var days: Int?
  public var countsFrom: String?
  public var startDate: String?
  public var exactDueDate: String?
  public var inUse: Bool
  public var edited: Bool
  public var model: String?
  public var revision: Int
  public var createdAt: String
  public var updatedAt: String

  public init(id: String, kind: String, title: String, quote: String? = nil, page: Int? = nil, endPage: Int? = nil,
              origin: String = "typed", sourceId: String? = nil, sourceSha256: String? = nil, quoteSha256: String? = nil,
              amountText: String? = nil, timingText: String? = nil, amountMinor: Int? = nil, scope: String = "quote_only",
              itemIds: [String] = [], scopeConfirmed: Bool = false, deadlineTask: String? = nil, dateMode: String? = nil,
              days: Int? = nil, countsFrom: String? = nil, startDate: String? = nil, exactDueDate: String? = nil,
              inUse: Bool = false, edited: Bool = false, model: String? = nil, revision: Int = 1, createdAt: String,
              updatedAt: String) {
    self.id = id
    self.kind = kind
    self.title = title
    self.quote = quote
    self.page = page
    self.endPage = endPage
    self.origin = origin
    self.sourceId = sourceId
    self.sourceSha256 = sourceSha256
    self.quoteSha256 = quoteSha256
    self.amountText = amountText
    self.timingText = timingText
    self.amountMinor = amountMinor
    self.scope = scope
    self.itemIds = itemIds
    self.scopeConfirmed = scopeConfirmed
    self.deadlineTask = deadlineTask
    self.dateMode = dateMode
    self.days = days
    self.countsFrom = countsFrom
    self.startDate = startDate
    self.exactDueDate = exactDueDate
    self.inUse = inUse
    self.edited = edited
    self.model = model
    self.revision = revision
    self.createdAt = createdAt
    self.updatedAt = updatedAt
  }

  enum CodingKeys: String, CodingKey {
    case id
    case schemaVersion = "schema_version"
    case kind, title, quote, page
    case endPage = "end_page"
    case origin
    case sourceId = "source_id"
    case sourceSha256 = "source_sha256"
    case quoteSha256 = "quote_sha256"
    case amountText = "amount_text"
    case timingText = "timing_text"
    case amountMinor = "amount_minor"
    case scope
    case itemIds = "item_ids"
    case scopeConfirmed = "scope_confirmed"
    case deadlineTask = "deadline_task"
    case dateMode = "date_mode"
    case days
    case countsFrom = "counts_from"
    case startDate = "start_date"
    case exactDueDate = "exact_due_date"
    case inUse = "in_use"
    case edited, model, revision
    case createdAt = "created_at"
    case updatedAt = "updated_at"
  }

  public func encode(to encoder: Encoder) throws {
    var c = encoder.container(keyedBy: CodingKeys.self)
    try c.encode(id, forKey: .id)
    try c.encode(schemaVersion, forKey: .schemaVersion)
    try c.encode(kind, forKey: .kind)
    try c.encode(title, forKey: .title)
    try c.encode(quote, forKey: .quote)
    try c.encode(page, forKey: .page)
    try c.encode(endPage, forKey: .endPage)
    try c.encode(origin, forKey: .origin)
    try c.encode(sourceId, forKey: .sourceId)
    try c.encode(sourceSha256, forKey: .sourceSha256)
    try c.encode(quoteSha256, forKey: .quoteSha256)
    try c.encode(amountText, forKey: .amountText)
    try c.encode(timingText, forKey: .timingText)
    try c.encode(amountMinor, forKey: .amountMinor)
    try c.encode(scope, forKey: .scope)
    try c.encode(itemIds, forKey: .itemIds)
    try c.encode(scopeConfirmed, forKey: .scopeConfirmed)
    try c.encode(deadlineTask, forKey: .deadlineTask)
    try c.encode(dateMode, forKey: .dateMode)
    try c.encode(days, forKey: .days)
    try c.encode(countsFrom, forKey: .countsFrom)
    try c.encode(startDate, forKey: .startDate)
    try c.encode(exactDueDate, forKey: .exactDueDate)
    try c.encode(inUse, forKey: .inUse)
    try c.encode(edited, forKey: .edited)
    try c.encode(model, forKey: .model)
    try c.encode(revision, forKey: .revision)
    try c.encode(createdAt, forKey: .createdAt)
    try c.encode(updatedAt, forKey: .updatedAt)
  }
}
