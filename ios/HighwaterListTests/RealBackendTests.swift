import Foundation
import HighwaterLogic
import HybridKit
import HybridKitTesting
import Testing
@testable import Highwater_List

/// An app built with no backend never gets a scripted model: in the unit test process it gets the kit's
/// `NoModelBackend`, the gate is not ready, and a typed line ends with no model row.
@MainActor
struct RealBackendTests {
  private func bareApp() -> AppModel {
    let dir = FileManager.default.temporaryDirectory.appending(path: "hw-tests-\(UUID().uuidString)")
    return AppModel(shared: Rig.sharedURL, folder: dir, defaults: UserDefaults(suiteName: "hw-tests-\(UUID().uuidString)")!)
  }

  @Test func noBackendMeansNoModelBackendNotTheScriptedOne() {
    let app = bareApp()
    #expect(app.ai.backend is NoModelBackend)
    #expect(!(app.ai.backend is FakeBackend))
  }

  @Test func theGateIsNotReadyWithNoBackend() async {
    let app = bareApp()
    #expect(app.gateState != .ready)
    #expect(app.gateState == .missing(.unknown))
    #expect(await app.ai.backend.deviceAvailability() == .unknown("no_config"))
  }

  @Test func aTypedLineWithNoBackendGivesNoModelRows() async {
    let app = bareApp()
    #expect(app.startClaim(lossDate: "2026-10-28", cause: "hurricane", currency: "USD", places: 2, home: "house"))
    let out = await app.ai.readLine("microwave 2 years, 2 bar stools", rooms: app.roomRefs, cloudText: false)
    #expect(out.rows.isEmpty)
    #expect(out.failure == .missing)
    #expect(out.plain != nil)
    guard case let .added(rows, _, _, _) = await app.submitLine("microwave 2 years, 2 bar stools", roomId: app.rooms[0].id) else { Issue.record("no result"); return }
    #expect(rows.allSatisfy { $0.source == "typed" })
    #expect(rows.count == 1)
    #expect(app.ledgerCounts["F2_line"]?.device ?? 0 == 0)
  }

  @Test func theCloudListsComeFromTheAllowListFile() throws {
    let app = bareApp()
    let allow = try JSONDecoder().decode([String].self, from: Data(contentsOf: Rig.sharedURL.appending(path: "tables/model-allowlist.json")))
    #expect(!app.ai.light.isEmpty && !app.ai.heavy.isEmpty)
    #expect(Set(app.ai.light + app.ai.heavy).isSubset(of: Set(allow)))
  }
}
