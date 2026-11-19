import Foundation
import HighwaterLogic
import HybridKit
import HybridKitTesting
import Testing
@testable import Highwater_List

/// HW-IOS-GAPS 8.4, row R25 (web old-booklet.test.ts, Android OldBookletTest): a new booklet was sent after an old one.
/// When the old job finishes late its result adds no card and does not replace the new booklet's result line.
@MainActor
struct OldBookletTests {
  let folder = FileManager.default.temporaryDirectory.appending(path: "hw-r25-\(UUID().uuidString)")

  /// A finished booklet job whose page text holds the quote, saved with its work folder.
  func finished(_ app: AppModel, id: String, source: String, quote: String, at: Date) throws -> CloudJob {
    let work = "w-\(id)"
    let dir = app.photoURL("work/\(work)")
    try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
    try JSONSerialization.data(withJSONObject: [["page": 1, "text": "Section 1. \(quote)"]]).write(to: dir.appending(path: "pages.json"))
    var job = CloudJob(id: id, kind: "booklet", feature: "F4_booklet",
                       payload: Rig.json(["source_id": source, "pages": [1], "work": work, "left_out": 0, "unreadable": 0]),
                       deviceId: app.prefs.deviceId, now: at, approved: true)
    job.status = .done
    job.result = Rig.json(["cards": [["kind": "sub_limit", "title": "A limit", "quote": quote, "page": 1, "amount_text": "1,500 dollars", "timing_text": NSNull()]],
                           "unreadable_parts": 0])
    return job
  }

  @Test func anOldBookletFinishingLateAddsNothing() async throws {
    let app = AppModel(shared: Rig.sharedURL, folder: folder, defaults: UserDefaults(suiteName: "hw-r25-\(UUID().uuidString)")!,
                       backend: FakeBackend([], availability: .available), online: false, now: { "2026-11-19" })
    #expect(app.startClaim(lossDate: "2026-10-28", cause: "hurricane", currency: "USD", places: 2, home: "house"))
    let old = try finished(app, id: "job-old", source: "00000000-0000-4000-8000-0000000000b1", quote: "Jewelry is covered up to 1,500 dollars.", at: Date().addingTimeInterval(-600))
    var new = try finished(app, id: "job-new", source: "00000000-0000-4000-8000-0000000000b2", quote: "Furniture is covered up to 1,500 dollars.", at: Date())

    // The new booklet lands first.
    try await app.jobStore.save(new)
    await app.applyFinishedJobs()
    #expect(app.cards.map(\.sourceId) == ["00000000-0000-4000-8000-0000000000b2"])
    let line = try #require(app.lastBooklet)

    // Then the old job finishes.
    new.updatedAt = Date()
    try await app.jobStore.save(old)
    await app.applyFinishedJobs()
    #expect(app.cards.map(\.sourceId) == ["00000000-0000-4000-8000-0000000000b2"], "no cards from the old booklet: \(app.cards.map(\.sourceId))")
    #expect(app.lastBooklet?.sourceId == line.sourceId && app.lastBooklet?.kept == line.kept)
  }
}
