import Foundation
import HighwaterLogic
import HybridKit
import HybridKitTesting
import Testing
@testable import Highwater_List

@MainActor
struct ReadModelGateTests {
  enum Screen: String, CaseIterable {
    case photo = "S05Photo"
    case line = "S06Line"
    case note = "S07Item"
    case reminders = "S09WhatElse"
    case page = "S12Page"
    case letter = "S15Send"
    case gate = "S20Gate"
  }

  @Test(arguments: Screen.allCases, [true, false])
  func missingModelKeepsTheReadAndOffersTypingWhenNeeded(_ screen: Screen, cloudOpen: Bool) async throws {
    let r = Rig(steps: [.answer("{\"items\":[]}", source: .inCloud)], availability: .deviceNotEligible)
    if cloudOpen { r.cloudOn() }
    let source = try PageTypedOnlyTests().text("HighwaterList/Screens/\(screen.rawValue).swift")
    #expect(source.contains("ReadModelCard("), "\(screen) uses the read card")
    let cloudCanRead = screen != .page && cloudOpen
    #expect(ReadModelCard.isVisible(model: r.app.gateState, cloudCanRead: cloudCanRead) == !cloudCanRead)
    #expect(!ReadModelCard.isVisible(model: .ready, cloudCanRead: cloudCanRead))
    switch screen {
    case .photo:
      #expect(r.app.cloudPhotoOffered == cloudOpen)
      let photo = try r.app.addPhoto(data: AppModel.walkthroughRoomPhoto(), roomId: r.living.id).get()
      let crop = try #require(r.app.makeCrop(photoId: photo.id, crop: .whole))
      if cloudOpen {
        let request = r.app.cropRequest(crop)
        #expect(request.feature == "F1_photo" && request.needsCrop)
        #expect(r.fake.requests.isEmpty)
        r.app.recordSend(request)
        guard case .added = await r.app.readCrop(photoId: photo.id, roomId: r.living.id, crop: crop) else {
          Issue.record("The approved crop should be read")
          return
        }
        #expect(r.fake.requests.count == 1)
      } else {
        guard case let .added(rows, _, note, _) = await r.app.readCrop(photoId: photo.id, roomId: r.living.id, crop: crop) else {
          Issue.record("An unavailable read should leave the photo saved without a refusal")
          return
        }
        #expect(rows.isEmpty && note == nil)
        #expect(r.app.photo(photo.id)?.sharedCrop != true)
        #expect(r.fake.requests.isEmpty)
      }
    case .line:
      switch await r.app.submitLine("sofa", roomId: r.living.id) {
      case let .needsSend(req): #expect(cloudOpen && req.feature == "F2_line")
      case let .added(rows, _, note, _): #expect(!cloudOpen && rows.map(\.name) == ["sofa"] && note == nil)
      case .failed: Issue.record("The line should stay usable")
      }
      #expect(r.fake.requests.isEmpty)
    case .note:
      let item = r.add("Sofa")
      switch await r.app.writeNote(item: item, words: "wet cushion") {
      case let .needsSend(req): #expect(cloudOpen && req.feature == "F3_note")
      case let .own(words): #expect(!cloudOpen && words == "wet cushion")
      case .note: Issue.record("No model has written a note")
      }
      #expect(r.fake.requests.isEmpty)
    case .reminders:
      let suggestions = await r.app.suggest(roomId: r.living.id)
      #expect(suggestions.needsSend?.feature == (cloudOpen ? "F7_room" : nil))
      if !cloudOpen { #expect(!suggestions.pills.isEmpty) }
      #expect(r.fake.requests.isEmpty)
    case .page:
      #expect(r.app.savePage(PersonalPage(insuredName: "Pat Doe", contentsLimitMinor: 4000000, updatedAt: Dates.stamp())))
      #expect(r.app.page?.contentsLimitMinor == 4000000)
      #expect(r.fake.requests.isEmpty)
    case .letter:
      switch await r.app.writeLetterDraft(asks: []) {
      case let .needsSend(req): #expect(cloudOpen && req.feature == "F6_letter")
      case let .builtin(body): #expect(!cloudOpen && body == r.app.builtinLetterBody(asks: []))
      case .draft: Issue.record("No model has written a draft")
      }
      #expect(r.fake.requests.isEmpty)
    case .gate:
      #expect((r.app.cloudBlock(text: "") == nil) == cloudOpen)
      #expect(!r.app.ai.gate.isReady)
      #expect(r.fake.requests.isEmpty)
    }
  }
}

@MainActor
struct LineAndNoteCarryTests {
  @Test func recordedGarageAnswerWithFourRows() async throws {
    try await expectNoGarageDamage([
      "was", "damaged", "in", "garage",
    ])
  }

