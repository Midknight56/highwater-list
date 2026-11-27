import Foundation
import HighwaterLogic
import HybridKit
import HybridKitTesting
import Testing
@testable import Highwater_List

@MainActor
struct Rig {
  let folder = FileManager.default.temporaryDirectory.appending(path: "hw-tests-\(UUID().uuidString)")
  let defaults = UserDefaults(suiteName: "hw-tests-\(UUID().uuidString)")!
  static let sharedURL = Bundle.main.url(forResource: "shared", withExtension: nil)!
  let fake: FakeBackend
  let app: AppModel

  init(steps: [FakeBackend.Step] = [], availability: DeviceAvailability = .available, online: Bool = true, claim: Bool = true,
       now: String = "2026-11-17", configSource: (any ConfigSource)? = nil, clock: any HybridKit.Clock = SystemClock(),
       backend: (FakeBackend) -> any ModelBackend = { $0 }) {
    let f = FakeBackend(steps, availability: availability)
    fake = f
    app = AppModel(shared: Self.sharedURL, folder: folder, defaults: defaults, backend: backend(f), online: online, now: { now },
                   configSource: configSource, clock: clock)
    if claim { #expect(app.startClaim(lossDate: "2026-10-28", cause: "hurricane", currency: "USD", places: 2, home: "house")) }
  }

  /// Cloud help on with every cloud check passing (age, country, a fresh Remote Config fetch).
  func cloudOn(text: [String] = []) {
    app.consent.cloudHelpOn = true
    app.consent.adult = "yes"
    app.consent.currentCountry = "CA"
    for f in text { if !app.consent.textFeatures.contains(f) { app.consent.textFeatures.append(f) } }
    app.saveConsent()
    app.remoteFresh = true
    app.refreshCloudFlag()
  }

  var living: Room { app.rooms[0] }

  @discardableResult
  func add(_ name: String, qty: Int = 1, price: Int? = nil, room: Room? = nil, age: Int? = 2, category: String = "furniture") -> Item {
    var i = app.makeItem(roomId: (room ?? living).id, name: name, qty: qty, category: category, ageYears: age)
    i.damageState = "damaged"
    if let price { i = app.setTypedPrice(i, minor: price) }
    #expect(app.saveItem(i))
    return app.item(i.id)!
  }

  static func json(_ any: Any) -> String { String(data: try! JSONSerialization.data(withJSONObject: any), encoding: .utf8)! }
}
