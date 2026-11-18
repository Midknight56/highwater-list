import Foundation
import HighwaterLogic
import HybridKit
import HybridKitTesting
import Testing
@testable import Highwater_List

/// The account as the fake keeps it, plus every write in order with its data, for the payloads file.
final class RecordingAccount: AccountRemote, @unchecked Sendable {
  struct Op { var path: String; var op: String; var data: JSONValue? }
  let inner = FakeAccountRemote(uid: "uid-test")
  private let lock = NSLock()
  private var opsValue: [Op] = []
  var ops: [Op] { lock.withLock { opsValue } }
  private func note(_ op: Op) { lock.withLock { opsValue.append(op) } }

  func signInQuietly() async -> AccountSignIn { await inner.signInQuietly() }
  func write(_ path: String, _ data: JSONValue) async -> RemoteWrite {
    let r = await inner.write(path, data)
    if r == .ok { note(Op(path: path, op: "set", data: data)) }
    return r
  }
  func delete(_ path: String) async -> RemoteWrite {
    let r = await inner.delete(path)
    if r == .ok { note(Op(path: path, op: "delete", data: nil)) }
    return r
  }
  func read(_ path: String) async throws -> JSONValue? { try await inner.read(path) }
  func documents(_ collection: String) async throws -> [RemoteDocument] { try await inner.documents(collection) }
  func markDeletion(_ path: String) async -> RemoteWrite {
    let r = await inner.markDeletion(path)
    if r == .ok { note(Op(path: path, op: "set", data: .object(["schema_version": .number(1), "started_at": .object(["$serverTimestamp": .bool(true)])]))) }
    return r
  }
  func refreshSession() async { await inner.refreshSession() }
  func deleteUser() async -> Bool { await inner.deleteUser() }
}

@MainActor
struct SyncWire {
  let account = RecordingAccount()
  let app: AppModel
  var fake: FakeAccountRemote { account.inner }
  static let claimPath = "users/uid-test/claims/\(AppModel.claimId)"

  init(syncOn: Bool = true, claim: Bool = true) {
    let dir = FileManager.default.temporaryDirectory.appending(path: "hw-sync-\(UUID().uuidString)")
    app = AppModel(shared: Rig.sharedURL, folder: dir, defaults: UserDefaults(suiteName: "hw-sync-\(UUID().uuidString)")!,
                   backend: FakeBackend([]), online: true, account: account)
    if syncOn { app.setSync(true) }
    if claim { #expect(app.startClaim(lossDate: "2026-10-28", cause: "hurricane", currency: "USD", places: 2, home: "house")) }
  }

  func addItem(_ name: String) -> Item {
    var i = app.makeItem(roomId: app.rooms[0].id, name: name, category: "furniture", ageYears: 2)
    i.damageState = "damaged"
    #expect(app.saveItem(i))
    return app.item(i.id)!
  }
}

@MainActor
struct AccountSyncWireTests {
  /// HW-IOS-GAPS 2.1 and 2.2: with sync on, the claim, its rooms and a row reach users/{uid}/claims/{CLAIM_ID}/...
  @Test func withSyncOnTheClaimRoomsAndRowsReachTheAccount() async {
    let w = SyncWire()
    let item = w.addItem("Sofa")
    await w.app.syncAccount()
    let stored = w.fake.stored
    #expect(stored[SyncWire.claimPath] != nil, "the claim")
    #expect(w.app.rooms.allSatisfy { stored["\(SyncWire.claimPath)/rooms/\($0.id)"] != nil }, "every room")
    #expect(stored["\(SyncWire.claimPath)/items/\(item.id)"]?["name"] == .string("Sofa"), "the row")
    #expect(w.app.signedIn, "the quiet sign in set signedIn")
    #expect(w.app.pendingSync == 0)
    #expect(w.app.syncWords == S.t("chip.synced"))
  }

