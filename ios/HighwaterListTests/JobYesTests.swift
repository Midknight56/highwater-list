import Foundation
import HighwaterLogic
import HybridKit
import HybridKitTesting
import Testing
@testable import Highwater_List

/// 16.A2 (row 7.11): every send checks consent again, right before it goes. A queued job sends only with its own Send
/// (a grant for its exact content) while the cloud is open. Cloud help off takes the grants back; a later yes does not
/// revive them. As web `job-yes.test.ts` and Android `JobYesTest.kt`.
@MainActor
struct JobYesTests {
  static var booklet: URL { PolicyExportTests.booklet }

  /// Sends the booklet while offline, so the job waits in the queue with its grant.
  func queued(_ r: Rig) async -> CloudJob? {
    guard case let .success(draft) = r.app.analyzeBooklet(url: Self.booklet) else { Issue.record("booklet not read"); return nil }
    await r.app.sendBooklet(draft, request: r.app.bookletRequest(draft))
    return r.app.jobs.first { $0.kind == "booklet" }
  }

  /// Every model call the fake saw; these tests make no other call.
  func sends(_ r: Rig) -> Int { r.fake.requests.count }

  @Test func withItsOwnSendTheJobSends() async {
    let r = Rig(steps: [.answer(PolicyExportTests.cards(), source: .inCloud, model: "gemini-4-hydrogen")], online: false)
    r.cloudOn()
    let job = await queued(r)
    #expect(job?.isApproved == true)
    #expect(r.app.consent.fileGrants.count == 1)
    r.app.setOnline(true)
    await r.app.runQueue()
    #expect(sends(r) == 1)
  }

  @Test func aJobWhoseYesIsGoneNeverSendsAndFails() async {
    let r = Rig(steps: [.answer(PolicyExportTests.cards(), source: .inCloud, model: "gemini-4-hydrogen")], online: false)
    r.cloudOn()
    guard let job = await queued(r) else { return }
    r.app.consent.fileGrants = []
    r.app.saveConsent()
    r.app.setOnline(true)
    await r.app.runQueue()
    #expect(sends(r) == 0)
    #expect(r.app.jobs.first { $0.id == job.id }?.status == .failed)
  }

  @Test func cloudHelpOffThenOnDoesNotSendAJobLeftInTheQueue() async throws {
    let r = Rig(steps: [.answer(PolicyExportTests.cards(), source: .inCloud, model: "gemini-4-hydrogen")], online: false)
    r.cloudOn()
    guard let job = await queued(r) else { return }
    r.app.setCloudHelp(false)
    #expect(r.app.consent.fileGrants.isEmpty)
    #expect(r.app.grantFor(job.payload) == nil)
    // Jobs that outlived the off, one with no Send and one marked approved: neither sends on the new yes.
    _ = try await r.app.queue.enqueue(kind: "booklet", feature: "F4_booklet", target: "left", payload: job.payload, payloadRef: job.payloadRef)
    _ = try await r.app.queue.enqueue(kind: "booklet", feature: "F4_booklet", target: "left-approved", payload: job.payload, payloadRef: job.payloadRef, approved: true)
    r.cloudOn()
    r.app.setOnline(true)
    await r.app.runQueue()
    #expect(sends(r) == 0)
    #expect(r.app.jobs.allSatisfy { $0.status != .done })
  }

  @Test func aRetryKeepsItsYesOnlyWhileTheYesStands() async throws {
    let r = Rig(online: false)
    r.cloudOn()
    guard let job = await queued(r) else { return }
    // The same content under a new work id keeps its yes; the hash leaves the work id out.
    var other = try #require(try JSONSerialization.jsonObject(with: Data(job.payload.utf8)) as? [String: Any])
    other["work"] = "another-work"
    #expect(r.app.grantFor(Rig.json(other)) != nil)
    r.app.setCloudHelp(false)
    r.cloudOn()
    #expect(r.app.grantFor(Rig.json(other)) == nil)
    await r.app.retryJob(job)
    #expect(await r.app.jobStore.all().map(\.id) == [job.id])
  }

  @Test func onlyThePriceRangesHaveAStandingYesAndNeverTheBooklet() {
    let r = Rig()
    r.cloudOn()
    #expect(!r.app.standingYes("F8_price") && !r.app.standingYes("F4_booklet"))
    r.cloudOn(text: ["F8_price", "F4_booklet"])
    #expect(r.app.standingYes("F8_price"))
    #expect(!r.app.standingYes("F4_booklet"))
  }
}
