import Foundation
import HighwaterLogic

/// The prompt files of `shared/prompts/`, filled by plain code. One string: the instruction text, a blank line, then
/// the input block. The same string goes to the device and to the cloud.
struct Prompts {
  let shared: URL
  let openingRules: Letter.OpeningRules?
  let noteRules: AIChecks.NoteRules?

  init(shared: URL) {
    self.shared = shared
    openingRules = Letter.OpeningRules.load(shared: shared)
    noteRules = AIChecks.NoteRules.load(shared: shared)
  }

  func text(_ name: String) -> String {
    (try? String(contentsOf: shared.appending(path: "prompts/\(name).txt"), encoding: .utf8)) ?? ""
  }

  private func fill(_ name: String, _ values: [String: String], omitting line: String? = nil) -> String {
    var t = text(name)
    if let line { t = t.replacingOccurrences(of: line + "\n", with: "") }
    for (k, v) in values { t = t.replacingOccurrences(of: "{\(k)}", with: v) }
    return t.trimmingCharacters(in: .whitespacesAndNewlines)
  }

  private func jsonString(_ s: String) -> String {
    (try? String(data: JSONSerialization.data(withJSONObject: [s], options: []), encoding: .utf8))
      .map { String($0.dropFirst().dropLast()) } ?? "\"\(s)\""
  }

  private func jsonArray(_ a: [String]) -> String {
    (try? String(data: JSONSerialization.data(withJSONObject: a, options: []), encoding: .utf8)) ?? "[]"
  }

  func f1(max: Int, roomKind: String) -> String { fill("f1_photo", ["MAX": String(max), "room_kind": roomKind]) }

  func f2(line: String) -> String { fill("f2_line", ["line": line]) }

  func f2Tool(line: String, rooms: [String]) -> String {
    fill("f2_line_tool", ["line_json_string": jsonString(line), "room_names_json": jsonArray(rooms)])
  }

  struct Line: Equatable {
    var tool: String
    var guided: String
  }

  func line(_ text: String, roomNames: [String]) -> Line {
    Line(tool: f2Tool(line: text, rooms: roomNames), guided: f2(line: text))
  }

  func f3(name: String, state: String?, words: String) -> String {
    fill("f3_note", ["name": name, "damage_state": state ?? "", "words": words],
         omitting: state == nil ? "State: {damage_state}" : nil)
  }

  func f6(cause: String) -> String? {
    openingRules.map { fill("f6_letter", ["cause": $0.causeWord(cause)]) }
  }

  func f7(roomKind: String, names: [String]) -> String { fill("f7_room", ["room_kind": roomKind, "names": names.joined(separator: ", ")]) }

  func f8(country: String?, currency: String, rows: [String]) -> String {
    var t = fill("f8_price", ["currency": currency, "rows": rows.joined(separator: "\n")])
    t = t.replacingOccurrences(of: "{country}", with: country ?? "")
    if country == nil { t = t.replacingOccurrences(of: "ordinary store in ,", with: "ordinary store,") }
    return t
  }

  func f4(pageMap: String) -> String { fill("f4_booklet", ["page_map_json": pageMap]) }
}
