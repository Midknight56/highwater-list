import Foundation
import HighwaterLogic
import HybridKit
import HybridKitTesting
import Testing
@testable import Highwater_List

/// HW-IOS-GAPS 7.10, Sign in with Apple (spec A lines 444, 886 to 887, 2268, 2902; App Review guideline 4.8): on iPhone,
/// beside Link Google. The Apple answer is linked to the sign in in use with the same collision sheet as Google, and
/// link_start and link_end say provider apple.
@MainActor
struct AppleLinkTests {
  let w = SyncWire()
  let linker = FakeLinker()
  static let token = AppleToken(idToken: "id", rawNonce: "nonce", fullName: nil)

  init() { w.app.linker = linker }

  func events(_ name: String) -> [[String: TelemetryValue]] { w.app.telemetry.ring.filter { $0.name == name }.map(\.params) }

  @Test func anAppleLinkThatWorksEndsOkWithProviderApple() async {
    #expect(await w.app.linkApple(.token(Self.token)) == .linked)
    #expect(linker.appleTokens == [Self.token])
    #expect(events("link_start") == [["provider": .word("apple")]])
    #expect(events("link_end") == [["provider": .word("apple"), "ok": .word("1"), "choice": .word("this")]])
    #expect(w.app.accountKind == "apple")
  }

  @Test func anAppleAccountWithItsOwnListShowsBothCountsAndKeepThisSaysApple() async {
    linker.appleAnswer = .inUse(LinkHandle("other"))
    linker.theirs = 4
    #expect(await w.app.linkApple(.token(Self.token)) == .clash(theirs: 4, saved: "2026-11-18T14:05:00.000Z"))
    w.app.keepThisList()
    #expect(events("link_end") == [["provider": .word("apple"), "ok": .word("0"), "choice": .word("this")]])
  }

  @Test func closingTheAppleSheetEndsCancelled() async {
    #expect(await w.app.linkApple(.cancelled) == .cancelled)
    #expect(events("link_start").count == 1)
    #expect(events("link_end") == [["provider": .word("apple"), "ok": .word("0"), "reason": .word("cancelled")]])
    #expect(linker.appleTokens.isEmpty)
  }

  @Test func aFailedAppleAnswerEndsFailed() async {
    #expect(await w.app.linkApple(.failed) == .failed)
    #expect(events("link_end") == [["provider": .word("apple"), "ok": .word("0"), "reason": .word("failed")]])
    #expect(linker.appleTokens.isEmpty)
  }

  @Test func theNonceIsSentAsItsSha256() {
    #expect(AppleNonce.sha256("abc") == "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")
    let n = AppleNonce.make()
    #expect(n.count == 32 && n != AppleNonce.make())
  }
}
