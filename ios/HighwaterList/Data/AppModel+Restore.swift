import Foundation
import HybridKit

/// "Open a saved copy" and "Older lists" (16.A8, row 7.7), as web `lists.ts` and Android `Lists.kt`. A copy is checked
/// in full before any of it lands, and it lands as a new older list. Opening an older list keeps the list in use as an
/// older list first, so nothing is overwritten. Consent and preferences stay with the device: a copy never holds them,
/// and opening one never touches them. Delete my data removes every older list (the whole archive folder).
extension AppModel {
  /// The largest copy this app opens; a bigger file is refused from its size, before it is read.
  static let copyMaxBytes = 200 * 1024 * 1024

  enum RestoreFailure: Error, Equatable { case bad, tooBig }

  enum RestoreResult: Equatable {
    case ready(key: String, madeOn: String, items: Int)
    case failed(RestoreFailure)
  }

  struct OlderList: Identifiable, Equatable {
    var key: String
    var date: String
    var items: Int
    var id: String { key }
  }

  /// The original's file ending by its type, as `sniff` names it and the shared photo schema expects.
  static let photoExt = ["image/jpeg": "jpg", "image/png": "png", "image/heic": "heic", "image/heif": "heif"]

  /// The kinds a list is made of in the workspace file. Opening a list replaces all of them.
  static let listKinds = ["claim", "room", "item", "rule_card", "photo", "policy_source"]

  /// S19 "Open a saved copy": the size, then the text, then every check; a good copy is kept as a new older list.
  func restore(from url: URL) -> RestoreResult {
    log("restore_start")
    let r = readCopy(url)
    guard case let .success(copy) = r else {
      log("restore_end", ["ok": .word("0")])
      if case let .failure(why) = r { return .failed(why) }
      return .failed(.bad)
    }
    guard let key = keepOlder(copy) else {
      log("restore_end", ["ok": .word("0")])
      return .failed(.bad)
    }
    log("restore_end", ["ok": .word("1")])
    return .ready(key: key, madeOn: copy["made_on"]?.stringValue ?? "", items: copy["items"]?.arrayValue?.count ?? 0)
  }

  func readCopy(_ url: URL) -> Result<JSONValue, RestoreFailure> {
    let size = (try? FileManager.default.attributesOfItem(atPath: url.path)[.size] as? Int) ?? nil
    guard let size else { return .failure(.bad) }
    if size > Self.copyMaxBytes { return .failure(.tooBig) }
    guard let data = try? Data(contentsOf: url), let copy = try? JSONValue(data: data), checkCopy(copy) else { return .failure(.bad) }
    return .success(copy)
  }

  /// Every check before a copy may land: shape, the shared schemas, the app's own photo file names (no folder of the
  /// copy's choosing, no ".."), and each original against its size and sha256.
  func checkCopy(_ c: JSONValue) -> Bool {
    guard c["format"]?.stringValue == "highwater-list-copy", c["version"]?.numberValue == 2,
          let rooms = c["rooms"]?.arrayValue, let items = c["items"]?.arrayValue, let cards = c["cards"]?.arrayValue,
          let photos = c["photos"]?.arrayValue else { return false }
    let id = /^[A-Za-z0-9-]{1,64}$/
    func ok(_ schema: String, _ v: JSONValue) -> Bool { store.passes(schema, v) && (v["id"]?.stringValue).map { $0.wholeMatch(of: id) != nil } != false }
    if let claim = c["claim"], claim != .null {
      guard ok("claim.schema.json", claim), claim["id"]?.stringValue == Self.claimId else { return false }
    }
    guard rooms.allSatisfy({ ok("room.schema.json", $0) }), items.allSatisfy({ ok("item.schema.json", $0) }),
          cards.allSatisfy({ ok("rule_card.schema.json", $0) }) else { return false }
    if let page = c["personal"], page != .null, !privateStore.passes("personal_page.schema.json", page) { return false }
    for p in photos {
      guard let m = p["meta"], ok("photo.schema.json", m), let pid = m["id"]?.stringValue, let mime = m["original_mime"]?.stringValue,
            m["original_file"]?.stringValue == "originals/\(pid).\(Self.photoExt[mime] ?? "jpg")", m["file"]?.stringValue == "photos/\(pid).jpg",
            m["thumb_file"]?.stringValue == "thumbs/\(pid).jpg",
            let original = p["original"]?.stringValue.flatMap({ Data(base64Encoded: $0) }),
            Double(original.count) == m["original_bytes"]?.numberValue, original.sha256Bytes.map { String(format: "%02x", $0) }.joined() == m["original_sha256"]?.stringValue,
            p["display"]?.stringValue.flatMap({ Data(base64Encoded: $0) }) != nil, p["thumb"]?.stringValue.flatMap({ Data(base64Encoded: $0) }) != nil
      else { return false }
    }
    return true
  }