  @Test func recordedGarageAnswerWithTwoRows() async throws {
    try await expectNoGarageDamage(["damaged", "garage"])
  }

  private func expectNoGarageDamage(_ names: [String]) async throws {
    let answer = Self.lineAnswer(names)
    let r = Rig(steps: [.answer("done", source: .onDevice), .answer(answer, source: .onDevice)])
    guard case let .added(rows, _, note, left) = await r.app.submitLine("nothing was damaged in the garage", roomId: r.living.id) else {
      Issue.record("Expected a completed read")
      return
    }
    #expect(note == S.t("line.none"))
    #expect(rows.isEmpty && r.app.proposals.isEmpty)
    #expect(left.isEmpty)
    #expect(r.fake.requests.count == 2)
  }

  @Test(arguments: [true, false])
  func garageAnswerWithoutNegationUsesTheNoReadPath(_ tool: Bool) async {
    let line = "damaged in the garage"
    let answer = FakeBackend.Step.answer(Self.lineAnswer(["damaged", "garage"]), source: .onDevice)
    let first: FakeBackend.Step = tool
      ? .callTools(Rig.json(Self.lineRow("garage")), then: "done", source: .onDevice)
      : .answer("done", source: .onDevice)
    let r = Rig(steps: [first, answer, answer])
    guard case let .added(rows, _, note, left) = await r.app.submitLine(line, roomId: r.living.id) else {
      Issue.record("Expected the no read fallback")
      return
    }
    #expect(note == S.t("line.error"))
    #expect(rows.map(\.name) == [line] && rows.map(\.originalWords) == [line])
    #expect(left.isEmpty)
  }

  private static func lineRow(_ name: String) -> [String: Any] {
    ["name": name, "qty": 1, "cat": "other", "age_years": NSNull(), "room": NSNull()]
  }

  private static func lineAnswer(_ names: [String]) -> String {
    Rig.json(["items": names.map(lineRow)])
  }

  @Test(arguments: [true, false])
  func onlyNonItemAnswersKeepTheLineWithoutAProposal(_ tool: Bool) async throws {
    let row: [String: Any] = ["name": "nothing", "qty": 1, "cat": "other", "age_years": NSNull(), "room": NSNull()]
    let steps: [FakeBackend.Step] = tool
      ? [.callTools(Rig.json(row), then: "done", source: .onDevice)]
      : [.answer("done", source: .onDevice), .answer(Rig.json(["items": [row]]), source: .onDevice)]
    let r = Rig(steps: steps)
    guard case let .added(rows, _, note, left) = await r.app.submitLine("nothing was damaged", roomId: r.living.id) else {
      Issue.record("Expected a completed read")
      return
    }
    #expect(rows.isEmpty && r.app.proposals.isEmpty)
    #expect(left.isEmpty && note == S.t("line.none"))
    #expect(r.fake.requests.count == (tool ? 1 : 2))
  }

  @Test(arguments: [AnswerSource.onDevice, .inCloud])
  func anEmptyArrayForANoLossLineUsesTheReportedSource(_ source: AnswerSource) async {
    let line = "nothing was damaged"
    let empty = FakeBackend.Step.answer("{\"items\":[]}", source: source)
    let r = Rig(steps: [.answer("done", source: .onDevice), empty])
    guard case let .added(rows, _, note, left) = await r.app.submitLine(line, roomId: r.living.id) else {
      Issue.record("Expected a completed read")
      return
    }
    if source == .onDevice {
      #expect(rows.isEmpty && r.app.proposals.isEmpty)
      #expect(note == S.t("line.none"))
    } else {
      #expect(rows.map(\.originalWords) == [line])
      #expect(note == S.t("line.error"))
    }
    #expect(left.isEmpty)
    #expect(r.fake.requests.count == 2)
  }

  @Test func noDamageWordsSkipTheModelAndConsent() async {
    let r = Rig(availability: .deviceNotEligible)
    r.cloudOn()
    guard case let .own(words) = await r.app.writeNote(item: r.add("Bike"), words: "fine, no damage") else {
      Issue.record("Expected the person's words without a consent sheet")
      return
    }
    #expect(words == "fine, no damage" && r.fake.requests.isEmpty)
  }

  @Test func thePromptLeavesOutAnUnsetDamageState() async throws {
    let r = Rig(steps: [.answer("The cushion was wet.", source: .onDevice)])
    var item = r.add("Sofa")
    item.damageState = nil
    _ = await r.app.writeNote(item: item, words: "wet cushion")
    let prompt = try #require(r.fake.requests.first?.prompt)
    #expect(!prompt.contains("State:"))
    #expect(prompt.contains("Notes: wet cushion"))
  }
}
