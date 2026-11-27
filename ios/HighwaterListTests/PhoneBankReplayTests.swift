import Foundation
import FoundationModels
import HighwaterLogic
import HybridKit
import HybridKitTesting
import Testing
@testable import Highwater_List

@MainActor
struct PhoneBankReplayTests {
  enum File: String, CaseIterable, Sendable {
    case line, note, letter, room, page

    var path: String { "phone-bank/\(rawValue).json" }
    var feature: String {
      switch self {
      case .line: "F2_line"
      case .note: "F3_note"
      case .letter: "F6_letter"
      case .room: "F7_room"
      case .page: "F5_page"
      }
    }
  }

  static let paths = Set(File.allCases.map(\.path))

  @Test func readsGroupedPolicyAmountsAndMarks() throws {
    let checks = try PageAnswerChecks(shared: Rig.sharedURL)
    let answer: JSONValue = .object([
      "insured_name": .string("Marc Roy"), "contents_limit_text": .string("Contenu: 40 000 $"),
      "deductible_text": .string("Franchise: 1 000 $"),
    ])
    let result = checks.check(answer, source: .onDevice, places: 2)
    #expect(result["form"]?["contents_limit_minor"] == .number(4_000_000))
    #expect(result["form"]?["deductible_minor"] == .number(100_000))
    #expect(result["marks"] == .array([.string("insured_name"), .string("contents_limit_minor"), .string("deductible_minor")]))

    for (text, minor) in [("Contents: $20,000", 2_000_000), ("Contents: 40 000", 4_000_000),
                          ("Contents: 40\u{202F}000 €", 4_000_000), ("Contents: 40 000 £", 4_000_000),
                          ("Contents: 40 00 $", nil), ("Contents: 40 0000 $", nil),
                          ("40 000", nil), ("Unit 4 22 King St", nil)] as [(String, Int?)] {
      let answer: JSONValue = .object(["contents_limit_text": .string(text)])
      #expect(checks.check(answer, source: .inCloud, places: 2)["form"]?["contents_limit_minor"]
        == (minor.map { .number(Double($0)) } ?? .null), "\(text)")
    }
  }

  @Test func readsOnlyOneMoneyAmountFromEachPhonePolicyField() throws {
    let checks = try PageAnswerChecks(shared: Rig.sharedURL)
    let cases: [(String, String, Int?, Int?)] = [
      ("contents are covered up to $25,000", "$750 deductible", 2_500_000, 75_000),
      ("Contenido: $30,000", "Deducible: $500", 3_000_000, 50_000),
      ("€20,000", "500 £", 2_000_000, 50_000),
      ("Contenu: 40 000 $", "Franchise: 1 000", 4_000_000, 100_000),
      ("Contents limit: $40,000\nContents limit: $45,000", "$750 or 500", nil, nil),
      ("Coverage A Dwelling 400,000 Coverage C Contents 120,000", "Earthquake deductible 10% Deductible 2,000", nil, nil),
      ("25,000", "750", nil, nil),
      ("Contents: 40 00 $", "All other perils: $1,000", nil, nil),
      ("Dwelling: $320,000", "Wind/hail deductible: $1,000", nil, nil),
      ("Contents", "", nil, nil),
    ]
    for (contents, deductible, limitMinor, deductibleMinor) in cases {
      let answer: JSONValue = .object(["address": .string("Unit 4, $25,000"),
        "contents_limit_text": .string(contents), "deductible_text": .string(deductible)])
      let result = checks.check(answer, source: .onDevice, places: 2)
      #expect(result["form"]?["contents_limit_minor"] == (limitMinor.map { .number(Double($0)) } ?? .null), "\(contents)")
      #expect(result["form"]?["deductible_minor"] == (deductibleMinor.map { .number(Double($0)) } ?? .null), "\(deductible)")
      let marks = ["address", limitMinor.map { _ in "contents_limit_minor" }, deductibleMinor.map { _ in "deductible_minor" }]
        .compactMap { $0 }.map(JSONValue.string)
      #expect(result["marks"] == .array(marks), "\(contents) / \(deductible)")
    }
    let unlabelled: JSONValue = .object(["contents_limit_text": .string("Contents up to $20,000")])
    #expect(checks.check(unlabelled, source: .inCloud, places: 2)["form"]?["contents_limit_minor"] == .null)
  }

  struct Recording: Sendable, CustomTestStringConvertible {
    let file: File
    let index: Int
    let id: String
    let input: JSONValue
    let raw: [String]
    let expected: JSONValue
    let calls: Int?
    let error: String?

    var testDescription: String { "\(file.path)[\(index)] \(id)" }
  }

  static func recordings() throws -> [Recording] {
    try File.allCases.flatMap { file in
      let url = Rig.sharedURL.appending(path: "fixtures/\(file.path)")
      let root = try JSONValue(data: Data(contentsOf: url))
      let cases = try #require(root["cases"]?.arrayValue)
      try #require(!cases.isEmpty, "\(file.path)")
      return try cases.enumerated().map { index, row in
        let raw = try #require(row["raw"]?.arrayValue).map { try #require($0.stringValue) }
        let calls = try row["calls"].map { value in
          try #require(value.numberValue.flatMap { Int(exactly: $0) })
        }
        let error = try row["error"].map { try #require($0.stringValue) }
        return try Recording(file: file, index: index, id: #require(row["id"]?.stringValue),
                             input: #require(row["input"]), raw: raw, expected: #require(row["expect"]),
                             calls: calls, error: error)
      }
    }
  }

  @Test(arguments: try await MainActor.run { try recordings() })
  func replaysPhoneBank(_ recording: Recording) async throws {
    var steps = recording.raw.map { FakeBackend.Step.answer($0, source: .onDevice) }
    if recording.error == "policy_refusal" {
      try #require(recording.file == .page)
      try #require(recording.raw.isEmpty)
      let refusal = LanguageModelSession.GenerationError.guardrailViolation(.init(debugDescription: "Policy refusal"))
      let kind = FailureClassifier.classify(refusal)
      #expect(kind == .guardrail)
      steps = [.fail(kind)]
    } else {
      try #require(recording.error == nil)
    }
    if recording.file == .line {
      // The first iPhone call asks for tool calls. The bank records the guided item arrays.
      steps.insert(.answer("done", source: .onDevice), at: 0)
    }

    let rig = Rig(steps: steps, online: false, claim: recording.file == .note || recording.file == .letter)
    let actual: JSONValue
    switch recording.file {
    case .line: actual = try await line(recording, in: rig)
    case .note: actual = try await note(recording, in: rig)
    case .letter: actual = try await letter(recording, in: rig)
    case .room: actual = try await room(recording, in: rig)
    case .page: actual = try await page(recording, in: rig)
    }
    #expect(actual == recording.expected,
            "\(recording.testDescription): expected \(recording.expected.serialized()), got \(actual.serialized())")
    let routes = rig.fake.requests.map(\.route)
    let expectedCalls = recording.calls.map { $0 + (recording.file == .line ? 1 : 0) } ?? steps.count
    #expect(routes.count == expectedCalls, "\(recording.testDescription)")
    #expect(routes.allSatisfy { $0 == .device }, "\(recording.testDescription)")
    let features = await rig.app.ai.ledger.store.entries().map(\.feature)
    let expectedEntries = expectedCalls == 0 ? 0 : (recording.file == .line ? 2 : 1)
    #expect(features == Array(repeating: recording.file.feature, count: expectedEntries), "\(recording.testDescription)")
  }

  private func line(_ recording: Recording, in rig: Rig) async throws -> JSONValue {
    let text = try #require(recording.input["line"]?.stringValue)
    let out = await rig.app.ai.readLine(text, rooms: [], cloudText: false)
    var rows = out.rows.map { lineRow($0.row, roomID: $0.roomId) }
    let left: [JSONValue] = out.left.map {
      .object(["name": .string($0.name), "qty": .number(Double($0.qty)),
               "age_years": $0.ageYears.map { .number(Double($0)) } ?? .null, "why": .string($0.why.rawValue)])
    }
    var result: [String: JSONValue] = ["side": out.plain == nil ? .string(out.source.rawValue) : .null,
                                     "plain": .bool(out.plain != nil), "left": .array(left)]
    if let plain = out.plain {
      var row = lineRow(plain.row, roomID: nil)
      row["original_words"] = .string(plain.originalWords)
      rows.append(row)
    }
    if let failure = out.failure {
      result["why"] = .string(failure.kind == .badOutput ? "checks" : failure.kind.rawValue)
    }
    result["rows"] = .array(rows.map(JSONValue.object))
    return .object(result)
  }

  private func lineRow(_ row: AIChecks.LineRow, roomID: String?) -> [String: JSONValue] {
    ["name": .string(row.name), "qty": .number(Double(row.qty)), "cat": .string(row.cat),
     "age_years": row.ageYears.map { .number(Double($0)) } ?? .null,
     "room": row.room.map(JSONValue.string) ?? .null, "room_id": roomID.map(JSONValue.string) ?? .null]
  }

  private func room(_ recording: Recording, in rig: Rig) async throws -> JSONValue {
    let kind = try #require(recording.input["room"]?.stringValue)
    let listed = try #require(recording.input["listed"]?.arrayValue).map { try #require($0.stringValue) }
    let out = await rig.app.ai.suggest(roomKind: kind, onList: listed, shown: [], cloudText: false)
    let pills: [JSONValue] = out.pills.map {
      .object(["name": .string($0.name), "source": .string($0.source), "category": .string($0.category)])
    }
    return .object(["pills": .array(pills), "side": source(AppModel.side(out.source, reported: out.reported))])
  }

  private func note(_ recording: Recording, in rig: Rig) async throws -> JSONValue {
    let name = try #require(recording.input["item"]?.stringValue)
    let words = try #require(recording.input["words"]?.stringValue)
    let item = rig.app.makeItem(roomId: rig.living.id, name: name, qty: 1)
    switch await rig.app.writeNote(item: item, words: words) {
    case let .note(text, side):
      return .object(["text": .string(text), "side": source(side)])
    case let .own(text):
      var result: [String: JSONValue] = ["text": .string(text), "side": .null]
      if let entry = await rig.app.ai.ledger.store.entries().last {
        if let why = fallbackReason(entry) {
          result["why"] = .string(why)
        } else if entry.ok, entry.source == .onDevice,
                  let raw = recording.raw.prefix(rig.fake.requests.count).last,
                  case .failed = AIChecks.checkF3(plainAnswer(raw), notes: text, itemName: name,
                                                 rules: rig.app.ai.prompts.noteRules) {
          // The app runs the device wording check after the router has logged the accepted answer.
          result["why"] = .string("checks")
        }
      }
      return .object(result)
    case .needsSend:
      Issue.record("\(recording.testDescription) asked for cloud consent")
      return .null
    }
  }

  private func letter(_ recording: Recording, in rig: Rig) async throws -> JSONValue {
    let cause = try #require(recording.input["cause"]?.stringValue)
    let asks = try #require(recording.input["asks"]?.arrayValue).map { value in
      try #require(value.stringValue.flatMap(Letter.Ask.init(rawValue:)))
    }
    guard case let .bool(estimates)? = recording.input["has_estimates"] else {
      Issue.record("\(recording.testDescription) has no estimate flag")
      return .null
    }
    if estimates {
      var item = rig.add("TV")
      item.priceState = .estimate
      item.estLowMinor = 38000
      item.estHighMinor = 52000
      item.priceOrigin = "cloud_estimate"
      let saved = rig.app.saveItem(item)
      try #require(saved)
    }
    // Letter inputs can contain free-form causes. Claim storage accepts a fixed list.
    var claim = try #require(rig.app.claim)
    claim.cause = cause
    rig.app.claim = claim
    switch await rig.app.writeLetterDraft(asks: asks) {
    case let .draft(body, side, _):
      return .object(["body": .string(body), "side": source(side), "builtin": .bool(false)])
    case let .builtin(body):
      var result: [String: JSONValue] = ["body": .string(body), "side": .null, "builtin": .bool(true)]
      if let entry = await rig.app.ai.ledger.store.entries().last, let why = fallbackReason(entry) {
        result["why"] = .string(why)
      }
      return .object(result)
    case .needsSend:
      Issue.record("\(recording.testDescription) asked for cloud consent")
      return .null
    }
  }

  private func page(_ recording: Recording, in rig: Rig) async throws -> JSONValue {
    // The iPhone page is typed. Replay the recorded answer through the router without a page screen.
    let spec = FeatureSpec(id: recording.file.feature, mode: .onlyOnDevice)
    let bounds = rig.app.ai.bounds
    let result = await rig.app.ai.router.run(spec, prompt: "Read the policy page.") {
      bounds.check(json: $0, "f5_personal_page.schema.json")
    }
    if recording.error == "policy_refusal" {
      #expect(result.failure == .guardrail)
      return result.answer.map { .string($0.value) } ?? .null
    }
    let answer = try #require(result.answer)
    #expect(answer.source == .onDevice)
    let checks = try PageAnswerChecks(shared: rig.app.shared)
    return checks.check(try JSONValue(json: answer.value), source: answer.source, places: 2)
  }

  private func source(_ side: SourceChip.Side?) -> JSONValue {
    side.map { .string(String(describing: $0)) } ?? .null
  }

  private func fallbackReason(_ entry: LedgerEntry) -> String? {
    if entry.rejectReason != nil || entry.failure == .badOutput { return "checks" }
    return entry.failure?.rawValue
  }
}
