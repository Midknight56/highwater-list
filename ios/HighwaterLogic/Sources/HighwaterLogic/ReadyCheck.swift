import Foundation

public struct ReadyItem: Codable, Sendable, Equatable {
  public var confirmed: Bool
  public var priceState: String
  public var priceChecked: Bool
  public var ageYears: Int?
  public var condition: String?
  public var photoIds: [String]

  public init(confirmed: Bool, priceState: String, priceChecked: Bool, ageYears: Int?, condition: String?, photoIds: [String]) {
    self.confirmed = confirmed
    self.priceState = priceState
    self.priceChecked = priceChecked
    self.ageYears = ageYears
    self.condition = condition
    self.photoIds = photoIds
  }

  enum CodingKeys: String, CodingKey {
    case confirmed
    case priceState = "price_state"
    case priceChecked = "price_checked"
    case ageYears = "age_years"
    case condition
    case photoIds = "photo_ids"
  }
}

public struct ReadyResult: Sendable, Equatable {
  public var unconfirmed = 0
  public var uncheckedPrice = 0
  public var noAge = 0
  public var pairs = 0
  public var noCondition = 0
  public var noPhoto = 0
  public var ready = false
  public var empty = false
}

/// Spec 6i. Four counts block "Ready to send"; condition and photo lines are shown but do not block.
public enum ReadyCheck {
  public static func check(_ items: [ReadyItem], pairs: Int) -> ReadyResult {
    let live = items.filter(\.confirmed)
    var r = ReadyResult()
    r.unconfirmed = items.count - live.count
    r.uncheckedPrice = live.filter { $0.priceState != "confirmed" || !$0.priceChecked }.count
    r.noAge = live.filter { $0.ageYears == nil }.count
    r.pairs = pairs
    r.noCondition = live.filter { $0.condition == nil }.count
    r.noPhoto = live.filter { $0.photoIds.isEmpty }.count
    r.empty = items.isEmpty
    r.ready = !r.empty && r.unconfirmed == 0 && r.uncheckedPrice == 0 && r.noAge == 0 && pairs == 0
    return r
  }
}
