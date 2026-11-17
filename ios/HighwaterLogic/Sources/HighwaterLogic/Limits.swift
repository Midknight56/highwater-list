import Foundation

public struct LimitStatus: Sendable, Equatable {
  public enum Kind: String, Sendable { case over, at, under, nothing }
  public var kind: Kind
  public var diff: Int
}

public struct LimitCard: Codable, Sendable, Equatable {
  public var scope: String
  public var itemIds: [String]
  public var amountMinor: Int?

  public init(scope: String, itemIds: [String], amountMinor: Int?) {
    self.scope = scope
    self.itemIds = itemIds
    self.amountMinor = amountMinor
  }

  enum CodingKeys: String, CodingKey {
    case scope
    case itemIds = "item_ids"
    case amountMinor = "amount_minor"
  }
}

public struct LimitListed: Sendable, Equatable {
  public var listed: Int
  public var covered: Int
  public var missing: Int
  public var status: LimitStatus
}

/// Spec 6c. The person decides which items a limit covers. Each rule is checked on its own.
public enum Limits {
  public static func status(listed: Int, amount: Int, covered: Int) -> LimitStatus {
    if covered == 0 { return LimitStatus(kind: .nothing, diff: 0) }
    if listed > amount { return LimitStatus(kind: .over, diff: listed - amount) }
    if listed == amount { return LimitStatus(kind: .at, diff: 0) }
    return LimitStatus(kind: .under, diff: amount - listed)
  }

  /// nil when the card cannot be computed (quote only or no amount).
  public static func listed(card: LimitCard, items: [PricedRow]) -> LimitListed? {
    guard card.scope != "quote_only", let amount = card.amountMinor else { return nil }
    let byId = Dictionary(items.map { ($0.id, $0) }, uniquingKeysWith: { a, _ in a })
    var missing = 0
    var rows: [PricedRow]
    if card.scope == "whole_claim" {
      rows = items
    } else {
      rows = []
      for id in card.itemIds {
        if let r = byId[id] { rows.append(r) } else { missing += 1 }
      }
    }
    var covered = 0
    var listed = 0
    for r in rows where r.confirmed {
      covered += 1
      listed += Sums.rowValue(r)
    }
    return LimitListed(listed: listed, covered: covered, missing: missing, status: status(listed: listed, amount: amount, covered: covered))
  }
}
