import Foundation
import HybridKit
import HybridKitTesting
import Testing
@testable import Highwater_List

@MainActor
struct JudgePathTests {
  private let line = "55 inch tv, 3 years old"
  private let tv = #"{"name":"tv","qty":1,"cat":"electronics","age_years":3,"room":null}"#

  @Test func typedPreviewMatchesThePromptAndItsBytes() async throws {
    let r = Rig(steps: [.answer("done", source: .inCloud), .answer("{\"items\":[\(tv)]}", source: .inCloud)], availability: .deviceNotEligible)
    r.cloudOn()
    _ = try #require(r.app.addRoom(name: "Upstairs den", kind: "other"))
    guard case let .needsSend(firstPreview) = await r.app.submitLine(line, roomId: r.living.id) else {
      Issue.record("Expected the send preview")
      return
    }
    _ = try #require(r.app.addRoom(name: "Back porch", kind: "other"))
    guard case let .needsSend(request) = await r.app.submitLine(line, roomId: r.living.id, approved: firstPreview) else {
      Issue.record("Changed room names should require a fresh preview")
      return
    }
    #expect(r.fake.requests.isEmpty)
    _ = await r.app.submitLine(line, roomId: r.living.id, approved: request)
    let sent = try #require(r.fake.requests.first?.prompt)
    #expect(request.payload.text == sent)
    #expect(request.payload.text.contains("Upstairs den"))
    #expect(request.payload.text.contains("Back porch"))
    #expect(request.payload.bytes == sent.utf8.count)
    #expect(r.fake.requests.map(\.prompt) == [sent, try #require(request.followUpText)])
  }

  @Test func sendWithoutCheckingTheBoxOnlyApprovesThisLine() async {
    let r = Rig(steps: [.callTools(tv, then: "done", source: .inCloud)], availability: .deviceNotEligible)
    r.cloudOn()
    guard case let .needsSend(request) = await r.app.submitLine(line, roomId: r.living.id),
          case .added = await r.app.submitLine(line, roomId: r.living.id, approved: request) else {
      Issue.record("Expected a preview followed by an approved read")
      return
    }
    #expect(!r.app.consent.textFeatures.contains("F2_line"))
    if case .needsSend = await r.app.submitLine("one lamp", roomId: r.living.id) {} else {
      Issue.record("The next line should ask again")
    }
    #expect(r.fake.requests.count == 1)
    r.app.grantText("F2_line")
    if case .added = await r.app.submitLine("one lamp", roomId: r.living.id) {} else {
      Issue.record("A remembered approval should skip the preview")
    }
    #expect(r.fake.requests.count > 1)
  }

  @Test(arguments: [true, false])
  func unreportedTypedSourceStaysUnknownAfterReload(toolRead: Bool) async throws {
    let steps: [FakeBackend.Step] = toolRead
      ? [.callTools(tv, then: "done", source: .byApp)]
      : [.answer("done", source: .inCloud), .answer("{\"items\":[\(tv)]}", source: .byApp)]
    let r = Rig(steps: steps, availability: .deviceNotEligible)
    r.cloudOn(text: ["F2_line"])
    guard case let .added(rows, _, _, _) = await r.app.submitLine(line, roomId: r.living.id) else {
      Issue.record("Expected typed proposals")
      return
    }
    let row = try #require(rows.first)
    #expect(r.app.chip(for: row) == .unknown)
    #expect(r.app.keep([row.id], damage: "destroyed"))
    r.app.store.load()
    r.app.reload()
    let saved = try #require(r.app.item(row.id))
    #expect(r.app.chip(for: saved) == .unknown && saved.confirmed)
  }

  @Test func walkthroughLoadsAfterStartMyList() throws {
    let r = Rig()
    let claim = try #require(r.app.claim)
    #expect(r.app.loadWalkthrough())
    #expect(r.app.items.count == 24)
    #expect(r.app.claim == claim)
    #expect(r.app.items.allSatisfy { r.app.room($0.roomId) != nil })
    #expect(Set(r.app.items.map(\.roomId)).count == 5 && r.app.totals.documented == 467_800)
    #expect(!r.app.loadWalkthrough())
    let more = try PageTypedOnlyTests().text("HighwaterList/Screens/S19More.swift")
    #expect(!more.contains(".disabled(app.claim != nil)"))
  }