  @Test func withSyncOffNothingGoesUpUntilItIsTurnedOn() async {
    let w = SyncWire(syncOn: false)
    _ = w.addItem("Sofa")
    await w.app.syncAccount()
    #expect(w.fake.stored.isEmpty, "nothing in the account")
    #expect(w.app.signedIn == false, "no sign in with sync off")
    w.app.setSync(true)
    await w.app.syncAccount()
    #expect(w.fake.stored[SyncWire.claimPath] != nil, "turned on, the waiting records go up")
    #expect(w.app.pendingSync == 0)
  }

  /// 2.3: only the fields the shared schema names go up, and each passes that schema.
  @Test func eachRecordGoesUpCutToItsSchema() async throws {
    let w = SyncWire()
    _ = w.addItem("Lamp")
    await w.app.syncAccount()
    for (path, data) in w.fake.stored {
      let kind = path.contains("/items/") ? "item" : path.contains("/rooms/") ? "room" : "claim"
      let schema = try #require(w.app.guards["\(kind).schema.json"])
      let props = Set(schema.schema["properties"]?.objectValue?.keys.map { $0 } ?? [])
      let fields = Set(data.objectValue?.keys.map { $0 } ?? [])
      #expect(fields.isSubset(of: props), "\(path) holds only schema fields")
      #expect(schema.validate(data) == [], "\(path) fits \(kind).schema.json")
    }
  }

  @Test func anUpdateStepsTheRevisionAndADeletedRoomGoesFromTheAccount() async {
    let w = SyncWire()
    await w.app.syncAccount()
    #expect(w.app.updateClaim(lossDate: "2026-10-27", cause: "flood", homeKind: "house"))
    let room = w.app.rooms.last!
    #expect(w.app.deleteRoom(room) == nil)
    await w.app.syncAccount()
    #expect(w.fake.stored[SyncWire.claimPath]?["revision"] == .number(2), "the claim update was taken")
    #expect(w.fake.stored["\(SyncWire.claimPath)/rooms/\(room.id)"] == nil, "the room is gone from the account")
    #expect(w.app.syncProblems.isEmpty, "\(w.app.syncProblems)")
  }

  /// Opening an older list puts its records in the journal: the restored list reaches the account, and the rows of the
  /// list it replaced go from the account.
  @Test func anOpenedOlderListSyncs() async throws {
    let w = SyncWire()
    let sofa = w.addItem("Sofa")
    await w.app.syncAccount()
    let copy = try #require(w.app.makeArchive())
    w.app.deleteItem(sofa)
    let lamp = w.addItem("Lamp")
    await w.app.syncAccount()
    #expect(w.fake.stored["\(SyncWire.claimPath)/items/\(sofa.id)"] == nil)
    guard case let .ready(key, _, _) = w.app.restore(from: copy) else { Issue.record("the copy did not open"); return }
    #expect(w.app.openOlderList(key))
    #expect(w.app.items.map(\.name) == ["Sofa"])
    await w.app.syncAccount()
    #expect(w.fake.stored["\(SyncWire.claimPath)/items/\(sofa.id)"]?["name"] == .string("Sofa"), "the restored row is in the account")
    #expect(w.fake.stored["\(SyncWire.claimPath)/items/\(lamp.id)"] == nil, "the replaced row is gone from the account")
    #expect(w.app.syncProblems.isEmpty, "\(w.app.syncProblems)")
    #expect(w.app.pendingSync == 0)
  }

  @Test func withNoSignalItWaitsAndGoesUpWhenTheSignalComesBack() async {
    let w = SyncWire()
    w.fake.set(online: false)
    _ = w.addItem("Kettle")
    await w.app.syncAccount()
    #expect(w.fake.stored.isEmpty)
    #expect(w.app.pendingSync > 0, "the chip counts what waits")
    w.fake.set(online: true)
    await w.app.syncAccount()
    #expect(w.app.pendingSync == 0)
    #expect(w.fake.stored[SyncWire.claimPath] != nil)
  }

