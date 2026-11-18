import Foundation
import HighwaterLogic
import HybridKit
import HybridKitTesting
import Testing
@testable import Highwater_List

/// HW-IOS-GAPS 7.10, S19 Sign out (web `account.ts` signOut and S19More, Android `MoreActs.kt` `signOutAccount`):
/// sign_out_start, the account signs out, sign_out_end ok 1. The list stays on this device. Before it, the sheet says
/// how many changes are not sent yet.
@MainActor
struct SignOutTests {
  let w = SyncWire()
  let linker = FakeLinker()

  init() { w.app.linker = linker }

  func names() -> [String] { w.app.telemetry.ring.map(\.name).filter { $0.hasPrefix("sign_out") } }

  @Test func signOutLogsStartThenEndAndSignsOut() async {
    _ = w.addItem("sofa")
    await w.app.syncAccount()
    #expect(w.app.signedIn)
    await w.app.signOutAccount()
    #expect(names() == ["sign_out_start", "sign_out_end"])
    #expect(w.app.telemetry.ring.last { $0.name == "sign_out_end" }?.params == ["ok": .word("1")])
    #expect(linker.signedOut && !w.app.signedIn)
    #expect(w.app.items.map(\.name) == ["sofa"])
  }

  @Test func theWarningCountsChangesNotSentYet() async {
    await w.app.syncAccount()
    #expect(w.app.signOutWarning == nil)
    w.fake.set(online: false)
    _ = w.addItem("sofa")
    let n = w.app.pendingSync
    #expect(n > 0)
    #expect(w.app.signOutWarning == S.t("more.sign_out_warn", ["n": "\(n)"]))
  }
}
