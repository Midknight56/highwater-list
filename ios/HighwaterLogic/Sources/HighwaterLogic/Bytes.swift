import Foundation

/// Spec 6e. Decimal units, round half up, move up a unit at 1,000. Integer math, so 9,950,000 cannot round down.
public enum Bytes {
  private static let units: [(String, Int)] = [("KB", 1_000), ("MB", 1_000_000), ("GB", 1_000_000_000), ("TB", 1_000_000_000_000)]

  /// Round n / size half up to d decimals, as an integer count of 10^-d units.
  private static func scaled(_ n: Int, _ size: Int, _ d: Int) -> Int {
    var f = 1
    for _ in 0..<d { f *= 10 }
    return (n * f * 2 + size) / (size * 2)
  }

  public static func text(_ n: Int) -> String {
    if n < 1000 { return LogicWords.t("list.bytes_unit", ["n": String(n)]) }
    for (u, entry) in units.enumerated() {
      let (unit, size) = entry
      var d = unit == "KB" ? 0 : 1
      var s = scaled(n, size, d)
      if unit == "MB", s >= 100 {
        d = 0
        s = scaled(n, size, 0)
      }
      var limit = 1000
      if d == 1 { limit = 10_000 }
      if s >= limit, u < units.count - 1 { continue }
      let text = d == 0 ? String(s) : "\(s / 10).\(s % 10)"
      return "\(text) \(unit)"
    }
    return LogicWords.t("list.bytes_unit", ["n": String(n)])
  }

  /// The list's bytes line: what stays on the device first, then what was sent. With no photos kept, no photo words.
  public static func line(sent: Int, keptPhotos: Int) -> (key: String, vars: [String: String]) {
    (keptPhotos > 0 ? "list.bytes" : "list.bytes_no_photos", ["sent": text(sent), "kept": text(keptPhotos)])
  }
}
