import Foundation
import FoundationModels
import HighwaterLogic
import HybridKit

/// The per request proposal sink (spec 5c F2). It is an actor, so tool calls that arrive together are handled one at
/// a time. It keeps one proposal per checked item in each room. The tool can only add unconfirmed proposals.
actor ProposalSink {
  private(set) var rows: [AIChecks.CheckedLine] = []
  /// Distinct checked proposals as the model sent them, before merging, for the whole answer's limits.
  private(set) var taken: [AIChecks.LineRow] = []
  /// Rows the content checks refused, with the reason, so the person is shown them (a valid row is never dropped unseen).
  private(set) var left: [AIChecks.LeftRow] = []
  private(set) var hadInvalidRow = false
  let bounds: AnswerBounds?

  init(bounds: AnswerBounds? = nil) { self.bounds = bounds }

  /// After this many refused offers the tool ends the read: a greedy device model repeats a refused row until the time
  /// limit ("I had about a dozen books" offered books x 12 for 92 s, iPhone 16 Plus, 28 Nov).
  static let refusalLimit = 3

  /// The rows the model sent, as the shared answer shape, for the limit check.
  static func json(_ rows: [AIChecks.LineRow]) -> String {
    let items: [[String: Any]] = rows.map {
      ["name": $0.name, "qty": $0.qty, "cat": $0.cat, "age_years": $0.ageYears.map { $0 as Any } ?? NSNull(), "room": $0.room.map { $0 as Any } ?? NSNull()]
    }
    let data = (try? JSONSerialization.data(withJSONObject: ["items": items])) ?? Data()
    return String(decoding: data, as: UTF8.self)
  }
  private var acceptedKeys: Set<String> = []
  private var refusedKeys: Set<String> = []
  private(set) var cancelled = false
  private(set) var refusals = 0

  func cancel() { cancelled = true }

  private func key(for row: AIChecks.LineRow) -> String {
    [Names.normal(row.name), String(row.qty), row.ageYears.map(String.init) ?? "-", (row.room ?? "-").lowercased()].joined(separator: "|")
  }

  /// Returns the answer the model hears: "ok", or "rejected: {rule}".
  func offer(_ row: AIChecks.LineRow, line: String, rooms: [AIChecks.RoomRef],
             emptyName: NSRegularExpression? = nil) -> String {
    if cancelled { return "rejected: the request was stopped" }
    if let bounds, case let .fail(rule) = bounds.check(json: Self.json([row]), "f2_line_items.schema.json") {
      hadInvalidRow = true
      refusals += 1
      return "rejected: \(rule)"
    }
    let result = AIChecks.checkF2(line: line, items: [row], rooms: rooms, emptyName: emptyName)
    guard case let .ok(checked, _, _) = result else {
      // The same refused row offered twice is listed once.
      if refusedKeys.insert(key(for: row)).inserted { left.append(contentsOf: result.left) }
      refusals += 1
      return "rejected: use only words, counts and ages the line states"
    }
    guard acceptedKeys.insert(key(for: checked.first?.row ?? row)).inserted else { return "ok" }
    taken.append(row)

    if let proposal = checked.first, let index = rows.firstIndex(where: { accepted in
      Names.normal(accepted.row.name) == Names.normal(proposal.row.name)
        && accepted.row.qty == proposal.row.qty
        && accepted.row.cat == proposal.row.cat
        && (accepted.row.ageYears == nil || proposal.row.ageYears == nil || accepted.row.ageYears == proposal.row.ageYears)
        && (accepted.roomId == nil || proposal.roomId == nil || accepted.roomId == proposal.roomId)
    }) {
      let accepted = rows[index].row
      var merged = accepted
      merged.ageYears = accepted.ageYears ?? proposal.row.ageYears
      merged.room = accepted.room ?? proposal.row.room
      if merged == accepted { return "ok" }
      if case let .ok(checkedMerge, _, _) = AIChecks.checkF2(line: line, items: [merged], rooms: rooms, emptyName: emptyName),
         let mergedProposal = checkedMerge.first {
        rows[index] = mergedProposal
        return "ok"
      }
    }
    rows.append(contentsOf: checked)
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
    let reply = await sink.offer(AIChecks.LineRow(name: a.name, qty: a.qty, cat: a.cat, ageYears: a.age_years, room: a.room),
                                 line: line, rooms: rooms, emptyName: emptyName)
    if await sink.refusals >= ProposalSink.refusalLimit {
      throw HybridError(.badOutput, "add_item refused \(ProposalSink.refusalLimit) offers")
    }
    return reply
  }
}
