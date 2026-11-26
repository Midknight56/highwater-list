#if DEBUG
import Foundation
import HighwaterLogic
import HybridKit
import HybridKitTesting

/// Scripted answers for the kit's `FakeBackend`, made from the input so screens and tests run with no model and no
/// network. Debug builds only, and only with the launch flag `-fakeModel`: a release build has no scripted model.
enum DemoScript {
  private static func json(_ any: Any) -> String {
    String(data: try! JSONSerialization.data(withJSONObject: any, options: [.sortedKeys]), encoding: .utf8)!
  }

  private static let keywords: [(String, [String])] = [
    ("electronics", ["tv", "television", "laptop", "phone", "speaker", "console", "router", "monitor", "computer", "printer"]),
    ("appliances", ["fridge", "freezer", "microwave", "kettle", "toaster", "blender", "washer", "dryer", "fan", "vacuum"]),
    ("furniture", ["sofa", "couch", "chair", "table", "desk", "bed", "mattress", "lamp", "rug", "shelf", "stool", "dresser"]),
    ("kitchenware", ["plate", "cup", "mug", "pan", "pot", "cutlery", "glass", "bowl"]),
    ("clothing_shoes", ["shoe", "coat", "jacket", "shirt", "dress", "jeans", "boot"]),
    ("bedding_linens", ["sheet", "pillow", "blanket", "towel", "curtain", "duvet"]),
    ("tools_garden", ["drill", "mower", "ladder", "hose", "saw", "tool"]),
    ("toys_games", ["toy", "game", "lego", "puzzle"]),
    ("jewelry_watches", ["ring", "watch", "necklace", "bracelet"]),
  ]

  static func category(_ name: String) -> String {
    let words = Names.normal(name).split(separator: " ").map(String.init)
    for (cat, keys) in keywords where words.contains(where: keys.contains) { return cat }
    return "other"
  }

  private static let sizeWords: Set<String> = ["inch", "in", "cm", "mm", "litre", "liter", "l", "gb", "tb", "ft", "foot", "piece", "pc", "seat", "seater"]

  /// "microwave 2 years, 2 bar stools" gives two rows. A clause that is only an age ("3 years old") sets the age of
  /// the row before it. A leading number is a count unless a size word follows it ("55 inch tv").
  static func parseLine(_ line: String) -> [[String: Any]] {
    var rows: [[String: Any]] = []
    let clauses = line.replacingOccurrences(of: " and ", with: ",").split(separator: ",").map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }
    let ageRe = try! NSRegularExpression(pattern: #"(\d{1,2})\s*(?:years?|yrs?)(?:\s*old)?"#)
    for clause in clauses {
      var text = clause
      var age: Int?
      if let m = ageRe.firstMatch(in: text, range: NSRange(text.startIndex..., in: text)), let r = Range(m.range(at: 1), in: text) {
        age = Int(text[r])
        text = ageRe.stringByReplacingMatches(in: text, range: NSRange(text.startIndex..., in: text), withTemplate: "").trimmingCharacters(in: .whitespaces)
      }
      if text.isEmpty {
        if let age, !rows.isEmpty { rows[rows.count - 1]["age_years"] = age }
        continue
      }
      var qty = 1
      let parts = text.split(separator: " ").map(String.init)
      if let first = parts.first, let n = Int(first), parts.count > 1, !sizeWords.contains(parts[1].lowercased()) {
        qty = n
        text = parts.dropFirst().joined(separator: " ")
      }
      var name = text
      if qty > 1, name.lowercased().hasSuffix("s"), !name.lowercased().hasSuffix("ss") { name = String(name.dropLast()) }
      rows.append(["name": name, "qty": qty, "cat": category(name), "age_years": age as Any? ?? NSNull(), "room": NSNull()])
    }
    return rows
  }

  /// The tool run gives no rows on purpose (a real model would call `add_item`); the guided answer follows. This is
  /// the documented fallback of 5c F2.
  static func f2(line: String, invented: Bool = false) -> [FakeBackend.Step] {
    var rows = parseLine(line)
    // One row the line never names, so the check leaves it out and the screen shows why.
    if invented { rows.append(["name": "diamond ring", "qty": 1, "cat": "jewelry_watches", "age_years": NSNull(), "room": NSNull()]) }
    return [.answer("done", source: .onDevice), .answer(json(["items": rows]), source: .onDevice)]
  }

