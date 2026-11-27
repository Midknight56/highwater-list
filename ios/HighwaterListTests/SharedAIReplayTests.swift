import Foundation
import HighwaterLogic
import HybridKit
import HybridKitTesting
import Testing
@testable import Highwater_List

struct AIReplayFixture: Sendable {
  struct Answer: Decodable, Sendable {
    struct HTTPError: Decodable, Sendable {
      let status: Int
      let message: String
    }

    let text: String?
    let source: String?
    let deviceError: String?
    let error: HTTPError?

    func step() throws -> FakeBackend.Step {
      if let error { return .http(error.status, error.message) }
      if let deviceError {
        try #require(deviceError == "busy")
        return .fail(.deviceBusy)
      }
      let text = try #require(text)
      let source = try #require(source)
      try #require(["device", "cloud"].contains(source))
      return .answer(text, source: source == "device" ? .onDevice : .inCloud)
    }
  }

  enum File: String, CaseIterable, Sendable, CustomTestStringConvertible {
    case deviceBusy = "device_busy"
    case emptyPhoto = "f1_empty"
    case shortName = "f2_short_name"
    case booklet = "f4_good"
    case personalPage = "f5_good"
    case badQuote = "t02_quote_off"
    case bookletQuota = "t22_booklet_429"
    case priceQuota = "t22_queue_429"
    case stalePrices = "t39_stale_rows"

    var path: String { "ai/\(rawValue).json" }
    var testDescription: String { path }
  }

  let test: String
  let feature: String
  let input: JSONValue
  let answers: [Answer]
  let expect: JSONValue

  static func read(_ file: File, shared: URL) throws -> Self {
    let root = try JSONValue(data: Data(contentsOf: shared.appending(path: "fixtures/\(file.path)")))
    let answers = try #require(root["answers"])
    return try Self(test: #require(root["test"]?.stringValue), feature: #require(root["feature"]?.stringValue),
                    input: #require(root["input"]),
                    answers: JSONDecoder().decode([Answer].self, from: Data(answers.serialized().utf8)),
                    expect: #require(root["expect"]))
  }
}

@MainActor
struct SharedAIReplayTests {
  static let sweepPath = "sweep/highwater-raw.json"
  private final class FixtureBundle {}

  @Test(arguments: AIReplayFixture.File.allCases)
  func replay(_ file: AIReplayFixture.File) async throws {
    let fixture = try AIReplayFixture.read(file, shared: Rig.sharedURL)
    switch file {
    case .deviceBusy, .shortName:
      try await line(fixture, file: file)
    case .emptyPhoto:
      try await emptyPhoto(fixture)
    case .booklet, .badQuote:
      try await booklet(fixture)
    case .personalPage:
      try PageTypedOnlyTests().typedPageSavesTheManuallyEnteredAmounts(fixture)
    case .bookletQuota, .priceQuota:
      try await SharedAIJobReplay.quota(fixture, isBooklet: file == .bookletQuota)
    case .stalePrices:
      try await SharedAIJobReplay.stalePrices(fixture)
    }
  }

  @Test func phoneRepairRecordingsHaveNoHighwaterReads() throws {
    struct Recording: Decodable {
      let name: String
      let schema: String
    }
    let url = try #require(Bundle(for: FixtureBundle.self).url(forResource: "phone-answers", withExtension: "json"))
    let recordings = try JSONDecoder().decode([Recording].self, from: Data(contentsOf: url))
    try #require(!recordings.isEmpty)
    let highwater = recordings.filter { $0.schema.hasPrefix("highwater-list/") }
    #expect(highwater.isEmpty, "Review Highwater List phone answers before enabling repair: \(highwater.map(\.name))")
  }

  private struct SweepFixture: Decodable {
    struct Note: Decodable {
      let id: String
      let item: String?
      let words: String
      let raw: String?
      let refused: Bool?
    }
    struct Opening: Decodable {
      let id: String
      let cause: String
      let raw: String
    }
    let notes: [Note]
    let noteRules: [Note]
    let letters: [Opening]

    @MainActor static func load() throws -> Self {
      let path = Rig.sharedURL.appending(path: "fixtures/\(SharedAIReplayTests.sweepPath)")
      return try JSONDecoder().decode(Self.self, from: Data(contentsOf: path))
    }
  }

  @Test func recordedDamageNotes() async throws {
    let fixture = try SweepFixture.load()
    for note in fixture.notes + fixture.noteRules {
      let steps: [FakeBackend.Step] = note.raw.map { [.answer($0, source: .onDevice)] } ?? []
      let r = Rig(steps: steps)
      let result = await r.app.writeNote(item: r.add(note.item ?? "Item"), words: note.words)
      switch result {
      case let .own(words):
        #expect(note.raw == nil || note.refused == true, "\(note.id)")
        #expect(words == note.words, "\(note.id)")
      case let .note(text, side):
        #expect(note.refused != true && text == note.raw && side == .device, "\(note.id)")
      case .needsSend:
        Issue.record("\(note.id): expected a local result")
      }
      #expect(r.fake.requests.count == (note.raw == nil ? 0 : 1), "\(note.id)")
    }
  }

  @Test func recordedLetterOpenings() async throws {
    for opening in try SweepFixture.load().letters {
      let r = Rig(steps: [.answer(opening.raw, source: .onDevice)], claim: false)
      let cause = r.app.labels.cause[opening.cause] == nil ? "other" : opening.cause
      let started = r.app.startClaim(lossDate: "2026-10-28", cause: cause, currency: "USD", places: 2, home: "house")
      try #require(started, "\(opening.id)")
      guard case let .draft(body, side, _) = await r.app.writeLetterDraft(asks: []) else {
        Issue.record("\(opening.id): expected the recorded opening")
        continue
      }
      #expect(body == opening.raw + "\n\n" + r.app.builtinLetterBody(asks: []))
      #expect(side == .device)
    }
  }

