import Foundation
import HighwaterLogic
import HybridKit
import HybridKitTesting
import Testing
@testable import Highwater_List

/// HW-IOS-GAPS 7.16 (row R10, web and Android hw-r10 efb5e18): the app dies after a booklet job was sent, with no saved
/// answer. The next start holds it as failed and uncertain, never sends it again by itself, says it may have reached
/// the cloud, and keeps the mark across a restart; only Try now on S11, or Retry on S22, sends that same job again.
@MainActor
struct LapseHoldTests {
  let folder = FileManager.default.temporaryDirectory.appending(path: "hw-lapse-\(UUID().uuidString)")
  let suite = "hw-lapse-\(UUID().uuidString)"

  func model(_ fake: FakeBackend) -> AppModel {
    AppModel(shared: Rig.sharedURL, folder: folder, defaults: UserDefaults(suiteName: suite)!, backend: fake,
             online: false, now: { "2026-11-18" })
  }

  @Test func aLapsedSendIsHeldAsUncertainUntilTryNow() async throws {
    let fake = FakeBackend([], availability: .available)
    let first = model(fake)
    var job = CloudJob(id: "job-r10", kind: "booklet", feature: "F4_booklet", payload: Rig.json(["work": "w1"]),
                       deviceId: first.prefs.deviceId, now: Date(), approved: true)
    // The send went out, then the app closed: the claim ran out with no answer saved.
    job.status = .running
    job.claimUntil = Date().addingTimeInterval(-60)
    try await first.jobStore.save(job)

    let app = model(fake)
    await app.runQueue()
    let held = try #require(app.jobs.first { $0.id == job.id })
    #expect(held.status == .failed && held.uncertain == true)
    #expect(fake.requests.isEmpty, "a lapsed send is never sent again by itself")
    #expect(app.jobNote(held) == S.t("job.uncertain"))
    #expect(app.canTryNow(held))
    #expect(app.jobNote(CloudJob(id: "x", kind: "booklet", feature: "F4_booklet", payload: Rig.json([String: Any]()), deviceId: "d", now: Date())) == nil)

    // A restart keeps the mark.
    let again = model(fake)
    await again.refreshJobs()
    #expect(again.jobs.first { $0.id == job.id }?.uncertain == true)

    // Retry sends the same job again, not a new one, and the mark goes.
    await again.retryJob(try #require(again.jobs.first { $0.id == job.id }))
    let sent = try #require(again.jobs.first { $0.id == job.id })
    #expect(sent.status == .waiting && sent.uncertain != true)
    #expect(again.jobs.filter { $0.kind == "booklet" }.count == 1)
  }
}
