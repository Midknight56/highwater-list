import Foundation
import HybridKit
import HybridKitTesting
import Testing
@testable import Highwater_List

/// HW-IOS-GAPS 8.8 (R39, web attempt-cap.test.ts, Android AttemptCapTest): a queued cloud job that keeps failing is
/// tried 20 times; try 21 runs only after Try now.
struct AttemptCapTests {
  final class Calls: @unchecked Sendable {
    private let lock = NSLock()
    private var n = 0
    var count: Int { lock.withLock { n } }
    func fail(_ job: CloudJob, _ model: String) async throws -> String {
      lock.withLock { n += 1 }
      throw URLError(.timedOut)
    }
  }

  @Test func twentyTriesThenOnlyTryNow() async throws {
    let store = MemoryJobStore()
    let clock = FakeClock(Date(timeIntervalSince1970: 1_795_000_000))
    let signal = FakeSignal()
    let calls = Calls()
    let queue = CloudQueue(store: store, policy: AppModel.queuePolicy, clock: clock, signal: signal, cloudSwitch: signal,
                           deviceId: "phone-1", models: { _ in ["m-a"] }, hasStandingYes: { _ in true }, random: { 0 })
    await queue.register(kind: "booklet", handler: calls.fail)
    let job = try await queue.enqueue(kind: "booklet", feature: "F4_booklet", payload: "{}")
    for _ in 0..<30 {
      clock.advance(3600)
      try await queue.runDue()
    }
    #expect(calls.count == 20, "try 20 is allowed, then it stops")
    #expect(await store.all().first { $0.id == job.id }?.status == .failed)
    try await queue.runNow(id: job.id)
    #expect(calls.count == 21, "try 21 needs Try now")
  }
}
