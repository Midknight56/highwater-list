import Foundation

public struct Totals: Sendable, Equatable {
  public var items = 0
  public var documented = 0
  public var estimated = 0
  public var checked = 0
  public var estimates = 0
  public var fill = 0.0
}

/// Spec 6b. Only confirmed rows count anywhere.
public enum Sums {
  /// Round half up midpoint, integers only.
  public static func mid(_ low: Int, _ high: Int) -> Int { (low + high + 1) / 2 }

  /// What a row adds to a sum: its line total, qty x mid for an estimate, else 0.
  public static func rowValue(_ r: PricedRow) -> Int {
    if r.priceState == .confirmed, let unit = r.unitPriceMinor { return r.qty * unit }
    if r.priceState == .estimate, let low = r.estLowMinor, let high = r.estHighMinor { return r.qty * mid(low, high) }
    return 0
  }

  public static func totals(_ rows: [PricedRow]) -> Totals {
    var t = Totals()
    for r in rows where r.confirmed {
      t.items += 1
      if r.priceState == .confirmed, let unit = r.unitPriceMinor {
        t.documented += r.qty * unit
        if r.priceChecked { t.checked += 1 }
      } else if r.priceState == .estimate {
        t.estimated += rowValue(r)
        t.estimates += 1
      }
    }
    t.fill = t.items == 0 ? 0 : Double(t.checked) / Double(t.items)
    return t
  }
}
