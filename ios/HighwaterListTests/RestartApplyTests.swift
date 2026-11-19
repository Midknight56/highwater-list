import Foundation
import HighwaterLogic
import HybridKit
import HybridKitTesting
import Testing
@testable import Highwater_List

/// HW-IOS-GAPS 7.15 (row R09, web and Android hw-r09): the app dies after a cloud result is saved and before it is
/// applied. The next start applies it once, signal or not, without a send or a visit to Policy; a second apply adds
/// nothing (the highwater.appliedJobs set).
@MainActor
struct RestartApplyTests {
  let folder = FileManager.default.temporaryDirectory.appending(path: "hw-restart-\(UUID().uuidString)")
  let suite = "hw-restart-\(UUID().uuidString)"

  func model(online: Bool) -> AppModel {
    AppModel(shared: Rig.sharedURL, folder: folder, defaults: UserDefaults(suiteName: suite)!, backend: FakeBackend([], availability: .available),
             online: online, now: { "2026-11-18" })
  }

  /// A claim with one unpriced item, and a finished price job for it whose result was saved but never applied.
  func savedButNotApplied() async throws -> Item {
    let first = model(online: true)
    #expect(first.startClaim(lossDate: "2026-10-28", cause: "hurricane", currency: "USD", places: 2, home: "house"))
    var i = first.makeItem(roomId: first.rooms[0].id, name: "Toaster", qty: 1, category: "appliances", ageYears: 2)
    i.damageState = "damaged"
    #expect(first.saveItem(i))
    let item = try #require(first.item(i.id))
    let rows: [[String: Any]] = [["id": item.id, "name": item.name, "category": item.category, "price_state": item.priceState.rawValue]]
    var job = CloudJob(id: "job-r09", kind: "prices", feature: "F8_price", payload: Rig.json(["rows": rows, "work": "w1"]),
                       deviceId: "d1", now: Date(), approved: true)
    job.status = .done
    job.result = Rig.json(["ranges": [["n": 1, "low": 1200, "high": 3400]], "source": "cloud"])
    try await FileJobStore(url: folder.appending(path: "jobs.json")).save(job)
    return item
  }

  func waitForEstimate(_ app: AppModel, _ id: String) async {
    for _ in 0..<200 where app.item(id)?.priceState != .estimate { try? await Task.sleep(for: .milliseconds(10)) }
  }

  @Test func aSavedResultLandsOnceAtTheNextStartWithNoSignal() async throws {
    let item = try await savedButNotApplied()
    let app = model(online: false)
    await waitForEstimate(app, item.id)
    let landed = try #require(app.item(item.id))
    #expect(landed.priceState == .estimate && landed.estLowMinor == 1200 && landed.estHighMinor == 3400)
    #expect(landed.revision == item.revision + 1)
    await app.applyFinishedJobs()
    #expect(app.item(item.id)?.revision == item.revision + 1)
  }

  @Test func aThirdStartAddsNothing() async throws {
    let item = try await savedButNotApplied()
    let second = model(online: true)
    await waitForEstimate(second, item.id)
    #expect(second.item(item.id)?.revision == item.revision + 1)
    let third = model(online: true)
    try? await Task.sleep(for: .milliseconds(300))
    #expect(third.item(item.id)?.revision == item.revision + 1)
  }
}
