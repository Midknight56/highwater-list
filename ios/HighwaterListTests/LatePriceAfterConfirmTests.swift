import Foundation
import HighwaterLogic
import HybridKit
import HybridKitTesting
import Testing
@testable import Highwater_List

/// HW-IOS-GAPS 8.2, row R12 (web confirmed-price.test.ts, Android AcceptanceRowsTest r12): a price range comes back
/// after the person confirmed a price. Their price stays, and the late range is skipped.
@MainActor
struct LatePriceAfterConfirmTests {
  let folder = FileManager.default.temporaryDirectory.appending(path: "hw-r12-\(UUID().uuidString)")
  let suite = "hw-r12-\(UUID().uuidString)"

  func model() -> AppModel {
    AppModel(shared: Rig.sharedURL, folder: folder, defaults: UserDefaults(suiteName: suite)!, backend: FakeBackend([], availability: .available),
             online: false, now: { "2026-11-19" })
  }

  @Test func aLateRangeAfterAConfirmedPriceIsSkipped() async throws {
    let app = model()
    #expect(app.startClaim(lossDate: "2026-10-28", cause: "hurricane", currency: "USD", places: 2, home: "house"))
    var i = app.makeItem(roomId: app.rooms[0].id, name: "Toaster", qty: 1, category: "appliances", ageYears: 2)
    i.damageState = "damaged"
    #expect(app.saveItem(i))
    let asked = try #require(app.item(i.id))
    let rows: [[String: Any]] = [["id": asked.id, "name": asked.name, "category": asked.category, "price_state": asked.priceState.rawValue]]
    var job = CloudJob(id: "job-r12", kind: "prices", feature: "F8_price", payload: Rig.json(["rows": rows, "work": "w1"]),
                       deviceId: app.prefs.deviceId, now: Date(), approved: true)
    job.status = .done
    job.result = Rig.json(["ranges": [["n": 1, "low": 2000, "high": 4000]], "source": "cloud"])

    // The person confirms 125.00 before the answer lands.
    var confirmed = asked
    confirmed.priceState = .confirmed
    confirmed.unitPriceMinor = 12500
    confirmed.priceOrigin = "typed"
    confirmed.priceChecked = true
    #expect(app.saveItem(confirmed), "\(app.lastError ?? "")")
    try await app.jobStore.save(job)
    await app.refreshJobs()
    await app.applyFinishedJobs()

    let now = try #require(app.item(i.id))
    #expect(now.priceState == .confirmed && now.unitPriceMinor == 12500, "\(now.priceState) \(String(describing: now.unitPriceMinor))")
    #expect(now.estLowMinor == nil && now.estHighMinor == nil)
  }
}
