import Foundation
import HighwaterLogic
import HybridKit
import Testing
@testable import Highwater_List

@MainActor
struct ReviewFixtureReplayTests {
  static let paths: Set<String> = ["review/booklet.json", "review/journey.json", "walkthrough/policy-wording.txt"]

  private func read(_ path: String) throws -> JSONValue {
    try JSONValue(data: Data(contentsOf: Rig.sharedURL.appending(path: "fixtures/\(path)")))
  }

  @Test func bookletQuotesMatchTheReviewedPages() throws {
    let fixture = try read("review/booklet.json")
    let pages = try #require(fixture["pages"]?.arrayValue).map {
      SentPage(page: Int(try #require($0["page"]?.numberValue)), text: try #require($0["text"]?.stringValue))
    }
    for card in try #require(fixture["cards"]?.arrayValue) {
      let quote = try #require(card["quote"]?.stringValue)
      let want = try #require(card["expect"])
      let amount = card["amount_text"]?.stringValue
      let timing = card["timing_text"]?.stringValue
      let raw = AIChecks.RawCard(kind: timing == nil ? "sub_limit" : "deadline", title: quote, quote: quote,
                                 amountText: amount, timingText: timing)
      let checked = AIChecks.checkCards([raw], pages: pages)
      if want["found"] == .bool(true) {
        let kept = try #require(checked.kept.first)
        #expect(Double(kept.page) == want["page"]?.numberValue)
        if let amount {
          #expect(Money.parse(amount, places: 2, max: 199_799_998_002_000) == .success(Int(try #require(want["amount_minor"]?.numberValue))))
        }
        if let timing {
          let result = QuoteCheck.timingDays(timing)
          #expect(result.days.map(Double.init) == want["days"]?.numberValue)
          #expect(result.dateMode == want["date_mode"]?.stringValue)
        }
      } else {
        #expect(checked.kept.isEmpty)
        #expect(checked.left.map(\.why) == [.quote])
      }
    }
  }

  @Test func journeyRecordsProduceTheReviewNumbers() throws {
    let fixture = try read("review/journey.json")
    let want = try #require(fixture["expect"])
    let limit = try #require(want["furniture_limit"])
    let clock = try #require(fixture["clock"]?.stringValue)
    let r = Rig(claim: false, now: String(clock.prefix(10)))
    let decoder = JSONDecoder()
    func decode<T: Decodable>(_ type: T.Type, _ value: JSONValue) throws -> T {
      try decoder.decode(type, from: Data(value.serialized().utf8))
    }
    let claim = try decode(Claim.self, #require(fixture["claim"]))
    let rooms = try #require(fixture["rooms"]?.arrayValue).map { try decode(Room.self, $0) }
    let items = try #require(fixture["items"]?.arrayValue).map { try decode(Item.self, $0) }
    let furniture = RuleCard(id: Dates.newId(), kind: "sub_limit", title: "Furniture limit",
                             amountMinor: Int(try #require(limit["amount"]?.numberValue)), scope: "selected_items",
                             itemIds: try #require(limit["item_ids"]?.arrayValue).compactMap(\.stringValue),
                             createdAt: claim.createdAt, updatedAt: claim.updatedAt)
    let proof = RuleCard(id: Dates.newId(), kind: "deadline", title: "Proof of loss", origin: "typed",
                         deadlineTask: "proof_of_loss", dateMode: "calendar_days", days: 60, countsFrom: "loss_date",
                         createdAt: claim.createdAt, updatedAt: claim.updatedAt)
    var records: [(kind: String, id: String, value: any Encodable)] = [("claim", AppModel.claimId, claim)]
    records.append(contentsOf: rooms.map { ("room", $0.id, $0) })
    records.append(contentsOf: items.map { ("item", $0.id, $0) })
    records.append(contentsOf: [("rule_card", furniture.id, furniture), ("rule_card", proof.id, proof)])
    let saved = r.app.commit(records)
    try #require(saved, "\(r.app.lastError ?? "")")
    r.app.useRule(furniture)
    r.app.useRule(proof)
    #expect(Double(r.app.totals.documented) == want["documented"]?.numberValue)
    #expect(Double(r.app.totals.estimated) == want["estimated"]?.numberValue)
    #expect(Double(r.app.totals.items) == want["rows"]?.numberValue)
    #expect(Double(r.app.rooms.count) == want["rooms"]?.numberValue)
    #expect(Double(r.app.confirmedItems.reduce(0) { $0 + $1.qty }) == want["units"]?.numberValue)

    let offer = OfferCheck.summary(r.app.confirmedItems)
    let sofa = try #require(offer.rows.first(where: { $0.id == items.first?.id }))
    #expect(Double(sofa.offer.cut) == want["sofa_offer"]?["difference"]?.numberValue)
    #expect(sofa.offer.cutPctText == want["sofa_offer"]?["cut_pct"]?.stringValue)
    #expect(JSONValue.bool(offer.flat) == want["flat_flag"])
    let listed = try #require(r.app.limits.first?.result)
    #expect(Double(listed.listed) == limit["listed"]?.numberValue)
    #expect(Double(listed.status.diff) == limit["over"]?.numberValue)
    #expect(listed.status.kind == .over)
    #expect(r.app.dues.first?.due.due == want["proof_due"]?.stringValue)
  }

  @Test func walkthroughPDFMatchesTheBundledSourceText() throws {
    let wording = try String(contentsOf: Rig.sharedURL.appending(path: "fixtures/walkthrough/policy-wording.txt"), encoding: .utf8)
    let expectedPages = wording.components(separatedBy: "\n\n").filter { !$0.isEmpty }
    let draft = try Rig().app.analyzeBooklet(url: PolicyExportTests.booklet).get()
    #expect(draft.selected.count == expectedPages.count)
    for (page, expected) in zip(draft.selected, expectedPages) {
      #expect(QuoteCheck.norm(page.text) == QuoteCheck.norm(expected))
    }
  }
}
