import Foundation
import HybridKit
import HybridKitTesting
import Testing
@testable import Highwater_List

/// A damaged or unreadable local file must never be written over (lane B found Android started empty and the next
/// save wrote the empty workspace over every record). The store keeps the load error and writes nothing until the
/// file reads; Delete my data may still clear it.
@MainActor
struct DamagedStoreTests {
  func planted(_ bytes: String) throws -> (URL, URL) {
    let folder = FileManager.default.temporaryDirectory.appending(path: "damaged-\(UUID().uuidString)")
    try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
    let file = folder.appending(path: "store.json")
    try Data(bytes.utf8).write(to: file)
    return (folder, file)
  }

  @Test(arguments: ["{\"job/1\": {\"name\": \"Whit", "not json at all", "[1, 2, 3]"])
  func aDamagedFileIsKeptAndNothingIsWrittenOverIt(_ bytes: String) throws {
    let (folder, file) = try planted(bytes)
    let store = LocalStore(file: "store.json", folder: folder, guards: [:])
    #expect(store.loadError != nil, "the load error is kept")
    #expect(throws: (any Error).self) { try store.put([("note", "n1", ["text": "new"])]) }
    #expect(throws: (any Error).self) { try store.remove([("job", "1")]) }
    #expect(String(decoding: try Data(contentsOf: file), as: UTF8.self) == bytes, "the damaged file is untouched")
    let copy = file.appendingPathExtension("damaged")
    #expect(String(decoding: (try? Data(contentsOf: copy)) ?? Data(), as: UTF8.self) == bytes, "a copy of the damaged file is kept beside it")
  }

  @Test func aGoodFileLoadsAndSaves() throws {
    let (folder, _) = try planted("{}")
    let store = LocalStore(file: "store.json", folder: folder, guards: [:])
    #expect(store.loadError == nil)
    try store.put([("note", "n1", ["text": "new"])])
  }

  @Test func noFileYetIsAnEmptyStoreThatSaves() throws {
    let folder = FileManager.default.temporaryDirectory.appending(path: "none-\(UUID().uuidString)")
    let store = LocalStore(file: "store.json", folder: folder, guards: [:])
    #expect(store.loadError == nil)
    try store.put([("note", "n1", ["text": "new"])])
  }
}

/// The S22 cloud job queue has its own file, `jobs.json`. A queued job is work the owner already asked for, so a damaged
/// file is kept, copied beside itself and never written over; Delete my data empties it with the rest.
@MainActor
struct DamagedJobStoreTests {
  func job(_ id: String) -> CloudJob {
    CloudJob(id: id, kind: "booklet", feature: "F4_booklet", payload: "{}", deviceId: "d1", now: Date(timeIntervalSince1970: 1_800_000_000))
  }

  func planted(_ bytes: String) throws -> URL {
    let folder = FileManager.default.temporaryDirectory.appending(path: "jobs-\(UUID().uuidString)")
    try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
    let file = folder.appending(path: "jobs.json")
    try Data(bytes.utf8).write(to: file)
    return file
  }

  @Test(arguments: ["[{\"id\": \"j1\", \"kind\": \"boo", "not json", "{}"])
  func aDamagedQueueFileIsKeptAndNothingIsWrittenOverIt(_ bytes: String) async throws {
    let file = try planted(bytes)
    let store = FileJobStore(url: file)
    #expect(await store.loadError != nil, "the load error is kept")
    await #expect(throws: (any Error).self) { try await store.save(job("j2")) }
    await #expect(throws: (any Error).self) { _ = try await store.claim(id: "j2", by: "d1", now: .now, until: .now) }
    #expect(String(decoding: try Data(contentsOf: file), as: UTF8.self) == bytes, "the damaged file is untouched")
    let copy = file.appendingPathExtension("damaged")
    #expect(String(decoding: (try? Data(contentsOf: copy)) ?? Data(), as: UTF8.self) == bytes, "a copy is kept beside it")
  }

  @Test func aGoodQueueFileKeepsItsJobsAcrossARestart() async throws {
    let file = try planted("[]")
    let store = FileJobStore(url: file)
    try await store.save(job("j1"))
    let again = FileJobStore(url: file)
    #expect(await again.loadError == nil)
    #expect(try await again.all().map(\.id) == ["j1"])
  }

  @Test func theAppShowsTheErrorScreenWhenTheQueueFileIsDamaged() async throws {
    let file = try planted("not json")
    let app = AppModel(shared: Rig.sharedURL, folder: file.deletingLastPathComponent(), defaults: UserDefaults(suiteName: "hw-tests-\(UUID().uuidString)")!,
                       backend: FakeBackend([]), online: true, now: { "2026-11-17" })
    await app.refreshJobs()
    #expect(app.storeUnreadable)
  }

  @Test func deleteMyDataEmptiesTheQueueAndItsPageTexts() async throws {
    let rig = Rig()
    try await rig.app.jobStore.save(job("j1"))
    let work = rig.app.folder.appending(path: "work/w1")
    try FileManager.default.createDirectory(at: work, withIntermediateDirectories: true)
    try Data("[]".utf8).write(to: work.appending(path: "pages.json"))
    await rig.app.deleteAllData()
    #expect(try await rig.app.jobStore.all().isEmpty)
    #expect(!FileManager.default.fileExists(atPath: rig.app.folder.appending(path: "work").path), "the booklet page texts are gone")
    let text = (try? String(contentsOf: rig.app.folder.appending(path: "jobs.json"), encoding: .utf8)) ?? ""
    #expect(!text.contains("j1"))
  }
}

/// Delete my data clears the kit's own stores too (kit deleteDeviceData): its UserDefaults keys, the ledger, the queue
/// and, with Firebase, the Firestore cache and the install id.
@MainActor
struct DeleteKitDataTests {
  final class Cache: LocalCache, @unchecked Sendable {
    var cleared = 0
    func clearLocalCache() async throws { cleared += 1 }
  }

  @Test func deleteMyDataClearsTheKitKeysLedgerQueueAndCache() async throws {
    let suite = "hw-kit-\(UUID().uuidString)"
    let defaults = UserDefaults(suiteName: suite)!
    let folder = FileManager.default.temporaryDirectory.appending(path: suite)
    let app = AppModel(shared: Rig.sharedURL, folder: folder, defaults: defaults, backend: FakeBackend([]), online: true, now: { "2026-11-17" })
    UserDefaultsStore(defaults).set(true, for: "seen")
    await app.ai.ledger.record(LedgerEntry(feature: "F1_photo", source: .onDevice, ok: true, at: Date()))
    try await app.jobStore.save(CloudJob(id: "j1", kind: "booklet", feature: "F4_booklet", payload: "{}", deviceId: "d1", now: Date()))
    let cache = Cache()
    app.localCache = cache

    await app.deleteAllData()

    #expect(!defaults.bool(forKey: "hybridkit.seen"), "the kit's keys are gone")
    #expect(await app.ai.ledger.store.entries().isEmpty, "the ledger is empty")
    #expect(try await app.jobStore.all().isEmpty)
    #expect(cache.cleared == 1, "the Firestore cache and install id are cleared")
  }
}
