import Foundation

/// Spec 6a. Money is whole minor units with the claim's decimal places (0 to 3). Integer math only.
public enum Money {
  public static let unitMax = 99_999_999
  public static let qtyMax = 999
  public static let rowsMax = 2000
  /// 999 x 99,999,999 = 99,899,999,001
  public static let lineMax = qtyMax * unitMax
  /// 2,000 x 99,899,999,001 = 199,799,998,002,000, below 2^53
  public static let claimMax = rowsMax * lineMax

  public enum Failure: String, Error, Sendable, Equatable { case empty, invalid, decimals, zero, cap }

  private static let signs: Set<Character> = ["$", "€", "£", "¥", "₹", "¢", "\u{00A0}", "\u{202F}"]
  private static let safeMax = 9_007_199_254_740_991

  private static func groupsOk(_ parts: [Substring]) -> Bool {
    guard let first = parts.first, first.count >= 1, first.count <= 3, first.allSatisfy(\.isASCIIDigit) else { return false }
    return parts.dropFirst().allSatisfy { $0.count == 3 && $0.allSatisfy(\.isASCIIDigit) }
  }

  /// A booklet may write the currency code: "USD 500.50" or "500.50 USD".
  private static func dropCode(_ s: String) -> String {
    let c = Array(s)
    func upper(_ x: Character) -> Bool { x.isASCII && x.isUppercase && x.isLetter }
    if c.count > 3, upper(c[0]), upper(c[1]), upper(c[2]) {
      let n = c[3]
      if n.isWhitespace || n.isASCIIDigit || signs.contains(n) { return String(c[3...]) }
    }
    if c.count > 3, upper(c[c.count - 1]), upper(c[c.count - 2]), upper(c[c.count - 3]) {
      let b = c[c.count - 4]
      if b.isASCIIDigit || b.isWhitespace { return String(c[..<(c.count - 3)]) }
    }
    return s
  }

  /// Typed price to minor units. `max` defaults to the unit cap.
  public static func parse(_ text: String, places: Int, max: Int = unitMax) -> Result<Int, Failure> {
    let trimmed = dropCode(text.trimmingCharacters(in: .whitespacesAndNewlines))
    let s = String(trimmed.filter { !$0.isWhitespace && !signs.contains($0) })
    if s.isEmpty { return .failure(.empty) }
    if !s.allSatisfy({ $0.isASCIIDigit || $0 == "." || $0 == "," }) || !s.contains(where: \.isASCIIDigit) { return .failure(.invalid) }
    var int = s
    var frac = ""
    let lastComma = s.lastIndex(of: ",")
    let lastDot = s.lastIndex(of: ".")
    if let lc = lastComma, let ld = lastDot {
      let at = lc > ld ? lc : ld
      int = String(s[..<at]).filter { $0 != "." && $0 != "," }
      frac = String(s[s.index(after: at)...])
      if frac.contains(where: { $0 == "." || $0 == "," }) { return .failure(.invalid) }
    } else if lastComma != nil || lastDot != nil {
      let mark: Character = lastComma != nil ? "," : "."
      let parts = s.split(separator: mark, omittingEmptySubsequences: false)
      let thousands: Bool
      if parts.count > 2 {
        if !groupsOk(parts) { return .failure(.invalid) }
        thousands = true
      } else if places == 0 {
        if !groupsOk(parts) { return .failure(.invalid) }
        thousands = true
      } else if places == 3 {
        thousands = false
      } else {
        thousands = parts[1].count == 3 && parts[0].count >= 1
      }
      if thousands {
        int = parts.joined()
      } else {
        int = String(parts[0])
        frac = String(parts[1])
      }
    }
    if frac.count > places { return .failure(.decimals) }
    if int.isEmpty && frac.isEmpty { return .failure(.invalid) }
    guard let whole = Int(int.isEmpty ? "0" : int) else { return .failure(.cap) }
    var scale = 1
    for _ in 0..<places { scale *= 10 }
    let (shifted, overflow) = whole.multipliedReportingOverflow(by: scale)
    if overflow || shifted > safeMax { return .failure(.cap) }
    let padded = String((frac + String(repeating: "0", count: places)).prefix(places))
    let minor = shifted + (Int(padded.isEmpty ? "0" : padded) ?? 0)
    if minor > safeMax { return .failure(.cap) }
    if minor <= 0 { return .failure(.zero) }
    if minor > max { return .failure(.cap) }
    return .success(minor)
  }

  /// Plain number with exactly `places` decimals, no sign or grouping (CSV, spec 6m).
  public static func plainAmount(_ minor: Int, places: Int) -> String {
    if places == 0 { return String(minor) }
    let neg = minor < 0
    var s = String(abs(minor))
    if s.count < places + 1 { s = String(repeating: "0", count: places + 1 - s.count) + s }
    let cut = s.index(s.endIndex, offsetBy: -places)
    return (neg ? "-" : "") + s[..<cut] + "." + s[cut...]
  }

  /// Display money with the platform formatter. Never parsed back.
  public static func format(_ minor: Int, currency: String, places: Int, locale: Locale = .current) -> String {
    var scale = Decimal(1)
    for _ in 0..<places { scale *= 10 }
    let f = NumberFormatter()
    f.numberStyle = .currency
    f.currencyCode = currency
    f.locale = locale
    f.minimumFractionDigits = places
    f.maximumFractionDigits = places
    return f.string(from: (Decimal(minor) / scale) as NSDecimalNumber) ?? "\(currency) \(plainAmount(minor, places: places))"
  }

  /// Whole major units from a model (F8) to minor units, or nil past the cap.
  public static func majorToMinor(_ major: Int, places: Int) -> Int? {
    guard major >= 1 else { return nil }
    var scale = 1
    for _ in 0..<places { scale *= 10 }
    let (minor, overflow) = major.multipliedReportingOverflow(by: scale)
    return !overflow && minor <= unitMax ? minor : nil
  }
}

extension Character {
  var isASCIIDigit: Bool { isASCII && isNumber }
}
