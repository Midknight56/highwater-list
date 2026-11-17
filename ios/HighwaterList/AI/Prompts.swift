import Foundation

/// The prompt files of `shared/prompts/`, filled by plain code. One string: the instruction text, a blank line, then
/// the input block. The same string goes to the device and to the cloud (spec 5a).
struct Prompts {
  let shared: URL

  func text(_ name: String) -> String {
    (try? String(contentsOf: shared.appending(path: "prompts/\(name).txt"), encoding: .utf8)) ?? ""
  }

  private func fill(_ name: String, _ values: [String: String]) -> String {
    var t = text(name)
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

  func f3(name: String, state: String, words: String) -> String { fill("f3_note", ["name": name, "damage_state": state, "words": words]) }

  func f6(cause: String, asks: String, estimates: Bool, overLimit: Bool) -> String {
    fill("f6_letter", ["cause": cause, "asks": asks, "yes_or_no": "{yes_or_no}"])
      .replacingOccurrences(of: "Estimates: {yes_or_no}", with: "Estimates: \(estimates ? "yes" : "no")")
      .replacingOccurrences(of: "Some classes are over the policy limit: {yes_or_no}", with: "Some classes are over the policy limit: \(overLimit ? "yes" : "no")")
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