  static func f3(name: String, state: String?, words: String) -> [FakeBackend.Step] {
    let tidy = words.trimmingCharacters(in: CharacterSet(charactersIn: " .,;"))
    let subject = "The \(name.lowercased())"
    let detail = state.map { " is \($0.lowercased())" } ?? ""
    return [.answer("\(subject)\(detail): \(tidy).", source: .onDevice)]
  }

  static func f6(prompt: String) -> [FakeBackend.Step] {
    let instruction = prompt.components(separatedBy: .newlines).first ?? ""
    let opening = instruction.range(of: ": ").map { String(instruction[$0.upperBound...]) } ?? ""
    return [.answer(opening, source: .onDevice)]
  }

  static func f7(builtin: [AIChecks.BuiltinReminder], onList: [String], shown: [String]) -> [FakeBackend.Step] {
    let taken = Set((onList + shown).map(Names.normal))
    let names = builtin.map(\.name).filter { !taken.contains(Names.normal($0)) }.prefix(6)
    return [.answer(json(["suggestions": Array(names)]), source: .onDevice)]
  }

  static func f8(rows: [(n: Int, name: String, category: String)], source: AnswerSource) -> [FakeBackend.Step] {
    let base: [String: (Int, Int)] = [
      "electronics": (120, 380), "appliances": (60, 180), "furniture": (150, 520), "kitchenware": (20, 70),
      "clothing_shoes": (30, 110), "bedding_linens": (25, 90), "tools_garden": (40, 160), "sports_outdoor": (50, 200),
      "toys_games": (15, 60), "books_media_software": (10, 40), "jewelry_watches": (80, 400), "art_antiques": (60, 300),
      "cash_papers": (0, 0), "food_pantry": (10, 40), "other": (20, 80),
    ]
    let est = rows.map { r -> [String: Any] in
      let (lo, hi) = base[r.category] ?? (20, 80)
      return lo == 0 ? ["n": r.n, "low": NSNull(), "high": NSNull()] : ["n": r.n, "low": lo, "high": hi]
    }
    return [.answer(json(["estimates": est]), source: source, model: source == .inCloud ? "gemini-3.5-flash-lite" : nil)]
  }

  static func f1(roomKind: String) -> [FakeBackend.Step] {
    let items: [[String: Any]] = [
      ["name": "sofa", "qty": 1, "cat": "furniture"], ["name": "floor lamp", "qty": 1, "cat": "furniture"],
      ["name": "55 inch tv", "qty": 1, "cat": "electronics"], ["name": "rug", "qty": 1, "cat": "furniture"],
    ]
    return [.answer(json(["items": items]), source: .inCloud, model: "gemini-3.5-flash-lite")]
  }

  static func bookletQuota(shared: URL) -> (models: String, step: FakeBackend.Step)? {
    let url = shared.appending(path: "fixtures/ai/t22_booklet_429.json")
    guard let data = try? Data(contentsOf: url), let fixture = try? JSONValue(data: data),
          let models = fixture["input"]?["list"]?.arrayValue,
          let error = fixture["answers"]?.arrayValue?.first?["error"],
          let status = error["status"]?.numberValue, let message = error["message"]?.stringValue else { return nil }
    return (models.compactMap(\.stringValue).joined(separator: ","), .http(Int(status), message))
  }

  /// The walkthrough booklet's three rule cards (shared/fixtures/ai/f4_good.json).
  static func f4() -> [FakeBackend.Step] {
    let cards: [[String: Any]] = [
      ["kind": "sub_limit", "title": "Furniture limit", "quote": "For this wording, the total limit for the selected furniture items is USD 500.50.",
       "page": 1, "amount_text": "USD 500.50", "timing_text": NSNull()],
      ["kind": "deadline", "title": "Proof of loss", "quote": "A proof of loss is due within sixty (60) calendar days after the date of loss.",
       "page": 2, "amount_text": NSNull(), "timing_text": "within sixty (60) calendar days"],
      ["kind": "deadline", "title": "Repair report", "quote": "A repair report is due within ten (10) business days after a written request.",
       "page": 3, "amount_text": NSNull(), "timing_text": "within ten (10) business days"],
    ]
    return [.answer(json(["more_possible": false, "cards": cards]), source: .inCloud, model: "gemini-4-hydrogen")]
  }
}
#endif