  @Test func cloudDamageNotesUseTheCommonChecks() async {
    let answer = "The lamp is not described in the notes."
    let r = Rig(steps: [.answer(answer, source: .inCloud)], availability: .deviceNotEligible)
    r.cloudOn(text: ["F3_note"])
    guard case let .note(text, side) = await r.app.writeNote(item: r.add("Lamp"), words: "idk") else {
      Issue.record("Expected the checked cloud note")
      return
    }
    #expect(text == answer && side == .cloud)
  }

  @Test func aCloudRewriteThatDropsANumberKeepsTheOriginalNote() async {
    let r = Rig(steps: [.answer("The fridge is damaged.", source: .inCloud)], availability: .deviceNotEligible)
    r.cloudOn(text: ["F3_note"])
    let original = "damaged $400 to fix"
    guard case let .own(text) = await r.app.writeNote(item: r.add("Fridge"), words: original) else {
      Issue.record("Expected the original note")
      return
    }
    #expect(text == original)
    #expect(r.fake.requests.count == 1)
  }

  private func line(_ f: AIReplayFixture, file: AIReplayFixture.File) async throws {
    let raw = try #require(f.input["line"]?.stringValue)
    var steps = try f.answers.map { try $0.step() }
    if file == .shortName {
      // The first iPhone call asks for tool calls. Replay the fixture JSON in the guided-answer call.
      steps.insert(.answer("done", source: .onDevice), at: 0)
    }
    let r = Rig(steps: steps, online: file != .deviceBusy)

    if file == .deviceBusy {
      let outcome = await r.app.ai.readLine(raw, rooms: r.app.roomRefs, cloudText: false)
      #expect(outcome.failure?.kind.rawValue == f.expect["failure"]?.stringValue)
      #expect(outcome.plain?.row.name == f.expect["plain_row"]?.stringValue)
      return
    }

    let outcome = await r.app.submitLine(raw, roomId: r.living.id)
    guard case let .added(rows, _, _, left) = outcome else {
      Issue.record("\(f.test): expected added rows, got \(outcome)")
      return
    }
    if file == .shortName {
      let actualRows = try JSONValue(json: Rig.json(rows.map { [$0.name, $0.qty, $0.ageYears as Any? ?? NSNull()] }))
      let actualLeft = try JSONValue(json: Rig.json(left.map {
        ["name": $0.name, "qty": $0.qty, "age_years": $0.ageYears as Any? ?? NSNull(), "why": $0.why.rawValue]
      }))
      #expect(Double(rows.count) == f.expect["kept"]?.numberValue)
      #expect(actualRows == f.expect["rows"])
      #expect(actualLeft == f.expect["left"])
    }
  }

  private func emptyPhoto(_ f: AIReplayFixture) async throws {
    // F1 uses a reviewed cloud crop on iPhone. Replay the same empty JSON through that route.
    let text = try #require(f.answers.first?.text)
    let r = Rig(steps: [.answer(text, source: .inCloud)])
    r.cloudOn()
    let kind = try #require(f.input["room_kind"]?.stringValue)
    let room = try #require(r.app.addRoom(name: "Replay garage", kind: kind))
    let photo = try r.app.addPhoto(data: AppModel.walkthroughRoomPhoto(), roomId: room.id).get()
    let crop = try #require(r.app.makeCrop(photoId: photo.id, crop: .whole))
    r.app.recordSend(r.app.cropRequest(crop))
    let outcome = await r.app.readCrop(photoId: photo.id, roomId: room.id, crop: crop)
    guard case let .added(rows, _, words, _) = outcome else {
      Issue.record("\(f.test): expected a successful crop read, got \(outcome)")
      return
    }
    #expect(rows.count == f.expect["rows"]?.arrayValue?.count)
    #expect(words == f.expect["words"]?.stringValue)
    #expect(r.fake.requests.map(\.route) == r.app.ai.light.prefix(1).map(Route.cloud))
    #expect(r.app.proposals.isEmpty)
  }

  private func booklet(_ f: AIReplayFixture) async throws {
    let r = Rig(steps: try f.answers.map { try $0.step() })
    r.cloudOn()
    let path = try #require(f.input["pdf"]?.stringValue)
    let pdf = Rig.sharedURL.deletingLastPathComponent().appending(path: path)
    let draft = try r.app.analyzeBooklet(url: pdf).get()
    await r.app.sendBooklet(draft, request: r.app.bookletRequest(draft))
    #expect(r.app.jobs.first?.status == .done)
    let result = try #require(r.app.lastBooklet)
    let words = try #require(f.expect["words"]?.stringValue)
    #expect(Double(result.kept) == f.expect["kept"]?.numberValue)
    #expect(Double(result.dropped) == f.expect["dropped"]?.numberValue)
    #expect(result.words.hasPrefix("\(words)."))
    let answer = try JSONValue(json: #require(f.answers.first?.text))
    let titles = try #require(answer["cards"]?.arrayValue).compactMap { $0["title"]?.stringValue }
    #expect(r.app.cards.map(\.title).sorted() == Array(titles.dropFirst(result.dropped)).sorted())
    if f.expect["dropped"]?.numberValue == 1 {
      #expect(result.left.map(\.title) == [titles[0]])
      #expect(result.left.map(\.why) == [.quote])
    }
  }
}
