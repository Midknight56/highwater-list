import Foundation

public struct CsvRow: Codable, Sendable, Equatable {
  public var id: String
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
  public var confirmed: Bool
  public var photoIds: [String]
  public var createdAt: String

  enum CodingKeys: String, CodingKey {
    case id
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
    case confirmed
    case photoIds = "photo_ids"
    case createdAt = "created_at"
  }

  public var priced: PricedRow {
    PricedRow(id: id, qty: qty, confirmed: confirmed, priceState: priceState, unitPriceMinor: unitPriceMinor,
              estLowMinor: estLowMinor, estHighMinor: estHighMinor, priceChecked: priceChecked)
  }
}

public struct CsvRoom: Codable, Sendable, Equatable {
  public var id: String
  public var name: String
  public var order: Int

  public init(id: String, name: String, order: Int) {
    self.id = id
    self.name = name
    self.order = order
  }
}

/// The words every platform shows and exports for each stored value (`shared/tables/labels.json`).
public struct Labels: Codable, Sendable {
  public var category: [String: String]
  public var roomKind: [String: String]
  public var condition: [String: String]
  public var damageState: [String: String]
  public var cause: [String: String]
  public var homeKind: [String: String]
  public var priceIs: [String: String]
  public var yesNo: [String: String]

  public init(category: [String: String] = [:], roomKind: [String: String] = [:], condition: [String: String] = [:],
              damageState: [String: String] = [:], cause: [String: String] = [:], homeKind: [String: String] = [:],
              priceIs: [String: String] = [:], yesNo: [String: String] = [:]) {
    self.category = category
    self.roomKind = roomKind
    self.condition = condition
    self.damageState = damageState
    self.cause = cause
    self.homeKind = homeKind
    self.priceIs = priceIs
    self.yesNo = yesNo
  }

  enum CodingKeys: String, CodingKey {
    case category
    case roomKind = "room_kind"
    case condition
    case damageState = "damage_state"
    case cause
    case homeKind = "home_kind"
    case priceIs = "price_is"
    case yesNo = "yes_no"
  }
}

extension Item {
  public var csv: CsvRow {
    CsvRow(id: id, roomId: roomId, name: name, brandModel: brandModel, qty: qty, category: category, ageYears: ageYears,
           condition: condition, damageState: damageState, damageNote: damageNote, unitPriceMinor: unitPriceMinor,
           priceState: priceState, estLowMinor: estLowMinor, estHighMinor: estHighMinor, priceOrigin: priceOrigin,
           priceChecked: priceChecked, confirmed: confirmed, photoIds: photoIds, createdAt: createdAt)
  }
}

extension Room {
  public var csv: CsvRoom { CsvRoom(id: id, name: name, order: order) }
}

/// Spec 6m. The CSV is byte for byte the same on every platform (T20).
public enum Csv {
  /// The header row, in the words of `csv.col_*`.
  public static var columns: [String] {
    ["no", "room", "item", "brand", "qty", "age", "condition", "state", "each", "total", "price_is", "what", "category", "photos",
     "checked", "est_low", "est_high"].map { LogicWords.t("csv.col_\($0)") }
  }

  public enum Kind: Sendable { case pdf, csv, letter }

  /// A text cell that a spreadsheet could read as a formula gets a leading quote mark.
  public static func guardCell(_ text: String) -> String {
    guard let f = text.unicodeScalars.first else { return text }
    return "=+-@\t\r".unicodeScalars.contains(f) ? "'" + text : text
  }

  private static func cell(_ v: String) -> String { "\"" + v.replacingOccurrences(of: "\"", with: "\"\"") + "\"" }

  public static func priceIs(_ i: CsvRow, _ labels: Labels) -> String {
    switch i.priceState {
    case .estimate: labels.priceIs["estimate"] ?? ""
    case .confirmed: i.priceOrigin == "typed" ? labels.priceIs["typed"] ?? "" : labels.priceIs["accepted"] ?? ""
    case .none: labels.priceIs["none"] ?? ""
    }
  }

  /// Confirmed rows only, sorted by room order, then created_at, then id.
  public static func exportRows(_ items: [CsvRow], _ rooms: [CsvRoom]) -> [CsvRow] {
    let order = Dictionary(rooms.map { ($0.id, $0.order) }, uniquingKeysWith: { a, _ in a })
    return items.filter(\.confirmed).sorted { a, b in
      let oa = order[a.roomId] ?? 1_000_000_000
      let ob = order[b.roomId] ?? 1_000_000_000
      if oa != ob { return oa < ob }
      if a.createdAt != b.createdAt { return a.createdAt < b.createdAt }
      return a.id < b.id
    }
  }

  public static func build(_ items: [CsvRow], rooms: [CsvRoom], places: Int, labels: Labels) -> String {
    let roomName = Dictionary(rooms.map { ($0.id, $0.name) }, uniquingKeysWith: { a, _ in a })
    func money(_ m: Int?) -> String { m.map { Money.plainAmount($0, places: places) } ?? "" }
    var lines: [String] = [columns.map(cell).joined(separator: ",")]
    for (n, i) in exportRows(items, rooms).enumerated() {
      let each: Int?
      if i.priceState == .confirmed { each = i.unitPriceMinor }
      else if i.priceState == .estimate, let lo = i.estLowMinor, let hi = i.estHighMinor { each = Sums.mid(lo, hi) }
      else { each = nil }
      let row: [String] = [
        String(n + 1),
        guardCell(roomName[i.roomId] ?? ""),
        guardCell(i.name),
        guardCell(i.brandModel),
        String(i.qty),
        i.ageYears.map(String.init) ?? "",
        i.condition.flatMap { labels.condition[$0] } ?? "",
        i.damageState.flatMap { labels.damageState[$0] } ?? "",
        money(each),
        money(each.map { $0 * i.qty }),
        priceIs(i, labels),
        guardCell(i.damageNote),
        labels.category[i.category] ?? "",
        String(i.photoIds.count),
        labels.yesNo[String(i.priceChecked)] ?? "",
        money(i.estLowMinor),
        money(i.estHighMinor),
      ]
      lines.append(row.map(cell).joined(separator: ","))
    }
    let t = Sums.totals(items.map(\.priced))
    lines.append("")
    lines.append([cell(LogicWords.t("csv.total_documented")), cell(Money.plainAmount(t.documented, places: places))].joined(separator: ","))
    lines.append([cell(LogicWords.t("csv.total_estimated")), cell(Money.plainAmount(t.estimated, places: places))].joined(separator: ","))
    return "\u{FEFF}" + lines.joined(separator: "\r\n") + "\r\n"
  }

  /// File names use the export's local date; a name that exists gets " (2)" and so on.
  public static func exportName(_ localDate: String, _ kind: Kind, taken: [String] = []) -> String {
    let base = "highwater-list-\(localDate)" + (kind == .letter ? "-letter" : "")
    let ext = kind == .csv ? ".csv" : ".pdf"
    var name = base + ext
    var k = 2
    while taken.contains(name) {
      name = "\(base) (\(k))\(ext)"
      k += 1
    }
    return name
  }
}
