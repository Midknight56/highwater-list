import Foundation
import HighwaterLogic
import HybridKit

/// Conflicts (HW-IOS-GAPS 2.6, spec A 16.A4, web `Conflicts.tsx` and `journal.ts`, Android R27 `Core.kt`): the kit's
/// sync marks a change a conflict when the account holds another revision of the record. Both versions are kept until
/// the person picks. "Use this version" sends this copy again at the account revision plus one; "Use account version"
/// puts the account copy on this iPhone and the change stops waiting. Both read the account first, so with no signal
/// nothing changes. Later changes of the same record held behind the conflict go with the pick.
extension AppModel {
  /// The record's name on the sheet: an item or room name, a card title, or nothing.
  func conflictName(_ change: SyncChange) -> String {
    if let name = change.after?["name"]?.stringValue {
      let source = change.after?["source"]?.stringValue
      return source == "device" || source == "cloud" ? plainAnswer(name) : name
    }
    let title = change.after?["title"]?.stringValue ?? ""
    return change.after?["origin"]?.stringValue == "cloud" ? plainAnswer(title) : title
  }

  /// The account copy of the change's record. Nil when there is no signal, no sign in, or the read fails.
  private func accountCopy(_ change: SyncChange) async -> (found: Bool, value: JSONValue?)? {
    guard let accountSync, let remote = syncRemote, let uid = await accountSync.signedInUid() else { return nil }
    do {
      let v = try await remote.read("users/\(uid)/\(change.path)")
      return (v != nil, v)
    } catch {
      return nil
    }
  }

  private func recordId(_ change: SyncChange) -> String { String(change.path.split(separator: "/").last ?? "") }

  /// "Use this version" (web keepLocal, Android keepMine).
  func keepMine(_ change: SyncChange) async -> Bool {
    await syncChain?.value
    guard let journal = syncJournal, let copy = await accountCopy(change), let cloudRev = copy.value?["revision"]?.numberValue,
          case var .object(local)? = store.records["\(change.kind)/\(recordId(change))"] else { return false }
    local["revision"] = .number(cloudRev + 1)
    local["updated_at"] = .string(Dates.stamp())
    do {
      try store.put(json: .object(local), kind: change.kind, id: recordId(change))
      let same = try await journal.all().filter { $0.path == change.path }
      var first = change
      first.after = cloudShape(kind: change.kind, .object(local))
      first.state = .pending
      first.reason = nil
      try await journal.update(first)
      for later in same where later.id != change.id { try await journal.remove(id: later.id) }
    } catch {
      lastError = "Not saved. \(error)"  // words-ok: for logs and tests, no screen shows it
      return false
    }
    reload()
    await refreshWaiting()
    return true
  }

  /// "Use account version" (web takeCloud, Android takeCloud). A record the account no longer holds goes from here too.
  func takeCloud(_ change: SyncChange) async -> Bool {
    await syncChain?.value
    guard let journal = syncJournal, let copy = await accountCopy(change) else { return false }
    do {
      if let cloud = copy.value {
        try store.put(json: cloud, kind: change.kind, id: recordId(change))
      } else {
        try store.remove(change.kind, recordId(change))
      }
      for c in try await journal.all() where c.path == change.path { try await journal.remove(id: c.id) }
    } catch {
      lastError = "Not saved. \(error)"  // words-ok: for logs and tests, no screen shows it
      return false
    }
    reload()
    await refreshWaiting()
    return true
  }

  /// The waiting count, problems and conflicts read again from the journal.
  func refreshWaiting() async {
    guard let accountSync else { return }
    let left = (try? await accountSync.waiting()) ?? []
    syncWaiting = left.count
    syncProblems = Dictionary(left.filter { $0.state != .pending }.map { ($0.path, $0.reason ?? $0.state.rawValue) }) { a, _ in a }
    syncConflicts = left.filter { $0.state == .conflict }
  }
}
