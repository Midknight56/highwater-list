import FoundationModels
import HighwaterLogic
import HybridKit

/// The per request proposal sink (spec 5c F2). It is an actor, so tool calls that arrive together are handled one at
/// a time. It keeps the rows already accepted, and the same normalized arguments twice in one request return the
/// first proposal id. The tool can only add unconfirmed proposals: it cannot write a store, export, delete or send.
actor ProposalSink {
  private(set) var rows: [AIChecks.CheckedLine] = []
  private var ids: [String: Int] = [:]
  private(set) var cancelled = false

  func cancel() { cancelled = true }

  /// Returns the answer the model hears: "ok", or "rejected: {rule}".
  func offer(_ row: AIChecks.LineRow, line: String, rooms: [AIChecks.RoomRef]) -> String {
    if cancelled { return "rejected: the request was stopped" }
    let key = [Names.normal(row.name), String(row.qty), row.ageYears.map(String.init) ?? "-", (row.room ?? "-").lowercased()].joined(separator: "|")
    if ids[key] != nil { return "ok" }
    switch AIChecks.checkF2(line: line, items: [row], rooms: rooms) {
    case let .ok(checked, _):
      ids[key] = rows.count
      rows.append(contentsOf: checked)
      return "ok"
    case .empty:
      return "rejected: use only words, counts and ages the line states"
    }
  }
}

/// The F2 function the device model calls on iPhone: `add_item`, once for each item the line names.
struct AddItemTool: Tool {
  let line: String
  let rooms: [AIChecks.RoomRef]
  let sink: ProposalSink
  let counter: ToolCallCounter

  let name = "add_item"
  let description = "Adds one item from the typed line to the home contents list."

  @Generable
  struct Arguments {
    @Guide(description: "A short plain item name, with the size or type if the line gives it")
    var name: String
    @Guide(description: "The count in the line, or 1", .range(1...999))
    var qty: Int
    @Guide(description: "The best category from the allowed list", .anyOf(Categories.all))
    var cat: String
    @Guide(description: "The age in whole years if the line gives it, else null", .range(0...99))
    var age_years: Int?
    @Guide(description: "The room if the line names an existing one, else null")
    var room: String?
  }

  func call(arguments a: Arguments) async throws -> String {
    counter.increment()
    return await sink.offer(AIChecks.LineRow(name: a.name, qty: a.qty, cat: a.cat, ageYears: a.age_years, room: a.room), line: line, rooms: rooms)
  }
}
