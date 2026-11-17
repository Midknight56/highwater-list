import Foundation

public struct OfferRow: Sendable, Equatable {
  public var cut: Int
  public var paidInFull: Bool
  public var cutPctTenths: Int
  public var cutPctText: String
}

public struct OfferLine: Sendable, Equatable {
  public var line: Int
  public var paid: Int

  public init(line: Int, paid: Int) {
    self.line = line
    self.paid = paid
  }
}

public struct OfferSummary: Sendable, Equatable {
  public struct Row: Sendable, Equatable {
    public var id: String
    public var category: String
    public var line: Int
    public var paid: Int
    public var offer: OfferRow
  }

  public var rows: [Row]
  public var heldBack: Int
  public var flat: Bool
  public var flatRows: [String]
  public var notCut: [String]
}

/// Spec 6h. Exact ratios, compared with big integers. Display rounding is half up to one decimal.
public enum OfferCheck {
  public static let notUsuallyCut = ["art_antiques", "jewelry_watches", "books_media_software"]

  public static func row(line: Int, paid: Int) -> OfferRow {
    let cut = max(0, line - paid)
    let tenths = line == 0 ? 0 : (cut * 2000 + line) / (2 * line)
    return OfferRow(cut: cut, paidInFull: paid >= line, cutPctTenths: tenths, cutPctText: "\(tenths / 10).\(tenths % 10)")
  }

  /// "Same cut on every item": 5 or more rows with a cut, exact ratio range 0.005 or less.
  /// The products pass 2^63 (a line can be 99,899,999,001), so they are worked in `Decimal`, which holds 38 digits:
  /// the largest value here, 200 x 9.99e10 x 9.99e10, has 24. Nothing is rounded.
  public static func flatFlag(_ rows: [OfferLine]) -> Bool {
    let cut = rows.map { (c: max(0, $0.line - $0.paid), l: $0.line) }.filter { $0.c > 0 && $0.l > 0 }
    if cut.count < 5 { return false }
    // cut_a / line_a > cut_b / line_b  <=>  cut_a x line_b > cut_b x line_a
    func greater(_ a: (c: Int, l: Int), _ b: (c: Int, l: Int)) -> Bool { Decimal(a.c) * Decimal(b.l) > Decimal(b.c) * Decimal(a.l) }
    var hi = cut[0]
    var lo = cut[0]
    for r in cut {
      if greater(r, hi) { hi = r }
      if greater(lo, r) { lo = r }
    }
    // 200 x (hi.c x lo.l - lo.c x hi.l) <= hi.l x lo.l
    let spread = Decimal(hi.c) * Decimal(lo.l) - Decimal(lo.c) * Decimal(hi.l)
    return Decimal(200) * spread <= Decimal(hi.l) * Decimal(lo.l)
  }

  public static func summary(_ items: [Item]) -> OfferSummary {
    let eligible = items.filter { $0.confirmed && $0.priceState == .confirmed && $0.unitPriceMinor != nil && $0.insurerPaidMinor != nil }
    let rows = eligible.map { i -> OfferSummary.Row in
      let line = i.qty * i.unitPriceMinor!
      return OfferSummary.Row(id: i.id, category: i.category, line: line, paid: i.insurerPaidMinor!, offer: row(line: line, paid: i.insurerPaidMinor!))
    }
    let flat = flatFlag(rows.map { OfferLine(line: $0.line, paid: $0.paid) })
    return OfferSummary(
      rows: rows,
      heldBack: rows.reduce(0) { $0 + $1.offer.cut },
      flat: flat,
      flatRows: flat ? rows.filter { $0.offer.cut > 0 }.map(\.id) : [],
      notCut: rows.filter { $0.offer.cut > 0 && notUsuallyCut.contains($0.category) }.map(\.id))
  }
}
