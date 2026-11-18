import Foundation
import HighwaterLogic
import HybridKit
import Testing
@testable import Highwater_List

/// Kit V48 (`blocked`): a job still refused after the one sign in refresh is no access, not a bad job. The lead's
/// notes (AppModel+Jobs.swift:140, S11Policy.swift:74, S22Ledger.swift:64): it says "Sign in again" and offers Try now.
@MainActor
struct BlockedJobTests {
  func job(_ status: CloudJob.Status, device: String) -> CloudJob {
    var j = CloudJob(id: "j1", kind: "booklet", feature: "F4_booklet", payload: "{}", deviceId: device, now: Date())
    j.status = status
    return j
  }

  @Test func aBlockedJobSaysSignInAgainAndOffersTryNow() {
    let r = Rig()
    let j = job(.blocked, device: r.app.prefs.deviceId)
    #expect(r.app.jobState(j) == "Sign in again")
    #expect(r.app.canTryNow(j))
    #expect(!r.app.canTryNow(job(.failed, device: r.app.prefs.deviceId)))
    #expect(r.app.canTryNow(job(.waiting, device: r.app.prefs.deviceId)))
  }
}
