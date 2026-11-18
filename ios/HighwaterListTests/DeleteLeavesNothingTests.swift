import Foundation
import HybridKit
import HybridKitTesting
import Testing
@testable import Highwater_List

/// Delete my data (spec A, Android DeleteDataTest): after it, nothing the app wrote is left on the device. Not the
/// claim files, not a damaged copy, not "Save a copy" (records, private fields and every original photo), not an
/// exported PDF or CSV, not one settings key.
@MainActor
struct DeleteLeavesNothingTests {
  func files(in folder: URL) -> [String] {
    let all = FileManager.default.enumerator(at: folder, includingPropertiesForKeys: [.isRegularFileKey])?.allObjects as? [URL] ?? []
    return all.filter { (try? $0.resourceValues(forKeys: [.isRegularFileKey]).isRegularFile) == true }.map(\.lastPathComponent)
  }

  @Test func deleteMyDataLeavesNoFileAndNoKey() async throws {
    let suite = "hw-delete-\(UUID().uuidString)"
    let defaults = UserDefaults(suiteName: suite)!
    let folder = FileManager.default.temporaryDirectory.appending(path: suite)
    let app = AppModel(shared: Rig.sharedURL, folder: folder, defaults: defaults, backend: FakeBackend([]), online: true, now: { "2026-11-17" })
    #expect(app.startClaim(lossDate: "2026-10-28", cause: "hurricane", currency: "USD", places: 2, home: "house"))
    let archive = try #require(app.makeArchive(), "Save a copy is made")
    let csv = try Exporter.write(Data("a,b".utf8), localDate: "2026-11-17", kind: .csv, folder: app.exportFolder)
    try Data("damaged".utf8).write(to: folder.appending(path: "workspace.json.damaged"))
    try Data("damaged".utf8).write(to: folder.appending(path: "jobs.json.damaged"))
    try FileManager.default.createDirectory(at: app.archiveFolder, withIntermediateDirectories: true)
    try Data("{}".utf8).write(to: app.archiveFolder.appending(path: "list-1.json"))
    #expect(!files(in: folder).isEmpty)

    await app.deleteAllData()

    #expect(files(in: folder).isEmpty, "files left: \(files(in: folder))")
    for url in [archive, csv] { #expect(!FileManager.default.fileExists(atPath: url.path), "left: \(url.lastPathComponent)") }
    #expect((defaults.persistentDomain(forName: suite) ?? [:]).isEmpty, "keys left: \(defaults.persistentDomain(forName: suite)?.keys.sorted() ?? [])")
  }

  /// HW-IOS-GAPS 7.2: the first step names older lists kept on this device, only when there are any.
  @Test func theFirstDeleteStepNamesOlderListsOnlyWhenThereAreAny() throws {
    let r = Rig()
    #expect(!r.app.deleteScopeWords().contains("older"))
    try FileManager.default.createDirectory(at: r.app.archiveFolder, withIntermediateDirectories: true)
    for n in 1...2 { try Data("{}".utf8).write(to: r.app.archiveFolder.appending(path: "list-\(n).json")) }
    #expect(r.app.deleteScopeWords().contains("2 older lists kept on this device."), "\(r.app.deleteScopeWords())")
  }
}
