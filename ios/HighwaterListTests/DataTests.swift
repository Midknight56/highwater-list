import Foundation
import HighwaterLogic
import HybridKit
import HybridKitTesting
import Testing
@testable import Highwater_List

@MainActor
struct DataTests {
  @Test func nextTryNamesTheDayOnlyWhenItIsNotToday() {
    var calendar = Calendar(identifier: .gregorian)
    calendar.timeZone = TimeZone(identifier: "America/New_York")!
    let f = ISO8601DateFormatter()
    f.timeZone = calendar.timeZone
    let now = f.date(from: "2026-11-25T10:00:00-05:00")!
    #expect(Dates.nextTry(f.date(from: "2026-11-25T10:23:00-05:00")!, now: now, calendar: calendar) == "10:23 AM")
    #expect(Dates.nextTry(f.date(from: "2026-11-26T10:23:00-05:00")!, now: now, calendar: calendar) == "Thu 10:23 AM")
    let justAfterMidnight = f.date(from: "2026-11-26T00:02:00-05:00")!
    #expect(Dates.nextTry(f.date(from: "2026-11-26T00:23:00-05:00")!, now: justAfterMidnight, calendar: calendar) == "12:23 AM")
  }

  @Test func firstRunMakesTheClaimAtTheFixedIdAndSixRooms() {
    let r = Rig()
    #expect(r.app.claim?.id == AppModel.claimId)
    #expect(r.app.rooms.map(\.name) == ["Living room", "Kitchen", "Bedroom", "Bathroom", "Garage", "Other"])
  }

  @Test func aLossDateInTheFutureIsRefused() {
    let r = Rig(claim: false)
    #expect(!r.app.startClaim(lossDate: "2026-11-18", cause: "flood", currency: "USD", places: 2, home: "house"))
    #expect(r.app.claimErrors(lossDate: "2026-11-18", currency: "USD", places: 2)["date"] == "Pick a date that is today or earlier")
    #expect(r.app.claim == nil)
  }

  @Test func recordsSurviveARestart() {
    let r = Rig()
    r.add("Sofa", price: 45000)
    let again = AppModel(shared: Rig.sharedURL, folder: r.app.folder, defaults: r.defaults, backend: FakeBackend(), online: true)
    #expect(again.items.map(\.name) == ["Sofa"])
    #expect(again.claim?.id == AppModel.claimId)
  }

  @Test func theStoreRefusesARecordTheSchemaRejects() {
    let r = Rig()
    var bad = r.app.makeItem(roomId: r.living.id, name: "Sofa")
    bad.qty = 0
    #expect(!r.app.commit([("item", bad.id, bad)]))
    #expect(r.app.items.isEmpty)
    #expect(r.app.lastError?.contains("qty") == true)
  }

  @Test func theWorkSchemaAcceptsAGoodRecordAndRefusesBadOnes() throws {
    let g = try #require(Schemas.load(shared: Rig.sharedURL)["work.schema.json"])
    let hex64 = String(repeating: "a", count: 64)
    let id = "11111111-2222-4333-8444-555555555555"
    func record(_ edit: (inout [String: JSONValue]) -> Void = { _ in }) -> JSONValue {
      var o: [String: JSONValue] = [
        "schema_version": .number(1), "id": .string(id), "owner_key": .string("device"), "claim_id": .string(id),
        "feature": .string("F8_price"), "phase": .string("queued"), "prompt_version": .number(1), "payload_sha256": .string(hex64),
        "payload_file": .string("work/\(id)/payload.json"), "target_hashes": .object([id: .string(hex64)]), "consent_hash": .null,
        "attempts": .number(0), "next_try_at": .null, "result_file": .null, "apply_cursor": .number(0), "cancelled": .bool(false),
      ]
      edit(&o)
      return .object(o)
    }
    #expect(g.validate(record()).isEmpty)
    #expect(g.validate(record { $0["target_hashes"] = .object([:]) }).isEmpty)
    #expect(!g.validate(record { $0["target_hashes"] = .object([id: .string("not a hash")]) }).isEmpty)
    #expect(!g.validate(record { $0["target_hashes"] = .object([id: .number(5)]) }).isEmpty)
    #expect(!g.validate(record { $0["feature"] = .string("F9_other") }).isEmpty)
    #expect(!g.validate(record { $0["phase"] = .string("sleeping") }).isEmpty)
    #expect(!g.validate(record { $0["attempts"] = .number(21) }).isEmpty)
    #expect(!g.validate(record { $0["payload_file"] = .string("elsewhere/payload.json") }).isEmpty)
    #expect(!g.validate(record { $0["extra"] = .bool(true) }).isEmpty)
    #expect(!g.validate(record { $0.removeValue(forKey: "claim_id") }).isEmpty)
  }

