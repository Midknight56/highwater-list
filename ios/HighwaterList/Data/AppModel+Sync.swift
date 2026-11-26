import Foundation
import HybridKit
import HybridKitFirebase

/// The sync switch as the kit's sync engine reads it, from any thread.
nonisolated final class SyncFlag: @unchecked Sendable {
  private let lock = NSLock()
  private var on = false
  var isOn: Bool { lock.withLock { on } }
  func set(_ value: Bool) { lock.withLock { on = value } }
}

/// Account sync (spec A 16.A4), as Android `Core.syncNow` and web `journal.ts`: every saved claim, room, item and rule
/// card goes in the kit's journal in the same step as the phone save, and goes up to `users/{uid}/claims/{CLAIM_ID}/...`
/// after a quiet sign in when the phone is online and sync is on. Each record is cut to its shared schema's fields and
/// checked by that schema before it leaves; one that fails stays on the phone with its problem.
extension AppModel {
  /// Where each synced kind lives under the claim, and its shared schema. Photos, the policy and the personal page never go up.
  static let syncKinds: [String: (sub: String?, schema: String)] = [
    "claim": (nil, "claim.schema.json"),
    "room": ("rooms", "room.schema.json"),
    "item": ("items", "item.schema.json"),
    "rule_card": ("cards", "rule_card.schema.json"),
  ]

  /// Delete my data lists these under each claim, in this order, then the claim (Android `deleteMyData`).
  static let syncCollections = [SyncCollection("claims", children: ["items", "rooms", "cards", "jobs"])]

  static func syncSchemas(_ guards: [String: SchemaGuard]) -> [String: SchemaGuard] {
    syncKinds.compactMapValues { guards[$0.schema] }
  }

  /// The account path of one record, under `users/{uid}/`.
  static func cloudPath(kind: String, id: String) -> String? {
    guard let k = syncKinds[kind] else { return nil }
    guard let sub = k.sub else { return "claims/\(claimId)" }
    return "claims/\(claimId)/\(sub)/\(id)"
  }

  /// Only the fields the shared schema names (Android `CloudShape.shape`), each required one present (null when unset).
  func cloudShape(kind: String, _ record: JSONValue) -> JSONValue {
    guard let schema = Self.syncKinds[kind].flatMap({ guards[$0.schema]?.schema }), case let .object(o) = record else { return record }
    let props = Set(schema["properties"]?.objectValue?.keys.map { $0 } ?? [])
    let shaped = JSONValue.object(o.filter { props.contains($0.key) })
    return LocalStore.withNulls(shaped, schema: schema)
  }

  /// Called by `commit` after the phone save: each synced record put or removed goes in the journal, in order.
  func journalSync(put: [(kind: String, id: String)], remove: [(kind: String, id: String)]) {
    var changes: [(path: String, kind: String, after: JSONValue?)] = []
    for p in put {
      guard let path = Self.cloudPath(kind: p.kind, id: p.id), let record = store.records["\(p.kind)/\(p.id)"] else { continue }
      changes.append((path, p.kind, cloudShape(kind: p.kind, record)))
    }
    for r in remove {
      guard let path = Self.cloudPath(kind: r.kind, id: r.id) else { continue }
      changes.append((path, r.kind, nil))
    }
    guard !changes.isEmpty else { return }
    // The chip counts what waits even with no account yet (as Android's unsynced list).
    syncWaiting += changes.count
    guard let accountSync else { return }
    // One chain, so the journal keeps the order the saves were made in.
    let before = syncChain
    // The owner the save was made under: a switch that runs first sends these to that owner's own folder (R26).
    let owner = defaults.string(forKey: Self.ownerKey)
    syncChain = Task {
      await before?.value
      if let owner, owner != defaults.string(forKey: Self.ownerKey) {
        let parked = FileSyncJournal(url: ownerFolder(owner).appending(path: "sync-journal.json"))
        for c in changes { try? await parked.add(SyncChange(id: UUID().uuidString.lowercased(), path: c.path, kind: c.kind, after: c.after)) }
        return
      }
      for c in changes { try? await accountSync.record(path: c.path, kind: c.kind, after: c.after) }
    }
    if consent.syncOn { enqueueAccountSync() }
  }

  func syncAccount() async {
    await enqueueAccountSync()?.value
  }

  /// Registers the sync before yielding, so account switches also wait for a sync requested by a save.
  /// Sends what waits after a quiet sign in, then reads back the waiting count and problems.
  @discardableResult
  func enqueueAccountSync() -> Task<Void, Never>? {
    guard let accountSync else { return nil }
    let before = syncChain
    let run = Task {
      await before?.value
      // R26 and R43: another account on this phone (or a new one after the old was deleted) never gets the last
      // owner's list or its waiting writes.
      if let uid = await accountSync.signedInUid() { await adoptOwner(uid) }
      if let report = try? await accountSync.syncNow() {
        if report.skipped == nil { signedIn = true }
        if report.skipped == "sign_in" { signedIn = false }
      }
      await refreshWaiting()
    }
    syncChain = run
    return run
  }

  /// A synced list with no signal: the delete card offers only the local copy (`delete.local_only`) and says
  /// `delete.needs_signal` (Android `DeleteCard`, HW-IOS-GAPS 3.4).
  var deleteNeedsSignal: Bool { consent.syncOn && accountSync != nil && signedIn && !online }

  /// Delete my data (16.A4). With sync on and an account, the account copy goes first, in the order web and Android use
  /// (the deletion marker once, then every record, then the sign in); only then the phone copy. False when the account
  /// part stopped or there is no signal: the list and the sign in stay, and Try again runs it again from the top.
  /// `withCloud: false` is the no signal choice: only this iPhone's copy goes, the account copy stays.
  func deleteMyData(withCloud: Bool = true) async -> Bool {
    if withCloud, consent.syncOn, let accountSync {
      guard online else {
        lastError = S.t("delete.needs_signal")
        return false
      }
      await syncChain?.value
      guard (try? await accountSync.deleteAccountData(Self.syncCollections)) == true else {
        lastError = S.t("delete.failed")
        return false
      }
      signedIn = false
    }
    await deleteAllData()
    return true
  }
}