  @Test func releaseBookletPickerOffersTheWalkthrough() throws {
    let booklet = try PageTypedOnlyTests().text("HighwaterList/Screens/S13Booklet.swift")
    let picker = try #require(booklet.components(separatedBy: ".onAppear").first)
    #expect(picker.contains("Button(S.t(\"booklet.use_walkthrough\"))"))
    #expect(!picker.contains("#if DEBUG"))
    let r = Rig()
    let url = Rig.sharedURL.appending(path: "fixtures/walkthrough/policy-wording.pdf")
    #expect(try r.app.analyzeBooklet(url: url).get().pages.count == 3)
  }

  @Test func historyResolvesFeatureNames() throws {
    let screen = try PageTypedOnlyTests().text("HighwaterList/Screens/S21WhatGoesUp.swift")
    #expect(screen.contains("Text(p.featureTitle)"))
    let r = Rig()
    r.app.recordSend(r.app.sendRequest(feature: "F2_line", text: line))
    #expect(r.app.payloads.first?.featureTitle == "Typed line")
    #expect(S.featureTitle("unknown_feature") == "Feature")
  }

  @Test func ledgerUsesPlainWordsForJobFailures() throws {
    let screen = try PageTypedOnlyTests().text("HighwaterList/Screens/S22Ledger.swift")
    #expect(screen.contains("AppModel.jobErrorWords(e)"))
    #expect(AppModel.jobErrorWords(.rateLimited) == "The cloud is busy.")
    #expect(AppModel.jobErrorWords(.serverBusy) == "The cloud is busy.")
    for error in FailureKind.allCases {
      let words = AppModel.jobErrorWords(error)
      #expect(!words.isEmpty && !words.lowercased().contains(error.rawValue))
    }
  }

  @Test func kitchenTestIsIndependentOfPricesAndRoomSuggestions() async {
    let r = Rig(steps: [.answer("A kettle.", source: .onDevice), .answer("A kettle.", source: .inCloud)])
    r.cloudOn()
    let req = r.app.sendRequest(feature: AIService.modelTestFeature, text: S.t("gate.test_prompt"))
    #expect(req.title == "Kitchen model test" && !req.canRemember)
    r.app.recordSend(req)
    #expect(r.app.payloads.first?.featureTitle == req.title)
    _ = await r.app.ai.tryDevice()
    _ = await r.app.ai.tryCloud()
    let entries = await r.app.ai.ledger.store.entries()
    #expect(entries.count == 2 && Set(entries.map(\.feature)).count == 1)
    #expect(entries.allSatisfy { $0.feature != "F8_price" && $0.feature != "F7_room" })
  }

  @Test func photoReviewAsksForDamageBeforeKeepingRows() throws {
    let screen = try PageTypedOnlyTests().text("HighwaterList/Screens/S05Photo.swift")
    let review = try PageTypedOnlyTests().text("HighwaterList/Screens/ItemEditing.swift")
    #expect(screen.contains("ProposalReview(ids: proposalIds)") && screen.contains("photo.review"))
    #expect(review.contains("asking = rows.map(\\.id)") && review.contains("app.keep(a.ids, damage: state)"))
    let r = Rig()
    let rows = r.app.addProposals([("Sofa", 1, "furniture", nil)], roomId: r.living.id, source: "cloud", madeBy: "photo")
    let id = try #require(rows.first?.id)
    #expect(r.app.item(id)?.damageState == nil)
    #expect(r.app.keep([id], damage: "destroyed"))
    #expect(r.app.item(id)?.damageState == "destroyed")
  }

  @Test func quotaLimitedTypedLineIsSavedWithoutQueueing() async {
    let r = Rig(availability: .deviceNotEligible)
    r.cloudOn(text: ["F2_line"])
    r.fake.push(.fail(.rateLimited), .fail(.rateLimited), .fail(.rateLimited))
    guard case let .added(rows, _, note, _) = await r.app.submitLine(line, roomId: r.living.id) else {
      Issue.record("Expected the plain row")
      return
    }
    #expect(rows.map(\.originalWords) == [line] && rows.map(\.source) == ["typed"])
    #expect((try? await r.app.queue.waitingCounts())?.isEmpty == true)
    #expect(note == "The cloud is busy. Your line is saved as one row.")
  }
}
