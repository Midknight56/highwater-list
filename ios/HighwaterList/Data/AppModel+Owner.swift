import Foundation
import HybridKit

/// R26 and R43, another user signs in on the same phone (Android `Workspace.ownerUid`, web owner-switch.ts): the device
/// copy belongs to the user it was made under. A different user starts empty, and the last owner's files (the list, the
/// private records, the waiting writes and jobs, the photos) are kept in `owners/<uid>/`; they come back when that user
/// signs in again. The first user adopts a list made before any sign in. This phone's settings (prefs, consent) stay.
extension AppModel {
  static let ownerKey = "highwater-list.ownerUid"
  /// What one owner holds in the device folder.
  static let ownerFiles = ["workspace.json", "private.json", "sync-journal.json", "jobs.json", "photos", "originals", "thumbs",
                           "policies", "work", "archive"]

  func ownerFolder(_ uid: String) -> URL {
    let safe = uid.filter { $0.isLetter || $0.isNumber || $0 == "-" || $0 == "_" }
    return folder.appending(path: "owners/\(safe)")
  }

  /// Makes `uid` the owner of the device copy. False when the last owner's files could not be kept: nothing changes.
  @discardableResult
  func adoptOwner(_ uid: String) async -> Bool {
    guard let owner = defaults.string(forKey: Self.ownerKey) else {
      defaults.set(uid, forKey: Self.ownerKey)
      return true
    }
    guard owner != uid else { return true }
    let fm = FileManager.default
    let out = ownerFolder(owner)
    let back = ownerFolder(uid)
    do {
      if fm.fileExists(atPath: out.path) { try fm.removeItem(at: out) }
      try fm.createDirectory(at: out, withIntermediateDirectories: true)
      for name in Self.ownerFiles where fm.fileExists(atPath: folder.appending(path: name).path) {
        try fm.moveItem(at: folder.appending(path: name), to: out.appending(path: name))
      }
    } catch {
      // Puts back whatever moved, so the list stays where it was.
      for name in Self.ownerFiles where fm.fileExists(atPath: out.appending(path: name).path) {
        try? fm.moveItem(at: out.appending(path: name), to: folder.appending(path: name))
      }
      lastError = String(describing: error)
      return false
    }
    for name in Self.ownerFiles where fm.fileExists(atPath: back.appending(path: name).path) {
      try? fm.moveItem(at: back.appending(path: name), to: folder.appending(path: name))
    }
    try? fm.removeItem(at: back)
    defaults.set(uid, forKey: Self.ownerKey)
    let keepPrefs = prefs
    let keepConsent = consent
    store.load()
    privateStore.load()
    await jobStore.load()
    commitPrivate([("prefs", "self", keepPrefs), ("consent", "self", keepConsent)])
    syncProblems = [:]
    syncConflicts = []
    jobStatusSeen = [:]
    lastMerge = nil
    lastBooklet = nil
    reload()
    await refreshJobs()
    await refreshWaiting()
    return true
  }
}
