import Foundation
import HighwaterLogic
import HybridKit
import HybridKitTesting
import Testing
@testable import Highwater_List

struct RecordedDeviceReplayTests {
  // The raw Highwater List F2 and F6 responses, in run and attempt order, from the 26 November device count.
  static let recordings: [String: [[String]]] = {
    let url = Bundle(for: FixtureBundle.self).url(forResource: "RecordedDeviceAnswers", withExtension: "json")!
    return try! JSONDecoder().decode([String: [[String]]].self, from: Data(contentsOf: url))
  }()
  private final class FixtureBundle {}

  struct RecordedLetter: Sendable, CustomTestStringConvertible {
    let run: Int
    let attempt: Int
    let text: String
    var testDescription: String { "run \(run), attempt \(attempt)" }
  }

  static let letters = recordings["F6_letter"]!.enumerated().flatMap { run, answers in
    answers.enumerated().map { attempt, text in RecordedLetter(run: run + 1, attempt: attempt + 1, text: text) }
  }

  @MainActor @Test(arguments: letters)
  func recordedLetterUsesOnlyTheStandardBody(_ recorded: RecordedLetter) async {
    let answer: FakeBackend.Step = .answer(recorded.text, source: .onDevice)
    let r = Rig(steps: [answer, answer], claim: false)
    #expect(r.app.startClaim(lossDate: "2026-10-28", cause: "flood", currency: "USD", places: 2, home: "house"))
    var item = r.add("TV")
    item.priceState = .estimate
    item.estLowMinor = 38000
    item.estHighMinor = 52000
    item.priceOrigin = "cloud_estimate"
    #expect(r.app.saveItem(item))
    #expect(r.app.totals.estimates == 1)
    let asks: [Letter.Ask] = [.advance]
    guard case let .builtin(body) = await r.app.writeLetterDraft(asks: asks) else {
      Issue.record("Recorded answer replaced the standard letter")
      return
    }
    #expect(body == r.app.builtinLetterBody(asks: asks))
    #expect(!r.fake.requests.isEmpty)
  }

  @MainActor @Test(arguments: 1...10)
  func recordedLineKeepsJustTheItem(_ run: Int) async {
    let answer = Self.recordings["F2_line"]![run - 1][0]
    let r = Rig(steps: [.answer("done", source: .onDevice), .answer(answer, source: .onDevice)])
    guard case let .added(rows, _, _, left) = await r.app.submitLine("55 inch tv, 3 years old", roomId: r.living.id) else {
      Issue.record("Expected an item proposal")
      return
    }
    #expect(rows.map(\.name) == [run == 5 ? "55 inch tv" : "tv"])
    #expect(rows.map(\.qty) == [1])
    #expect(rows.compactMap(\.ageYears) == [3])
    #expect(rows.map(\.source) == ["device"] && left.isEmpty)
  }
}
