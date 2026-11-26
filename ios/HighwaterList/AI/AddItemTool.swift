import Foundation
import FoundationModels
import HighwaterLogic
import HybridKit

/// The per request proposal sink (spec 5c F2). It is an actor, so tool calls that arrive together are handled one at
/// a time. It keeps the rows already accepted, and the same normalized arguments twice in one request return the
/// first proposal id. The tool can only add unconfirmed proposals: it cannot write a store, export, delete or send.
actor ProposalSink {
  private(set) var rows: [AIChecks.CheckedLine] = []
  /// Every row taken, as the model sent it, so the whole answer can be checked against its limits at the end.
  private(set) var taken: [AIChecks.LineRow] = []
  /// Rows the content checks refused, with the reason, so the person is shown them (a valid row is never dropped unseen).
  private(set) var left: [AIChecks.LeftRow] = []
  let bounds: AnswerBounds?

  init(bounds: AnswerBounds? = nil) { self.bounds = bounds }

  /// The rows the model sent, as the shared answer shape, for the limit check.
  static func json(_ rows: [AIChecks.LineRow]) -> String {
    let items: [[String: Any]] = rows.map {
      ["name": $0.name, "qty": $0.qty, "cat": $0.cat, "age_years": $0.ageYears.map { $0 as Any } ?? NSNull(), "room": $0.room.map { $0 as Any } ?? NSNull()]
    }
    let data = (try? JSONSerialization.data(withJSONObject: ["items": items])) ?? Data()
    return String(decoding: data, as: UTF8.self)
  }
  private var ids: [String: Int] = [:]
  private var refusedKeys: Set<String> = []
  private(set) var cancelled = false

  func cancel() { cancelled = true }

  /// Returns the answer the model hears: "ok", or "rejected: {rule}".
  func offer(_ row: AIChecks.LineRow, line: String, rooms: [AIChecks.RoomRef],
             emptyName: NSRegularExpression? = nil) -> String {
    if cancelled { return "rejected: the request was stopped" }
    let key = [Names.normal(row.name), String(row.qty), row.ageYears.map(String.init) ?? "-", (row.room ?? "-").lowercased()].joined(separator: "|")
    if ids[key] != nil { return "ok" }
    if let bounds, case let .fail(rule) = bounds.check(json: Self.json([row]), "f2_line_items.schema.json") { return "rejected: \(rule)" }
    let result = AIChecks.checkF2(line: line, items: [row], rooms: rooms, emptyName: emptyName)
    guard case let .ok(checked, _, _) = result, !checked.isEmpty else {
      // The same refused row offered twice is listed once.
      if refusedKeys.insert(key).inserted { left.append(contentsOf: result.left) }
      if result.left.first?.why == .emptyName { return "rejected: this does not name an item" }
      return "rejected: use only words, counts and ages the line states"
    }
    ids[key] = rows.count
    rows.append(contentsOf: checked)
    taken.append(row)
    return "ok"
  }
}

/// The F2 function the device model calls on iPhone: `add_item`, once for each item the line names.
struct AddItemTool: Tool {
  let line: String
  let rooms: [AIChecks.RoomRef]
  let sink: ProposalSink
  let counter: ToolCallCounter
  let emptyName: NSRegularExpression?

  let name = "add_item"
  let description = "Adds one item from the typed line to the home contents list."

  @Generable
  struct Arguments {
    @Guide(description: "A short plain item name, with the size or type if the line gives it")
    var name: String
    @Guide(description: "The count in the line, or 1")
    var qty: Int
    @Guide(description: "The best category from the allowed list", .anyOf(Categories.all))
    var cat: String
    @Guide(description: "The age in whole years if the line gives it, else null")
    var age_years: Int?
    @Guide(description: "The room if the line names an existing one, else null")
    var room: String?
  }

  func call(arguments a: Arguments) async throws -> String {
    counter.increment()
    return await sink.offer(AIChecks.LineRow(name: a.name, qty: a.qty, cat: a.cat, ageYears: a.age_years, room: a.room),
                            line: line, rooms: rooms, emptyName: emptyName)
  }
}
