import Foundation
import Testing
@testable import HighwaterLogic

@Suite struct OfferSourcesTests {
  @Test func theSharedFileGivesEveryQuoteAndItsPage() {
    let o = OfferSources(url: sharedURL.appending(path: "rules/offer-sources.json"))
    #expect(o.sources.map(\.id) == ["UP-DB"])
    #expect(o.sources.first?.url.hasPrefix("https://uphelp.org/") == true)
    for key in ["held_back", "flat", "not_cut", "no_schedule"] {
      let text = o.cited(key)
      #expect(text.hasSuffix("(United Policyholders, Depreciation Basics)"), "\(key): \(text)")
      #expect(text.count > 60)
    }
  }

  @Test func aQuoteTheFileDoesNotHoldShowsNothing() {
    let o = OfferSources(url: sharedURL.appending(path: "rules/offer-sources.json"))
    #expect(o.cited("no_such_flag") == "")
    #expect(OfferSources(url: URL(fileURLWithPath: "/no/such/file")).cited("flat") == "")
  }
}
