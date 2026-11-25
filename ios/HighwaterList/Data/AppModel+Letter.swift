import Foundation
import HighwaterLogic
import HybridKit

extension LetterRec {
  static func displayBody(_ body: String, origin: String) -> String {
    origin == "device" || origin == "cloud" ? plainAnswer(body) : body
  }
}

/// The cover letter (S16): slots filled by code, never by a model.
extension AppModel {
  var letterTemplate: String {
    (try? String(contentsOf: shared.appending(path: "tables/letter_builtin.txt"), encoding: .utf8)) ?? ""
  }

  var roomsWithItems: Int { Set(confirmedItems.map(\.roomId)).count }

  var proofDue: String? {
    dues.filter { $0.card.deadlineTask == "proof_of_loss" }.compactMap(\.due.due).sorted().first
  }

  func slotValues() -> [String: String] {
    let t = totals
    var v: [String: String] = [
      "LOSS_DATE": claim.map { Dates.long($0.lossDate) } ?? "",
      "ITEM_COUNT": String(t.items),
      "ROOM_COUNT": String(roomsWithItems),
      "TOTAL_CONFIRMED": money(t.documented),
      "TOTAL_ESTIMATED": money(t.estimated),
      "PROOF_DUE_DATE": Letter.proofDueText(dues.filter { $0.card.deadlineTask == "proof_of_loss" }.compactMap(\.due.due)) { Dates.long($0) },
    ]
    if let p = page?.policyNumber, !p.isEmpty { v["POLICY_NUMBER"] = p }
    return v
  }

  func filledBody(_ body: String) -> String { Letter.fillSlots(body, values: slotValues()) }

  func letterHead() -> Letter.Head {
    Letter.Head(insuredName: page?.insuredName ?? "", address: page?.address ?? "", policyNumber: page?.policyNumber ?? "",
                claimNumber: page?.claimNumber ?? "", today: Dates.long(today()))
  }

  /// The whole text: head block, greeting, filled body, close.
  func composedLetter(body: String) -> String { Letter.compose(letterHead(), filledBody: filledBody(body)) }

  var missingPolicyNumber: Bool { (page?.policyNumber ?? "").isEmpty }

  func builtinLetterBody(asks: [Letter.Ask]) -> String {
    Letter.builtinBody(letterTemplate, estimates: totals.estimates > 0, asks: asks)
  }

  func saveLetter(body: String, asks: [Letter.Ask], origin: String, model: String?, edited: Bool) {
    let rec = LetterRec(body: body, asks: asks.map(\.rawValue), origin: origin, model: model, edited: edited, updatedAt: Dates.stamp())
    commitPrivate([("letter", "draft", rec)])
  }

  enum DraftResult {
    case draft(body: String, side: SourceChip.Side?, model: String?)
    case builtin(String)
    case needsSend(SendRequest)
  }

  /// "Write it": F6 on the device first. With no device model the cloud may write it, only when allowed and the
  /// person said yes to text sends; else the built in letter. The text is held until its checks pass.
  func writeLetterDraft(asks: [Letter.Ask], grantSend: Bool = false) async -> DraftResult {
    let canCloud = cloudBlock(text: "") == nil && online
    if grantSend, canCloud { grantText("F6_letter") }
    let cloudText = canCloud && consent.textFeatures.contains("F6_letter")
    let started = Date()
    let overLimit = limits.contains { $0.result?.status.kind == .over }
    let cause = claim.flatMap { labels.cause[$0.cause]?.lowercased() }.map { "a \($0)" } ?? "a storm"
    if !ai.gate.isReady, !cloudText, canCloud {
      // The text the person is shown is the prompt that goes, built from the same file and the same ask words as the web.
      let prompt = ai.prompts.f6(cause: cause, asks: asks.isEmpty ? "none" : asks.map(\.words).joined(separator: ", "), estimates: totals.estimates > 0, overLimit: overLimit)
      return .needsSend(sendRequest(feature: "F6_letter", text: prompt))
    }
    let r = await ai.writeLetter(cause: cause, asks: asks, estimates: totals.estimates > 0, overLimit: overLimit, template: letterTemplate, cloudText: cloudText)
    await refreshLedger()
    let ms = Int(Date().timeIntervalSince(started) * 1000)
    switch r {
    case let .success(s):
      log("letter_end", ["source": .word(Self.sourceWord(s.source)), "ms": .word(Self.msWord(ms)), "ok": .word("1")])
      return .draft(body: s.value, side: Self.side(s.source, reported: s.reported) ?? .device, model: s.model)
    case .failure:
      log("letter_end", ["source": .word("builtin"), "ms": .word(Self.msWord(ms)), "ok": .word("0")])
      return .builtin(builtinLetterBody(asks: asks))
    }
  }
}
