import Foundation
import HighwaterLogic
import HybridKit
import HybridKitTesting
import Testing
@testable import Highwater_List

/// HW-IOS-GAPS 8.7 (R33, web letter-reject.spec.ts, Android LetterRejectTest): a letter with a slot the app does not
/// know, or bare digits, never becomes the letter; a good one is kept, so the checks do not just refuse all.
@MainActor
struct LetterRejectTests {
  func base() -> String { Rig().app.builtinLetterBody(asks: []) }

  @Test func anUnknownSlotNeverBecomesTheLetter() async {
    let bad = base() + "\n\nMy claim number is {{CLAIM_NUMBER}}."
    let r = Rig(steps: [.answer(bad, source: .onDevice), .answer(bad, source: .onDevice)])
    guard case let .builtin(body) = await r.app.writeLetterDraft(asks: []) else { Issue.record("expected the built in letter"); return }
    #expect(!body.contains("CLAIM_NUMBER"))
  }

  @Test func bareDigitsNeverBecomeTheLetter() async {
    let bad = base() + "\n\nI lost 14 items worth 2300 dollars."
    let r = Rig(steps: [.answer(bad, source: .onDevice), .answer(bad, source: .onDevice)])
    guard case let .builtin(body) = await r.app.writeLetterDraft(asks: []) else { Issue.record("expected the built in letter"); return }
    #expect(!body.contains("2300") && !body.contains("14 items"))
  }

  @Test func aGoodLetterIsKept() async {
    let good = base() + "\n\nThe water came in over one night."
    let r = Rig(steps: [.answer(good, source: .onDevice)])
    guard case let .draft(body, _, _) = await r.app.writeLetterDraft(asks: []) else { Issue.record("a good letter was refused"); return }
    #expect(body == good)
  }
}