  // MARK: Older lists

  /// One older list is one checked copy file in the archive folder, with the day it was kept.
  private func keepOlder(_ copy: JSONValue) -> String? {
    guard case var .object(o) = copy else { return nil }
    o["kept_on"] = .string(today())
    let key = "\(UUID().uuidString.lowercased()).json"
    do {
      try FileManager.default.createDirectory(at: archiveFolder, withIntermediateDirectories: true)
      try Data(JSONValue.object(o).serialized().utf8).write(to: archiveFolder.appending(path: key), options: .atomic)
      return key
    } catch {
      return nil
    }
  }

  private func olderKeys() -> [String] {
    ((try? FileManager.default.contentsOfDirectory(atPath: archiveFolder.path)) ?? []).filter { $0.hasSuffix(".json") }
  }

  private func readOlder(_ key: String) -> JSONValue? {
    guard olderKeys().contains(key), let data = try? Data(contentsOf: archiveFolder.appending(path: key)) else { return nil }
    return try? JSONValue(data: data)
  }

  /// The older lists on this device, newest first.
  func olderLists() -> [OlderList] {
    olderKeys().compactMap { key in
      readOlder(key).map { OlderList(key: key, date: $0["kept_on"]?.stringValue ?? $0["made_on"]?.stringValue ?? "", items: $0["items"]?.arrayValue?.count ?? 0) }
    }
    .sorted { ($0.date, $0.key) > ($1.date, $1.key) }
  }

  /// Opens an older list (a restored copy is one): the list in use is kept first as a new older list, then the chosen
  /// list replaces it in one write, then the chosen older list goes. Consent and preferences stay as they are.
  func openOlderList(_ key: String) -> Bool {
    guard let chosen = readOlder(key), checkCopy(chosen), let current = copyJSON(), keepOlder(current) != nil else { return false }
    // The claim is an update of the claim here: the same created_at, the revision one up.
    var put: [(kind: String, id: String, value: JSONValue)] = []
    if case var .object(c)? = chosen["claim"] {
      if let here = claim {
        c["created_at"] = .string(here.createdAt)
        c["revision"] = .number(Double(here.revision + 1))
      }
      put.append(("claim", Self.claimId, .object(c)))
    }
    for (kind, field) in [("room", "rooms"), ("item", "items"), ("rule_card", "cards")] {
      for v in chosen[field]?.arrayValue ?? [] { if let id = v["id"]?.stringValue { put.append((kind, id, v)) } }
    }
    let oldFiles = photos.flatMap { [$0.originalFile, $0.file, $0.thumbFile] }
    var newFiles: [String] = []
    for p in chosen["photos"]?.arrayValue ?? [] {
      guard let m = p["meta"], let id = m["id"]?.stringValue else { continue }
      for (field, bytes) in [("original_file", "original"), ("file", "display"), ("thumb_file", "thumb")] {
        guard let rel = m[field]?.stringValue, let data = p[bytes]?.stringValue.flatMap({ Data(base64Encoded: $0) }) else { return false }
        let url = photoURL(rel)
        try? FileManager.default.createDirectory(at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
        guard (try? data.write(to: url, options: .atomic)) != nil else { return false }
        newFiles.append(rel)
      }
      put.append(("photo", id, m))
    }
    let before = Set(store.records.keys)
    do {
      try store.replace(kinds: Self.listKinds, with: put)
      let page = chosen["personal"].flatMap { $0 == .null ? nil : $0 }
      try privateStore.replace(kinds: ["personal_page"], with: page.map { [("personal_page", "page", $0)] } ?? [])
    } catch {
      lastError = "Not opened. \(error)"  // words-ok: for logs and tests, no screen shows it
      return false
    }
    for rel in oldFiles where !newFiles.contains(rel) { try? FileManager.default.removeItem(at: photoURL(rel)) }
    try? FileManager.default.removeItem(at: archiveFolder.appending(path: key))
    reload()
    // The opened list goes in the journal like any save, so it syncs: its records are put, and the synced records of
    // the list it replaced that it does not hold are removed.
    let synced = Set(Self.syncKinds.keys)
    let gone = before.subtracting(store.records.keys).compactMap { key -> (kind: String, id: String)? in
      guard let slash = key.firstIndex(of: "/") else { return nil }
      let kind = String(key[..<slash])
      return synced.contains(kind) ? (kind, String(key[key.index(after: slash)...])) : nil
    }
    journalSync(put: put.filter { synced.contains($0.kind) }.map { ($0.kind, $0.id) }, remove: gone)
    return true
  }
}
