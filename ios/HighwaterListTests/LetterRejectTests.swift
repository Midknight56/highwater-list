import Foundation
import HighwaterLogic
import HybridKit
import HybridKitTesting
import Testing
@testable import Highwater_List

/// A checked opening appears above the standard letter. Refused answers fall back to the standard letter.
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

  @Test(arguments: [AnswerSource.onDevice, .inCloud])
  func aGoodLetterIsKept(_ source: AnswerSource) async {
    let good = "Please help me with my claim after the hurricane."
    let r = Rig(steps: [.answer(good, source: source)], availability: source == .onDevice ? .available : .appleIntelligenceNotEnabled)
    if source == .inCloud { r.cloudOn(text: ["F6_letter"]) }
    let asks: [Letter.Ask] = [.adjusterVisit, .moreTime]
    guard case let .draft(body, side, _) = await r.app.writeLetterDraft(asks: asks) else {
      Issue.record("A good opening was refused")
      return
    }
    #expect(body == good + "\n\n" + r.app.builtinLetterBody(asks: asks))
    #expect(side == (source == .onDevice ? .device : .cloud))
  }

  @Test func otherCauseUsesLossAndTheSharedPrompt() async throws {
    let opening = "Please help me with my claim after the loss."
    let r = Rig(steps: [.answer(opening, source: .onDevice)], claim: false)
    #expect(r.app.startClaim(lossDate: "2026-10-28", cause: "other", currency: "USD", places: 2, home: "house"))
    let asks: [Letter.Ask] = [.advance]
    guard case let .draft(body, _, _) = await r.app.writeLetterDraft(asks: asks) else {
      Issue.record("A good opening for the other cause was refused")
      return
    }
    #expect(body == opening + "\n\n" + r.app.builtinLetterBody(asks: asks))
    let request = try #require(r.fake.requests.first)
    let prompt = try String(contentsOf: Rig.sharedURL.appending(path: "prompts/f6_letter.txt"), encoding: .utf8)
    #expect(request.prompt == prompt.replacingOccurrences(of: "{cause}", with: "loss").trimmingCharacters(in: .whitespacesAndNewlines))
  }
}