  /// 3.4: a synced list with no signal offers only the local copy; that leaves the account copy and the sign in.
  @Test func withNoSignalASyncedListOffersOnlyTheLocalCopy() async {
    let w = SyncWire()
    _ = w.addItem("Sofa")
    await w.app.syncAccount()
    #expect(w.app.deleteNeedsSignal == false, "with signal the cloud delete is offered")
    w.app.setOnline(false)
    #expect(w.app.deleteNeedsSignal, "no signal: only Delete local copy")
    #expect(await w.app.deleteMyData() == false, "the cloud delete needs a connection")
    #expect(w.app.lastError == S.t("delete.needs_signal"))
    #expect(await w.app.deleteMyData(withCloud: false))
    #expect(w.app.claim == nil, "the phone copy went")
    #expect(w.fake.stored[SyncWire.claimPath] != nil, "the account copy stays")
    #expect(w.fake.userDeleted == false)
  }

  @Test func withSyncOffTheDeleteNeverAsksForSignal() {
    let w = SyncWire(syncOn: false)
    w.app.setOnline(false)
    #expect(w.app.deleteNeedsSignal == false)
  }

  /// Section 3: the marker first, then every record, then the user, then the phone copy.
  @Test func deleteMyDataEmptiesTheAccountMarkerFirstThenThePhone() async {
    let w = SyncWire()
    _ = w.addItem("Sofa")
    await w.app.syncAccount()
    #expect(await w.app.deleteMyData())
    let log = w.fake.log
    #expect(log.first { !$0.hasPrefix("set ") } == "marker users/uid-test/deletion/marker", "the marker before any delete")
    #expect(w.fake.stored.keys.filter { $0.contains("/claims/") }.isEmpty, "no claim record left")
    #expect(w.fake.userDeleted)
    #expect(w.app.claim == nil, "the phone copy went after")
  }

  @Test func aStoppedAccountDeleteKeepsTheListAndSaysSo() async {
    let w = SyncWire()
    _ = w.addItem("Sofa")
    await w.app.syncAccount()
    w.fake.refuseMarker(2)
    #expect(await w.app.deleteMyData() == false)
    #expect(w.app.claim != nil, "the list stays")
    #expect(w.app.lastError == S.t("delete.failed"))
    #expect(w.fake.stored[SyncWire.claimPath] != nil, "nothing in the account was deleted")
    #expect(w.fake.userDeleted == false)
    // Try again finishes.
    #expect(await w.app.deleteMyData())
    #expect(w.app.claim == nil)
  }

  @Test func withSyncOffDeleteMyDataIsThePhoneOnly() async {
    let w = SyncWire(syncOn: false)
    _ = w.addItem("Sofa")
    #expect(await w.app.deleteMyData())
    #expect(w.fake.log.isEmpty, "nothing sent to the account")
    #expect(w.app.claim == nil)
  }

  // MARK: shared/fixtures/sync-payloads/ios.json (HW-IOS-GAPS 2.5)

