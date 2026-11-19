import Foundation
import HighwaterLogic
import HybridKit
import HybridKitTesting
import Testing
@testable import Highwater_List

/// HW-IOS-GAPS 8.10 (R41, web card-edit.spec.ts, Android CardEditTest): a card read from the booklet has a real quote,
/// and the person edits its amount. The quote, its hashes and the booklet's own amount words stay; the edited amount is
/// a separate value, marked as the person's edit before Use this rule, and still marked after it.
@MainActor
struct CardEditTests {
  @Test func anEditedAmountStaysApartFromTheBookletsOwnWords() throws {
    let app = AppModel(shared: Rig.sharedURL, folder: FileManager.default.temporaryDirectory.appending(path: "hw-card-\(UUID().uuidString)"),
                       defaults: UserDefaults(suiteName: "hw-card-\(UUID().uuidString)")!, backend: FakeBackend([]), online: false)
    #expect(app.startClaim(lossDate: "2026-10-28", cause: "hurricane", currency: "USD", places: 2, home: "house"))
    let quote = "Jewelry and watches are covered up to 1,500 dollars for any one loss."
    let src = String(repeating: "a", count: 64)
    let qsha = String(repeating: "b", count: 64)
    let card = RuleCard(id: Dates.newId(), kind: "sub_limit", title: "Jewelry", quote: quote, page: 2, origin: "cloud",
                        sourceId: "00000000-0000-4000-8000-0000000000c1", sourceSha256: src, quoteSha256: qsha, amountText: "1,500 dollars", amountMinor: 150_000, scope: "whole_claim",
                        createdAt: Dates.stamp(), updatedAt: Dates.stamp())
    #expect(app.saveCard(card), "\(app.lastError ?? "")")
    // Each key saves, as the field does.
    for typed in ["2", "20", "200", "2000"] { #expect(app.editCardAmount(try #require(app.cards.first { $0.id == card.id }), text: typed)) }
    let shown = try #require(app.cards.first { $0.id == card.id })
    #expect(shown.edited, "marked as the person's edit while the card is open")
    app.useRule(shown)
    let saved = try #require(app.cards.first { $0.id == card.id })
    #expect(saved.quote == quote && saved.quoteSha256 == qsha && saved.sourceSha256 == src)
    #expect(saved.amountText == "1,500 dollars" && saved.origin == "cloud" && saved.page == 2, "the booklet's own words")
    #expect(saved.amountMinor == 200_000, "the edited value")
    #expect(saved.edited && saved.inUse)
  }

  /// A typed card has no booklet words to keep apart, so a typed amount is not an edit.
  @Test func aTypedCardIsNotMarkedEdited() throws {
    let app = AppModel(shared: Rig.sharedURL, folder: FileManager.default.temporaryDirectory.appending(path: "hw-card-\(UUID().uuidString)"),
                       defaults: UserDefaults(suiteName: "hw-card-\(UUID().uuidString)")!, backend: FakeBackend([]), online: false)
    #expect(app.startClaim(lossDate: "2026-10-28", cause: "hurricane", currency: "USD", places: 2, home: "house"))
    let card = RuleCard(id: Dates.newId(), kind: "sub_limit", title: "Tools", createdAt: Dates.stamp(), updatedAt: Dates.stamp())
    #expect(app.saveCard(card))
    #expect(app.editCardAmount(card, text: "300"))
    #expect(app.cards.first { $0.id == card.id }?.edited == false)
  }
}
