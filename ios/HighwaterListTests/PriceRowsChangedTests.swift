import Foundation
import HighwaterLogic
import HybridKit
import HybridKitTesting
import Testing
@testable import Highwater_List

/// HW-IOS-GAPS 7.13 (spec T39; web hw-webprices 9c2f710 applyRanges, Android hw-accept1 5f7c5f1 applyPrices): after a
/// price answer, a range lands only on a row whose name, category and price state did not change during the call. A
/// renamed, recategorised, deleted or newly estimated row keeps what the person did, is counted as changed (not as no
/// price), and S10 says "Some items changed. Review the remaining prices."
@MainActor
struct PriceRowsChangedTests {
  static let answer = Rig.json(["estimates": [["n": 1, "low": 100, "high": 300], ["n": 2, "low": 100, "high": 300],
                                              ["n": 3, "low": 100, "high": 300], ["n": 4, "low": 100, "high": 300]]])

  @Test func rowsChangedDuringTheCallKeepWhatThePersonDid() async {
    let r = Rig(steps: [.slow(.milliseconds(400), .answer(Self.answer, source: .onDevice))])
    let renamed = r.add("Toaster", category: "appliances")
    let deleted = r.add("Kettle", category: "appliances")
    let priced = r.add("Lamp", category: "furniture")
    let same = r.add("Chair", category: "furniture")
    let call = Task { await r.app.suggestPrices(itemIds: [renamed.id, deleted.id, priced.id, same.id]) }
    try? await Task.sleep(for: .milliseconds(100))
    var a = r.app.item(renamed.id)!
    a.name = "Toaster oven"
    #expect(r.app.saveItem(a))
    r.app.deleteItem(r.app.item(deleted.id)!)
    var c = r.app.item(priced.id)!
    c.priceState = .estimate
    c.estLowMinor = 5000
    c.estHighMinor = 7000
    c.priceOrigin = "device_estimate"
    #expect(r.app.saveItem(c))
    guard case let .applied(kept, noPrice, changed, _) = await call.value else { Issue.record("not applied"); return }
    #expect(kept == 1 && noPrice == 0 && changed == 3)
    #expect(r.app.item(renamed.id)?.name == "Toaster oven" && r.app.item(renamed.id)?.priceState == PriceState.none)
    #expect(r.app.item(deleted.id) == nil)
    #expect(r.app.item(priced.id)?.estLowMinor == 5000 && r.app.item(priced.id)?.estHighMinor == 7000)
    #expect(r.app.item(same.id)?.priceState == .estimate && r.app.item(same.id)?.estLowMinor == 10000)
  }

  @Test func theScreenSaysSomeItemsChanged() {
    #expect(PricesScreen.appliedWords(kept: 1, noPrice: 0, changed: 3) == "Some items changed. Review the remaining prices.")
    #expect(PricesScreen.appliedWords(kept: 2, noPrice: 1, changed: 0) == S.t("prices.applied_none", ["n": 2, "m": 1]))
    #expect(PricesScreen.appliedWords(kept: 2, noPrice: 0, changed: 0) == S.t("prices.applied", ["n": 2]))
  }
}

/// The queued price job applies the same rule (web jobs.ts rowHash of name, category and price state).
@MainActor
struct PriceJobRowTests {
  @Test func aQueuedRangeLandsOnlyOnAnUnchangedRow() {
    let r = Rig()
    let item = r.add("Toaster", category: "appliances")
    let asked: [String: Any] = ["id": item.id, "name": "Toaster", "category": "appliances", "price_state": "none"]
    #expect(AppModel.stillAsked(item, asked))
    var renamed = item
    renamed.name = "Toaster oven"
    #expect(!AppModel.stillAsked(renamed, asked))
    var moved = item
    moved.category = "furniture"
    #expect(!AppModel.stillAsked(moved, asked))
    var estimated = item
    estimated.priceState = .estimate
    #expect(!AppModel.stillAsked(estimated, asked))
    var confirmed = item
    confirmed.priceState = .confirmed
    // A job saved before price_state was in its rows: a checked price is still never overwritten.
    #expect(!AppModel.stillAsked(confirmed, ["id": item.id, "name": "Toaster", "category": "appliances"]))
  }
}