  @Test func theRulesInsideIfAndThenAreEnforced() {
    let r = Rig()
    func tryPut(_ edit: (inout Item) -> Void) -> Bool {
      var i = r.app.makeItem(roomId: r.living.id, name: "Lamp")
      i.damageState = "damaged"
      edit(&i)
      return r.app.commit([("item", i.id, i)])
    }
    #expect(tryPut { _ in })
    #expect(!tryPut { $0.damageState = nil })
    #expect(!tryPut { $0.priceState = .estimate; $0.estLowMinor = 100; $0.estHighMinor = 200; $0.priceOrigin = "cloud_estimate"; $0.priceChecked = true })
    #expect(tryPut { $0.priceState = .estimate; $0.estLowMinor = 100; $0.estHighMinor = 200; $0.priceOrigin = "cloud_estimate" })
    #expect(!tryPut { $0.priceState = .confirmed; $0.unitPriceMinor = 500; $0.priceOrigin = "typed"; $0.priceChecked = false })
    #expect(tryPut { $0.priceState = .confirmed; $0.unitPriceMinor = 500; $0.priceOrigin = "typed"; $0.priceChecked = true })
    #expect(!tryPut { $0.priceState = .none; $0.priceOrigin = "typed" })
    func tryCard(_ edit: (inout RuleCard) -> Void) -> Bool {
      var c = RuleCard(id: Dates.newId(), kind: "sub_limit", title: "Jewelry", createdAt: Dates.stamp(), updatedAt: Dates.stamp())
      edit(&c)
      return r.app.commit([("rule_card", c.id, c)])
    }
    #expect(tryCard { _ in })
    #expect(!tryCard { $0.inUse = true })
    #expect(tryCard { $0.inUse = true; $0.amountMinor = 150000; $0.scope = "whole_claim"; $0.scopeConfirmed = true })
    #expect(!tryCard { $0.origin = "cloud" })
  }

  @Test func storeFolderIsLeftOutOfBackups() throws {
    let r = Rig()
    r.add("Sofa")
    #expect(try r.app.folder.resourceValues(forKeys: [.isExcludedFromBackupKey]).isExcludedFromBackup == true)
  }

  @Test func theHeroNumbersFollowTheRows() {
    let r = Rig()
    r.add("Sofa", qty: 2, price: 45000)
    var est = r.add("Lamp", price: nil)
    est.priceState = .estimate; est.estLowMinor = 38000; est.estHighMinor = 52000; est.priceOrigin = "cloud_estimate"
    #expect(r.app.commit([("item", est.id, est)]))
    let t = r.app.totals
    #expect([t.items, t.documented, t.estimated, t.checked] as [Int] == [2, 90000, 45000, 1] as [Int])
    #expect(t.fill == 0.5)
  }

  @Test func anUnconfirmedRowCountsNowhere() {
    let r = Rig()
    r.add("Sofa", price: 45000)
    let p = r.app.addProposals([("Bookshelf", 1, "furniture", nil)], roomId: r.living.id, source: "device", madeBy: "line")
    #expect(r.app.totals.items == 1)
    #expect(r.app.proposals.count == 1)
    r.app.keep(p.map(\.id), damage: "damaged")
    #expect(r.app.totals.items == 2)
    #expect(r.app.item(p[0].id)?.damageState == "damaged")
  }

  @Test func dropRemovesAProposal() {
    let r = Rig()
    let p = r.app.addProposals([("Bookshelf", 1, "furniture", nil)], roomId: r.living.id, source: "device", madeBy: "line")
    r.app.drop(p.map(\.id))
    #expect(r.app.items.isEmpty)
  }

  @Test func aRoomWithItemsCannotBeDeleted() {
    let r = Rig()
    r.add("Sofa")
    r.add("Lamp")
    #expect(r.app.deleteRoom(r.living) == "Move or delete its 2 items first")
    #expect(r.app.rooms.count == 6)
    #expect(r.app.deleteRoom(r.app.rooms[5]) == nil)
    #expect(r.app.rooms.count == 5)
  }

  @Test func roomsMoveUpAndDown() {
    let r = Rig()
    r.app.moveRoom(r.app.rooms[0], by: 1)
    #expect(r.app.rooms.prefix(2).map(\.name) == ["Kitchen", "Living room"])
    r.app.moveRoom(r.app.rooms[1], by: -1)
    #expect(r.app.rooms.prefix(2).map(\.name) == ["Living room", "Kitchen"])
  }

  @Test func itemErrorsNameTheField() {
    let r = Rig()
    var i = r.app.makeItem(roomId: r.living.id, name: "")
    i.qty = 1000
    let e = r.app.itemErrors(i, priceText: "0")
    #expect(e["name"] == "Add a name" && e["qty"] == "Quantity is 1 to 999" && e["price"] == "Price is more than 0")
  }

