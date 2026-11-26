import Foundation
import HighwaterLogic
import Testing
@testable import Highwater_List

/// The personal page is typed on iPhone (spec A line 438: "No; typed"; line 1220: F5 "Not offered (typed)"). The screen
/// offers no photo, and no F5 page read code is left behind.
struct PageTypedOnlyTests {
  static let ios = URL(fileURLWithPath: #filePath).deletingLastPathComponent().deletingLastPathComponent()

  func text(_ path: String) throws -> String { try String(contentsOf: Self.ios.appending(path: path), encoding: .utf8) }

  @Test func thePageScreenOffersTypingOnly() throws {
    let page = try text("HighwaterList/Screens/S12Page.swift")
    for word in ["PhotosPicker", "Camera", "camera", "photo", "page_read"] { #expect(!page.contains(word), "S12Page has \(word)") }
  }

  @Test func noF5PageReadCodeIsLeft() throws {
    let checks = try text("HighwaterLogic/Sources/HighwaterLogic/AIChecks.swift")
    for word in ["checkF5", "PageAnswer", "PageForm"] { #expect(!checks.contains(word), "AIChecks has \(word)") }
  }

  @MainActor
  func typedPageSavesTheManuallyEnteredAmounts(_ fixture: AIReplayFixture) throws {
    let r = Rig(availability: .deviceNotEligible)
    r.cloudOn()
    let typed = PersonalPage(insuredName: "Pat Doe", contentsLimitMinor: 4_000_000,
                             deductibleMinor: 100_000, updatedAt: Dates.stamp())
    #expect(r.app.savePage(typed))
    let saved = try #require(r.app.page)
    #expect(saved.contentsLimitMinor.map(Double.init) == fixture.expect["contents_limit_minor"]?.numberValue)
    #expect(saved.deductibleMinor.map(Double.init) == fixture.expect["deductible_minor"]?.numberValue)
    #expect(r.fake.requests.isEmpty && r.app.payloads.isEmpty)
  }
}
