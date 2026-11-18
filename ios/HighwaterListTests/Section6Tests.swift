import Foundation
import HighwaterLogic
import HybridKit
import Testing
@testable import Highwater_List

/// HW-IOS-GAPS section 6 (parity sweep) and row 7.8: the words web and Android show that iPhone did not, and the
/// events it logged twice.
@MainActor
struct Section6Tests {
  static let screens = URL(fileURLWithPath: #filePath).deletingLastPathComponent().deletingLastPathComponent().appending(path: "HighwaterList/Screens")
  func screen(_ name: String) throws -> String { try String(contentsOf: Self.screens.appending(path: name), encoding: .utf8) }

  /// 6.2: Skip logs tour_end once, with skipped 1.
  @Test func skipLogsTourEndOnce() throws {
    let r = Rig(claim: false)
    r.app.finishTour(skipped: true)
    let ends = r.app.telemetry.ring.filter { $0.name == "tour_end" }
    #expect(ends.count == 1)
    #expect(ends.first?.params["skipped"] == .word("1"))
    #expect(!(try screen("S01Tour.swift")).contains(#"log("tour_end""#), "the screen does not log it a second time")
  }

  /// 6.3: Delete in the room menu asks "Delete {name}?" first, even for an empty room.
  @Test func roomDeleteAsksFirst() throws {
    #expect(try screen("S04Room.swift").contains(#"S.t("room.delete_ask""#))
  }

  /// 6.4: a line no model could read says so and keeps the plain code row.
  @Test func aFailedLineReadSaysItIsSavedAsOneRow() async {
    let bad = AITests.lines([["name": "diamond ring", "qty": 1, "cat": "jewelry_watches", "age_years": NSNull(), "room": NSNull()]])
    let r = Rig(steps: [.answer("done", source: .onDevice), .answer(bad, source: .onDevice), .answer(bad, source: .onDevice)])
    guard case let .added(rows, _, note, _) = await r.app.submitLine("sofa", roomId: r.living.id) else { Issue.record("no rows"); return }
    #expect(rows.map(\.name) == ["sofa"])
    #expect(note == S.t("line.error"))
  }

  /// 6.5: a model written note says "Read it, then save." until it is saved.
  @Test func aModelNoteAsksToBeRead() throws {
    #expect(try screen("S07Item.swift").contains(#"S.t("item.read_note")"#))
  }

  /// 6.7: a booklet with no rule kept says it could not be read.
  @Test func aFailedBookletSaysAddLimitsByHand() throws {
    #expect(BookletOutcome(kept: 0, dropped: 3, sourceId: "s", unreadableParts: 0).words == S.t("booklet.failed"))
    #expect(BookletOutcome(kept: 2, dropped: 0, sourceId: "s", unreadableParts: 0).words != S.t("booklet.failed"))
    #expect(try screen("S11Policy.swift").contains(#"S.t("booklet.failed")"#), "a failed booklet job says it too")
  }

  /// 6.8: the rule card has a Title field.
  @Test func theRuleCardHasATitleField() throws {
    #expect(try screen("S11Policy.swift").contains(#"S.t("card.title_field")"#))
  }

  /// 6.9: "Making files" with Stop while the export runs.
  @Test func theExportSaysMakingFiles() throws {
    #expect(try screen("S17Export.swift").contains(#"S.t("export.running")"#))
  }

  /// 6.10: a moved loss date says where proof of loss moves, before the save.
  @Test func aMovedLossDateNamesTheProofOfLossDates() throws {
    let r = Rig()
    let now = Dates.stamp()
    let proof = RuleCard(id: Dates.newId(), kind: "deadline", title: "Proof of loss", quote: "A proof of loss is due within sixty (60) calendar days after the date of loss.",
                         page: 2, endPage: 2, origin: "cloud", sourceId: Dates.newId(), quoteSha256: AppModel.sha("proof"), amountText: nil, timingText: "within sixty (60) calendar days",
                         scope: "quote_only", scopeConfirmed: true, deadlineTask: "proof_of_loss", dateMode: "calendar_days", days: 60, countsFrom: "loss_date",
                         inUse: true, model: "gemini-4-hydrogen", createdAt: now, updatedAt: now)
    #expect(r.app.commit([("rule_card", proof.id, proof)]))
    let lossDate = try #require(r.app.claim?.lossDate)
    #expect(r.app.lossChangeWords(newLossDate: lossDate) == nil, "no move, no line")
    let moved = Dates.example(daysFromToday: -20)
    let words = try #require(r.app.lossChangeWords(newLossDate: moved))
    #expect(words.hasPrefix("Proof of loss moves from "))
    #expect(try screen("S19More.swift").contains("lossChangeWords"))
  }

  /// 6.11: the closed cloud says why, help off says so, and a refused cloud try says the cloud would not take it.
  @Test func theClosedCloudAndARefusedSendSayWhy() {
    let r = Rig()
    r.app.consent.cloudHelpOn = false
    #expect(r.app.cloudClosedWords() == S.t("err.cloud_help_off"))
    r.app.consent.cloudHelpOn = true
    r.app.answerEligibility(adult: false, country: "US")
    #expect(r.app.cloudClosedWords() == S.t("up.blocked", ["why": S.t("more.cloud_reason_age")]))
    #expect(AppModel.tryFailureWords(AIFailure(.forbidden), cloud: true) == S.t("err.cloud_refused"))
    #expect(AppModel.tryFailureWords(AIFailure(.deviceBusy), cloud: false) == S.t("gate.no_answer"))
  }

  /// 6.12 and 7.8: Keep or Drop that did not save says "Not saved, retry" on the row.
  @Test func aRowActionThatDidNotSaveSaysRetry() throws {
    let r = Rig()
    var i = r.add("Lamp")
    i.confirmed = false
    #expect(r.app.commit([("item", i.id, i)]))
    try Data("not json".utf8).write(to: r.app.store.url)
    r.app.store.load()
    #expect(r.app.keep([i.id], damage: "damaged") == false)
    #expect(r.app.drop([i.id]) == false)
    #expect(try screen("S04Room.swift").contains(#"S.t("common.not_saved")"#))
  }
}
