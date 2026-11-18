import Foundation

/// Words from `shared/tables/strings.en.json`, filled the same way as `shared/logic/fill.ts`.
public enum Sentences {
  private static let forms = try! NSRegularExpression(pattern: "\\{(\\w+)\\|([^|{}]*)\\|([^|{}]*)\\}")
  private static let names = try! NSRegularExpression(pattern: "\\{(\\w+)\\}")

  /// Fills the count forms first, then the plain names. The form `{name|one|many}` gives the middle words when the
  /// value is exactly 1 and the last words otherwise (0 and 2 take the last). A missing value leaves the text as it
  /// is, so a gap shows instead of a wrong word.
  public static func fill(_ template: String, _ vars: [String: String] = [:]) -> String {
    let counted = replace(forms, in: template) { groups in
      guard let value = vars[groups[0]] else { return nil }
      return Double(value) == 1 ? groups[1] : groups[2]
    }
    return replace(names, in: counted) { groups in vars[groups[0]] }
  }

  private static func replace(_ re: NSRegularExpression, in text: String, _ make: ([String]) -> String?) -> String {
    let ns = text as NSString
    var out = ""
    var last = 0
    for m in re.matches(in: text, range: NSRange(location: 0, length: ns.length)) {
      out += ns.substring(with: NSRange(location: last, length: m.range.location - last))
      let groups = (1..<m.numberOfRanges).map { ns.substring(with: m.range(at: $0)) }
      out += make(groups) ?? ns.substring(with: m.range)
      last = m.range.location + m.range.length
    }
    return out + ns.substring(from: last)
  }
}

/// The table of words. A key that is not in the file shows as the key itself, so a gap is seen at once.
public struct WordTable: Sendable {
  public let table: [String: String]

  public init(table: [String: String]) { self.table = table }

  public init(url: URL) {
    let data = try? Data(contentsOf: url)
    self.init(table: (data.flatMap { try? JSONDecoder().decode([String: String].self, from: $0) }) ?? [:])
  }

  public func text(_ key: String, _ vars: [String: String] = [:]) -> String {
    guard let template = table[key] else { return key }
    return Sentences.fill(template, vars)
  }
}

/// The words the logic package writes itself (due dates, the letter, the CSV, byte counts), read from the same table
/// as the screens. The app reads `shared/tables/strings.en.json` from its bundle; a test sets `table` first.
public enum LogicWords {
  nonisolated(unsafe) public static var table = WordTable(
    url: Bundle.main.url(forResource: "shared", withExtension: nil)?.appending(path: "tables/strings.en.json") ?? URL(fileURLWithPath: "/dev/null"))

  public static func t(_ key: String, _ vars: [String: String] = [:]) -> String { table.text(key, vars) }
}
