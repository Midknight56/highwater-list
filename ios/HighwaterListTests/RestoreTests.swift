import Foundation
import HybridKit
import Testing
@testable import Highwater_List

/// "Open a saved copy" and "Older lists" (16.A8, row 7.7; web restore.test.ts, Android RestoreTest.kt): a copy lands as
/// a new older list; opening it keeps the list in use as an older list first; a changed, foreign or too big file changes
/// nothing; consent and preferences stay with the device.
@MainActor
struct RestoreTests {
  func seeded() throws -> (Rig, PhotoRec) {
    let r = Rig()
    r.add("Lamp")
    guard case let .success(p) = r.app.addPhoto(data: AppModel.walkthroughRoomPhoto(), roomId: r.living.id) else { throw CancellationError() }
    return (r, p)
  }

  func names(_ app: AppModel) -> [String] { app.items.map(\.name).sorted() }
  func lastRestore(_ app: AppModel) -> String? {
    guard case let .word(w)? = app.telemetry.ring.last(where: { $0.name == "restore_end" })?.params["ok"] else { return nil }
    return w
  }

  func file(_ r: Rig, _ root: [String: Any]) throws -> URL {
    let url = FileManager.default.temporaryDirectory.appending(path: "copy-\(UUID().uuidString).json")
    try JSONSerialization.data(withJSONObject: root).write(to: url)
    return url
  }

  @Test func roundTripSaveClearOpenRecordsAndPhotoBytesAreEqual() throws {
    let (r, p) = try seeded()
    let before = (items: r.app.items, rooms: r.app.rooms.map(\.id), loss: r.app.claim?.lossDate)
    let bytes = try Data(contentsOf: r.app.photoURL(p.originalFile))
    let copy = try #require(r.app.makeArchive())
    for i in r.app.items { r.app.deleteItem(i) }
    #expect(names(r.app).isEmpty)

    guard case let .ready(key, _, n) = r.app.restore(from: copy) else { Issue.record("the copy did not open"); return }
    #expect(n == 1 && lastRestore(r.app) == "1")
    #expect(names(r.app).isEmpty, "a copy waits as an older list")
    #expect(r.app.olderLists().map(\.key).contains(key))

    r.app.answerEligibility(adult: true, country: "US")
    r.app.consent.textFeatures = ["F2_line"]
    r.app.saveConsent()
    #expect(r.app.openOlderList(key))
    #expect(r.app.items.map(\.id).sorted() == before.items.map(\.id).sorted() && names(r.app) == ["Lamp"])
    #expect(r.app.rooms.map(\.id) == before.rooms && r.app.claim?.lossDate == before.loss)
    #expect(try Data(contentsOf: r.app.photoURL(p.originalFile)) == bytes)
    #expect(r.app.consent.textFeatures == ["F2_line"] && r.app.consent.adult == "yes", "the device's yes stays")
    #expect(r.app.olderLists().contains { $0.items == 0 }, "the emptied list was kept as an older list")
    #expect(!r.app.olderLists().map(\.key).contains(key), "the opened list is no longer an older list")
  }

  @Test func openingAnOlderListKeepsTheListInUse() throws {
    let (r, _) = try seeded()
    let copy = try #require(r.app.makeArchive())
    for i in r.app.items { r.app.deleteItem(i) }
    guard case let .ready(key, _, _) = r.app.restore(from: copy) else { Issue.record("no copy"); return }
    #expect(r.app.openOlderList(key))
    let empty = try #require(r.app.olderLists().first { $0.items == 0 })
    #expect(r.app.openOlderList(empty.key))
    #expect(names(r.app).isEmpty)
    let back = try #require(r.app.olderLists().first { $0.items == 1 })
    #expect(r.app.openOlderList(back.key))
    #expect(names(r.app) == ["Lamp"])
    #expect(!r.app.openOlderList("archive/../workspace"), "only a listed older list opens")
  }

  @Test func aChangedPhotoAPathTrickAForeignFileAndATooBigFileChangeNothing() throws {
    let (r, p) = try seeded()
    let saved = try #require(r.app.makeArchive())
    let good = try #require(try JSONSerialization.jsonObject(with: Data(contentsOf: saved)) as? [String: Any])
    func photo(_ edit: (inout [String: Any]) -> Void) -> [String: Any] {
      var root = good
      var photos = root["photos"] as! [[String: Any]]
      edit(&photos[0])
      root["photos"] = photos
      return root
    }
    let changed = photo { $0["original"] = Data("other bytes".utf8).base64EncodedString() }
    let trick = photo { e in var m = e["meta"] as! [String: Any]; m["original_file"] = "originals/../local/\(p.id).jpg"; e["meta"] = m }
    var v1 = good
    v1["version"] = 1
    let count = r.app.olderLists().count
    for bad in [changed, trick, v1, ["format": "something-else"]] {
      #expect(r.app.restore(from: try file(r, bad)) == .failed(.bad))
    }
    let notJSON = FileManager.default.temporaryDirectory.appending(path: "copy-\(UUID().uuidString).json")
    try Data("{not json".utf8).write(to: notJSON)
    #expect(r.app.restore(from: notJSON) == .failed(.bad))
    // A sparse file one byte over the cap: refused from its size, before any read.
    let huge = FileManager.default.temporaryDirectory.appending(path: "copy-\(UUID().uuidString).json")
    FileManager.default.createFile(atPath: huge.path, contents: nil)
    let h = try FileHandle(forWritingTo: huge)
    try h.truncate(atOffset: UInt64(AppModel.copyMaxBytes + 1))
    try h.close()
    #expect(r.app.restore(from: huge) == .failed(.tooBig))
    try? FileManager.default.removeItem(at: huge)
    #expect(r.app.olderLists().count == count)
    #expect(lastRestore(r.app) == "0")
  }
}