  static let fixture = URL(fileURLWithPath: #filePath).deletingLastPathComponent().deletingLastPathComponent()
    .deletingLastPathComponent().appending(path: "shared/fixtures/sync-payloads/ios.json")

  static func kind(_ path: String) -> String {
    let p = path.split(separator: "/").map(String.init)
    if p.count >= 3, p[2] == "deletion" { return "deletion" }
    if p.count == 4 { return "claim" }
    return ["rooms": "room", "items": "item", "cards": "card", "jobs": "job"][p.count > 4 ? p[4] : ""] ?? "?"
  }

  /// Ids and times are new each run: each id becomes 00000000-0000-4000-8000-0000000000NN in the order it first shows
  /// (the claim keeps its fixed id), each time a fixed one in the same order, so the file only changes when the writes do.
  static func steady(_ text: String) -> String {
    var out = text
    func swap(_ pattern: String, keep: Set<String>, make: (Int) -> String) {
      let re = try! NSRegularExpression(pattern: pattern)
      var map: [String: String] = [:]
      for m in re.matches(in: out, range: NSRange(out.startIndex..., in: out)) {
        let s = String(out[Range(m.range, in: out)!])
        if map[s] == nil, !keep.contains(s) { map[s] = make(map.count) }
      }
      for (a, b) in map { out = out.replacingOccurrences(of: a, with: b) }
    }
    swap("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}", keep: [AppModel.claimId]) {
      String(format: "00000000-0000-4000-8000-%012ld", $0 + 2)
    }
    swap("[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}\\.[0-9]{3}Z", keep: []) {
      String(format: "2026-11-17T20:00:%02ld.%03ldZ", ($0 / 1000) % 60, $0 % 1000 + 1)
    }
    return out
  }

  /// What the iPhone sends to Firestore, one record of every kind, an update of each of claim and row, then every write
  /// of Delete my data, in order. tools/rules-test/sync-payloads.test.ts replays it on the emulator with the real rules.
  /// After a change to what the sync writes: run with UPDATE_SYNC_PAYLOADS=1, then npm run test:rules, then commit.
  @Test func theSavedPayloadsAreWhatTheSyncWritesNow() async throws {
    let w = SyncWire(claim: false)
    #expect(w.app.loadWalkthrough(), "the walkthrough loads")
    await w.app.syncAccount()
    #expect(w.app.updateClaim(lossDate: "2026-10-27", cause: "flood", homeKind: "house"))
    var item = try #require(w.app.items.first)
    item.damageState = "damaged"
    #expect(w.app.saveItem(item))
    #expect(w.app.addTypedCard(kind: "sub_limit", title: "Jewelry", amountMinor: 150000) != nil)
    await w.app.syncAccount()
    #expect(w.app.syncProblems.isEmpty, "the test account took every write: \(w.app.syncProblems)")
    #expect(w.app.pendingSync == 0)
    #expect(await w.app.deleteMyData(), "the cloud delete finished")

    let ops = w.account.ops
    let kinds = ops.map { Self.kind($0.path) }
    #expect(Set(kinds.enumerated().filter { ops[$0.offset].op == "set" }.map(\.element)).isSuperset(of: ["claim", "room", "item", "card", "deletion"]))
    #expect(ops.filter { Self.kind($0.path) == "claim" && $0.op == "set" }.count == 2, "the claim is made, then updated")
    let marker = try #require(kinds.firstIndex(of: "deletion"))
    #expect(ops.firstIndex { $0.op == "delete" }.map { $0 > marker } == true, "the marker before every delete")
    #expect(ops.last.map { Self.kind($0.path) } == "claim", "the claim goes last")

    let writes: [[String: Any]] = try ops.map { op in
      var row: [String: Any] = ["kind": Self.kind(op.path), "path": op.path.replacingOccurrences(of: "users/uid-test/", with: "users/{uid}/"), "op": op.op]
      if let data = op.data { row["data"] = try JSONSerialization.jsonObject(with: Data(data.serialized().utf8)) }
      return row
    }
    let file: [String: Any] = ["format": "hybrid-sync-payloads/1", "app": "highwater-list", "platform": "ios", "writes": writes]
    let raw = try JSONSerialization.data(withJSONObject: file, options: [.prettyPrinted, .sortedKeys, .withoutEscapingSlashes])
    let text = Self.steady(String(decoding: raw, as: UTF8.self)) + "\n"
    let update = ProcessInfo.processInfo.environment["UPDATE_SYNC_PAYLOADS"] == "1"
    if update || !FileManager.default.fileExists(atPath: Self.fixture.path) {
      try FileManager.default.createDirectory(at: Self.fixture.deletingLastPathComponent(), withIntermediateDirectories: true)
      try Data(text.utf8).write(to: Self.fixture)
      return
    }
    let saved = try JSONValue(data: Data(contentsOf: Self.fixture))
    #expect(saved == (try JSONValue(json: text)), "ios.json is not what the sync writes now: run with UPDATE_SYNC_PAYLOADS=1, then npm run test:rules")
  }
}
