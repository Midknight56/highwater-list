import Foundation

public struct DoubleRow: Sendable, Equatable {
  public var id: String
  public var roomId: String
  public var name: String
  public var confirmed: Bool
  public var notDoubleOf: [String]
  public var photoIds: [String]
  public var madeBy: String

  public init(id: String, roomId: String, name: String, confirmed: Bool, notDoubleOf: [String], photoIds: [String], madeBy: String) {
    self.id = id
    self.roomId = roomId
    self.name = name
    self.confirmed = confirmed
    self.notDoubleOf = notDoubleOf
    self.photoIds = photoIds
    self.madeBy = madeBy
  }
}

/// Spec 6f. Normal names and doubles.
public enum Names {
  private static let drop: Set<String> = ["a", "an", "the", "of", "my", "our", "old", "new"]

  private static func singular(_ w: String) -> String {
    if w.count <= 3 { return w }
    if w.hasSuffix("ies") { return String(w.dropLast(3)) + "y" }
    if w.hasSuffix("es") {
      let stem = String(w.dropLast(2))
      if stem.hasSuffix("s") || stem.hasSuffix("x") || stem.hasSuffix("z") || stem.hasSuffix("ch") || stem.hasSuffix("sh") { return stem }
    }
    if w.hasSuffix("s"), !w.hasSuffix("ss") { return String(w.dropLast()) }
    return w
  }

  public static func normal(_ name: String) -> String {
    let folded = name.lowercased().decomposedStringWithCompatibilityMapping.unicodeScalars
      .filter { ![.nonspacingMark, .spacingMark, .enclosingMark].contains($0.properties.generalCategory) }
    var plain = ""
    var lastSpace = true
    for u in folded {
      if (u.value >= 97 && u.value <= 122) || (u.value >= 48 && u.value <= 57) {
        plain.unicodeScalars.append(u)
        lastSpace = false
      } else if !lastSpace {
        plain.append(" ")
        lastSpace = true
      }
    }
    return plain.split(separator: " ").map(String.init).filter { !drop.contains($0) }.map(singular).joined(separator: " ")
  }

  public static func isDoublePair(_ a: String, _ b: String, sameRoom: Bool) -> Bool {
    sameRoom && !normal(a).isEmpty && normal(a) == normal(b)
  }

  /// Pairs waiting: same room, same normal name, neither lists the other, not from the same photo.
  public static func findPairs(_ rows: [DoubleRow]) -> [(DoubleRow, DoubleRow)] {
    var pairs: [(DoubleRow, DoubleRow)] = []
    let live = rows.filter(\.confirmed)
    for i in live.indices {
      for j in live.indices where j > i {
        let a = live[i]
        let b = live[j]
        if a.roomId != b.roomId { continue }
        if a.notDoubleOf.contains(b.id) || b.notDoubleOf.contains(a.id) { continue }
        if !isDoublePair(a.name, b.name, sameRoom: true) { continue }
        let samePhoto = a.madeBy == "photo" && b.madeBy == "photo" && a.photoIds.contains { b.photoIds.contains($0) }
        if samePhoto { continue }
        pairs.append((a, b))
      }
    }
    return pairs
  }
}
