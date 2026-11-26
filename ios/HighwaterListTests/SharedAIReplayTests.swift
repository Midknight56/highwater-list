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
    case roomPrompts = "f7_good"
    case plainRow = "no_name_plain_row"
    case missingName = "t01_no_name"
    case badQuote = "t02_quote_off"
    case bookletQuota = "t22_booklet_429"
    case priceQuota = "t22_queue_429"
    case cloudChip = "t35_chip_truth"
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
  @Test(arguments: AIReplayFixture.File.allCases)
  func replay(_ file: AIReplayFixture.File) async throws {
    let fixture = try AIReplayFixture.read(file, shared: Rig.sharedURL)
    switch file {
    case .deviceBusy, .shortName, .plainRow, .missingName, .cloudChip:
      try await line(fixture, file: file)
    case .emptyPhoto:
      try await emptyPhoto(fixture)
    case .booklet, .badQuote:
      try await booklet(fixture)
    case .personalPage:
      Issue.record("\(fixture.test): expected contents limit \(fixture.expect["contents_limit_minor"]!.serialized()), deductible \(fixture.expect["deductible_minor"]!.serialized()) and \(fixture.expect["marks"]!.serialized()) review marks. iPhone S12 is typed only and has no F5 reader.")
    case .roomPrompts:
      try await roomPrompts(fixture)
    case .bookletQuota, .priceQuota:
      try await SharedAIJobReplay.quota(fixture, isBooklet: file == .bookletQuota)
    case .stalePrices:
      try await SharedAIJobReplay.stalePrices(fixture)
    }
  }

  private func line(_ f: AIReplayFixture, file: AIReplayFixture.File) async throws {
    let raw = try #require(f.input["line"]?.stringValue)
    let preferDevice = f.input["mode"]?.stringValue == "prefer_on_device"
    var steps = try f.answers.map { try $0.step() }
    if file == .shortName {
      // The first iPhone call asks for tool calls. Replay the fixture JSON in the guided-answer call.
      steps.insert(.answer("done", source: .onDevice), at: 0)
    }
    if file == .cloudChip {
      // F2 on iPhone accepts the single fixture row through add_item on the first call.
      let text = try #require(f.answers.first?.text)
      let items = try #require(JSONValue(json: text)["items"]?.arrayValue)
      try #require(items.count == 1)
      steps = [.callTools(items[0].serialized(), then: "done", source: .inCloud)]
    }
    let r = Rig(steps: steps, online: file != .deviceBusy)
    if preferDevice { r.cloudOn(text: ["F2_line"]) }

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
    if let plain = f.expect["plain_row"]?.stringValue {
      #expect(rows.map(\.name) == [plain])
      #expect(rows.map(\.source) == ["typed"])
      #expect(rows.first?.originalWords == raw)
    }
    if file == .missingName {
      let retries = try #require(f.expect["retries"]?.numberValue)
      let count = try #require(f.expect["rejected"]?.numberValue)
      let reason = try #require(f.expect["reason"]?.stringValue)
      let rejected = await r.app.ai.ledger.store.entries().filter { $0.feature == "F2_line" && !$0.ok }
      #expect(Double(r.fake.requests.count - 1) == retries)
      #expect(Double(rejected.count) == count)
      #expect(rejected.map(\.rejectReason) == Array(repeating: reason, count: Int(count)))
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
    if file == .cloudChip {
      let source = try #require(rows.first?.source)
      #expect(rows.map(\.name) == [raw])
      let firstModel = try #require(r.app.ai.light.first)
      #expect(r.fake.requests.map(\.route) == [.deviceThenCloud(firstModel)])
      #expect(AppModel.chip(for: source) == .cloud)
      #expect(S.t("chip.\(source)") == f.expect["chip"]?.stringValue)
      let used = await r.app.ai.ledger.store.entries().filter { $0.feature == "F2_line" && $0.ok }
      let ledgerSide = try #require(f.expect["ledger"]?.stringValue)
      #expect(used.map { AppModel.sourceWord($0.source) } == [ledgerSide])
    }
  }

  private func emptyPhoto(_ f: AIReplayFixture) async throws {
    let r = Rig(steps: try f.answers.map { try $0.step() })
    let kind = try #require(f.input["room_kind"]?.stringValue)
    let room = try #require(r.app.addRoom(name: "Replay garage", kind: kind))
    let photo = try r.app.addPhoto(data: AppModel.walkthroughRoomPhoto(), roomId: room.id).get()
    let crop = try #require(r.app.makeCrop(photoId: photo.id, crop: .whole))
    let outcome = await r.app.readCrop(photoId: photo.id, roomId: room.id, crop: crop)
    guard case let .added(rows, _, words, _) = outcome else {
      Issue.record("\(f.test): expected \(f.expect["rows"]!.serialized()) and \(f.expect["words"]!.serialized()) on device, got \(outcome). iPhone F1 requires cloud consent.")
      return
    }
    #expect(rows.count == f.expect["rows"]?.arrayValue?.count)
    #expect(words == f.expect["words"]?.stringValue)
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

  private func roomPrompts(_ f: AIReplayFixture) async throws {
    let r = Rig(steps: try f.answers.map { try $0.step() })
    let kind = try #require(f.input["room_kind"]?.stringValue)
    let room = try #require(r.app.addRoom(name: "Replay bathroom", kind: kind))
    for name in try #require(f.input["names"]?.arrayValue) {
      r.add(try #require(name.stringValue), room: room)
    }
    let result = await r.app.suggest(roomId: room.id)
    #expect(Double(result.pills.count) == f.expect["shown"]?.numberValue)
    #expect(result.side == .device)
    let answer = try JSONValue(json: #require(f.answers.first?.text))
    #expect(result.pills.map(\.name) == answer["suggestions"]?.arrayValue?.compactMap(\.stringValue))
  }
}
