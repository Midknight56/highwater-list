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
    case note, letter, page

    var path: String { "phone-bank/\(rawValue).json" }
    var feature: String {
      switch self {
      case .note: "F3_note"
      case .letter: "F6_letter"
      case .page: "F5_page"
      }
    }
  }

  static let paths = Set(File.allCases.map(\.path))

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
    if recording.file == .page {
      try #require(recording.error == "policy_refusal")
      try #require(recording.raw.isEmpty)
      let refusal = LanguageModelSession.GenerationError.guardrailViolation(.init(debugDescription: "Policy refusal"))
      let kind = FailureClassifier.classify(refusal)
      #expect(kind == .guardrail)
      steps = [.fail(kind)]
    } else {
      try #require(recording.error == nil)
    }

    let rig = Rig(steps: steps, online: false, claim: recording.file != .page)
    let actual: JSONValue
    switch recording.file {
    case .note: actual = try await note(recording, in: rig)
    case .letter: actual = try await letter(recording, in: rig)
    case .page: actual = await page(recording, in: rig)
    }
    #expect(actual == recording.expected, "\(recording.testDescription)")
    let routes = rig.fake.requests.map(\.route)
    #expect(routes.count == (recording.calls ?? steps.count), "\(recording.testDescription)")
    #expect(routes.allSatisfy { $0 == .device }, "\(recording.testDescription)")
    let features = await rig.app.ai.ledger.store.entries().map(\.feature)
    #expect(features == (routes.isEmpty ? [] : [recording.file.feature]), "\(recording.testDescription)")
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

  private func page(_ recording: Recording, in rig: Rig) async -> JSONValue {
    // The iPhone page is typed. Replay the refusal through the app's router.
    let spec = FeatureSpec(id: recording.file.feature, mode: .onlyOnDevice)
    let result = await rig.app.ai.router.run(spec, prompt: "Read the policy page.")
    #expect(result.failure == .guardrail)
    return result.answer.map { .string($0.value) } ?? .null
  }

  private func source(_ side: SourceChip.Side?) -> JSONValue {
    side.map { .string(String(describing: $0)) } ?? .null
  }

  private func fallbackReason(_ entry: LedgerEntry) -> String? {
    if entry.rejectReason != nil || entry.failure == .badOutput { return "checks" }
    return entry.failure?.rawValue
  }
}