  @Test func doublesMergeAndUndo() {
    let r = Rig()
    let a = r.add("Sofa", qty: 1, price: 45000)
    let b = r.add("sofas", qty: 2, price: nil)
    #expect(r.app.pairs.count == 1)
    r.app.merge(a, b)
    #expect(r.app.items.count == 1)
    #expect(r.app.items[0].qty == 2 && r.app.items[0].unitPriceMinor == 45000)
    r.app.undoMerge()
    #expect(r.app.items.count == 2)
  }

  @Test func twoItemsStopTheDoublesWarning() {
    let r = Rig()
    let a = r.add("Chair")
    let b = r.add("chairs")
    r.app.keepBoth(a, b)
    #expect(r.app.pairs.isEmpty)
  }

  @Test func theWalkthroughLoadsOnlyIntoAnEmptyAccount() {
    let r = Rig(claim: false)
    #expect(r.app.loadWalkthrough())
    #expect(r.app.totals.items == 24 && r.app.totals.documented == 467_800)
    #expect(!r.app.loadWalkthrough())
  }

  @Test func deleteMyDataClearsEverything() async {
    let r = Rig()
    r.add("Sofa")
    _ = r.app.savePage(PersonalPage(insuredName: "Pat", updatedAt: Dates.stamp()))
    await r.app.deleteAllData()
    #expect(r.app.claim == nil && r.app.items.isEmpty && r.app.page == nil)
    #expect(!r.app.prefs.tourDone)
  }

  @Test func theSyncChipWordsFollowTheSwitch() {
    let r = Rig()
    #expect(r.app.syncWords == "Saved here")
    r.app.setSync(true)
    #expect(r.app.syncWords.hasSuffix("waiting"))
    r.app.setSync(false)
    #expect(r.app.syncWords == "Saved here")
  }

  @Test func theSignalChipSaysZeroBarsOffline() {
    let r = Rig(online: false)
    #expect(r.app.signalWords == "0 bars")
    r.app.setOnline(true)
    #expect(r.app.signalWords == "Online")
  }

  @Test func photosAreSavedOriginalFirstAndNeverSentCountsThem() throws {
    let r = Rig()
    let data = AppModel.walkthroughRoomPhoto()
    guard case let .success(p) = r.app.addPhoto(data: data, roomId: r.living.id) else { Issue.record("not saved: \(r.app.lastError ?? "")"); return }
    #expect(try Data(contentsOf: r.app.photoURL(p.originalFile)) == data)
    #expect(p.originalBytes == data.count && r.app.bytesKept == data.count)
    #expect(r.app.addPhoto(data: Data([1, 2, 3]), roomId: r.living.id) == .failure(.notAnImage))
  }

  @Test func deletingAPhotoUnlinksItsRowsFirst() {
    let r = Rig()
    guard case let .success(p) = r.app.addPhoto(data: AppModel.walkthroughRoomPhoto(), roomId: r.living.id) else { Issue.record("no photo"); return }
    var i = r.add("Sofa")
    i.photoIds = [p.id]
    r.app.commit([("item", i.id, i)])
    #expect(r.app.links(of: p.id).items.count == 1)
    r.app.deletePhoto(p.id)
    #expect(r.app.item(i.id)?.photoIds.isEmpty == true && r.app.photos.isEmpty)
    #expect(!FileManager.default.fileExists(atPath: r.app.photoURL(p.originalFile).path))
  }

  @Test func eventsOutsideTheTableAreRejectedWithoutACrash() {
    let r = Rig()
    #expect(r.app.events.allows("item_keep", ["made_by": .word("photo")]))
    #expect(!r.app.events.allows("item_keep", ["made_by": .word("robot")]))
    #expect(!r.app.events.allows("item_keep", ["name": .word("Sofa")]))
    #expect(!r.app.events.allows("secret_event", [:]))
    let before = r.app.telemetry.ring.count
    r.app.log("secret_event", ["name": .word("Sofa")])
    // A refused event sends nothing: no event_rejected either (it is not in events.json); a DEBUG log line only.
    #expect(r.app.telemetry.ring.count == before)
    #expect(r.app.telemetry.ring.allSatisfy { $0.name != "event_rejected" && $0.params["name"] != .word("Sofa") })
  }

  /// Every event name the iPhone code sends is in shared/tables/events.json (and so in PRIVACY.md).
  @Test func everySentEventNameIsInTheTable() throws {
    let r = Rig()
    let root = URL(fileURLWithPath: #filePath).deletingLastPathComponent().deletingLastPathComponent().appending(path: "HighwaterList")
    var missing: [String] = []
    for f in (FileManager.default.enumerator(atPath: root.path)?.allObjects as? [String] ?? []) where f.hasSuffix(".swift") {
      let text = try String(contentsOf: root.appending(path: f), encoding: .utf8)
      for m in text.matches(of: /\blog\("([a-z0-9_]+)"/) where !r.app.events.knows(String(m.1)) {
        missing.append("\(f): \(m.1)")
      }
    }
    #expect(missing.isEmpty, "\(missing)")
  }
}
