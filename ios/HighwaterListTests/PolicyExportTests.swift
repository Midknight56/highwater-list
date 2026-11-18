import Foundation
import HighwaterLogic
import HybridKit
import HybridKitTesting
import PDFKit
import Testing
@testable import Highwater_List

@MainActor
struct PolicyExportTests {
  static var booklet: URL { Rig.sharedURL.appending(path: "fixtures/walkthrough/policy-wording.pdf") }

  static func cards(_ quote3: String? = nil) -> String {
    let q1 = "For this wording, the total limit for the selected furniture items is USD 500.50."
    let q2 = "A proof of loss is due within sixty (60) calendar days after the date of loss."
    let q3 = quote3 ?? "A repair report is due within ten (10) business days after a written request."
    return Rig.json(["more_possible": false, "cards": [
      ["kind": "sub_limit", "title": "Furniture limit", "quote": q1, "page": 1, "amount_text": "USD 500.50", "timing_text": NSNull()],
      ["kind": "deadline", "title": "Proof of loss", "quote": q2, "page": 2, "amount_text": NSNull(), "timing_text": "within sixty (60) calendar days"],
      ["kind": "deadline", "title": "Repair report", "quote": q3, "page": 3, "amount_text": NSNull(), "timing_text": "within ten (10) business days"],
    ]])
  }

  /// The three cards, changed by `edit` before they are sent as the model's answer.
  static func cards(editing edit: (inout [[String: Any]]) -> Void) -> String {
    var root = try! JSONSerialization.jsonObject(with: Data(cards().utf8)) as! [String: Any]
    var list = root["cards"] as! [[String: Any]]
    edit(&list)
    root["cards"] = list
    return Rig.json(root)
  }

  func sent(_ r: Rig) async {
    guard case let .success(draft) = r.app.analyzeBooklet(url: Self.booklet) else { Issue.record("booklet not read"); return }
    await r.app.sendBooklet(draft, request: r.app.bookletRequest(draft))
  }

  @Test func theWalkthroughBookletIsReadPageByPage() {
    let r = Rig()
    guard case let .success(d) = r.app.analyzeBooklet(url: Self.booklet) else { Issue.record("booklet not read"); return }
    #expect(d.pages.count == 3 && d.selected.count == 3 && d.noText == 0)
  }

  @Test func aBrokenFileIsRefusedWithPlainWords() throws {
    let r = Rig()
    let junk = FileManager.default.temporaryDirectory.appending(path: "junk-\(UUID().uuidString).pdf")
    try Data("not a pdf".utf8).write(to: junk)
    guard case let .failure(e) = r.app.analyzeBooklet(url: junk) else { Issue.record("a junk file must fail"); return }
    #expect(e == .broken)
    #expect(AppModel.BookletError.broken.words == "This file could not be opened.")
  }

  @Test func aPageWithThePolicyNumberStartsLeftOut() {
    let r = Rig()
    _ = r.app.savePage(PersonalPage(policyNumber: "furniture items", updatedAt: Dates.stamp()))
    guard case let .success(d) = r.app.analyzeBooklet(url: Self.booklet) else { Issue.record("booklet not read"); return }
    #expect(d.pages[0].state == .personal)
    var x = d
    r.app.toggle(1, in: &x)
    #expect(x.pages[0].state == .personal)
  }

  @Test func theSendFileHoldsOnlyTextWithOriginalPageNumbers() {
    let r = Rig()
    guard case let .success(d) = r.app.analyzeBooklet(url: Self.booklet) else { Issue.record("booklet not read"); return }
    let file = r.app.buildSendFile(d.selected)
    let doc = PDFDocument(data: file.data)
    #expect(doc?.pageCount == 3 && file.pageMap == [1, 2, 3])
    #expect(doc?.string?.contains("Page 2") == true && doc?.string?.contains("proof of loss") == true)
    #expect((doc?.documentAttributes?[PDFDocumentAttribute.titleAttribute] as? String).map(\.isEmpty) ?? true)
  }

  @Test func partsAreTwentyPagesWithOneOfOverlap() {
    let parts = AppModel.parts(of: Array(1...45))
    #expect(parts.map(\.count) == [20, 20, 7] && parts[1].first == parts[0].last && parts[2].first == parts[1].last)
  }

  @Test func theBookletBecomesRuleCardsOnlyWhenTheQuoteIsInTheBookletsOwnWords() async {
    let r = Rig(steps: [.answer(Self.cards(), source: .inCloud, model: "gemini-4-hydrogen")])
    r.cloudOn()
    await sent(r)
    #expect(r.app.cards.count == 3)
    let limit = r.app.cards.first { $0.kind == "sub_limit" }!
    #expect(limit.amountMinor == 50050 && limit.scope == "quote_only" && !limit.inUse && limit.page == 1)
    let proof = r.app.cards.first { $0.title == "Proof of loss" }!
    #expect(proof.days == 60 && proof.dateMode == "calendar_days")
    let repair = r.app.cards.first { $0.title == "Repair report" }!
    #expect(repair.days == nil && repair.dateMode == "quote_only")
    #expect(r.app.lastBooklet?.words.hasPrefix("3 rules found, 0 dropped. ") == true)
    #expect(r.app.lastBooklet?.words.contains(" pages read, ") == true)
    #expect(r.app.ledgerCounts["F4_booklet"]?.cloud == 1)
  }

  @Test func aQuoteThatIsNotInTheBookletIsDroppedAndCounted() async {
    let r = Rig(steps: [.answer(Self.cards("A repair report is due within ten (10) business days after a verbal request."), source: .inCloud, model: "gemini-4-hydrogen")])
    r.cloudOn()
    await sent(r)
    #expect(r.app.cards.count == 2 && r.app.lastBooklet?.dropped == 1)
    #expect(r.app.lastBooklet?.words.hasPrefix("2 rules found, 1 dropped. ") == true)
  }

  @Test func aRuleLeftOutIsKeptWithItsReasonAndTheSheetListsIt() async throws {
    let off = "A repair report is due within ten (10) business days after a verbal request."
    let r = Rig(steps: [.answer(Self.cards(off), source: .inCloud, model: "gemini-4-hydrogen")])
    r.cloudOn()
    await sent(r)
    let o = try #require(r.app.lastBooklet)
    #expect(o.left == [AIChecks.LeftCard(kind: "deadline", title: "Repair report", quote: off, why: .quote)])
    #expect(o.dropped == o.left.count)
    let sheet = o.leftEntries
    #expect(sheet.map(\.title) == ["Repair report"] && sheet.map(\.reason) == ["Its quoted words are not in your PDF."] && sheet.map(\.quote) == [off])
    #expect(S.t("booklet.left_title") == "Rules left out")
  }

  @Test func anAmountOrATimeLimitThatIsNotInTheQuotedWordsIsListedWithThatReason() async throws {
    let answer = Self.cards { list in
      list[0]["amount_text"] = "USD 900.00"
      list[1]["timing_text"] = "within ninety (90) calendar days"
    }
    let r = Rig(steps: [.answer(answer, source: .inCloud, model: "gemini-4-hydrogen")])
    r.cloudOn()
    await sent(r)
    let o = try #require(r.app.lastBooklet)
    #expect(o.left.map(\.why) == [.amount, .timing] && r.app.cards.count == 1)
    #expect(o.leftEntries.map(\.reason) == ["Its amount is not in its quoted words.", "Its time limit is not in its quoted words."])
  }

  @Test func whenEveryRuleFailsTheCheckTheRulesAreStillListed() async throws {
    let answer = Self.cards { list in
      for i in list.indices { list[i]["quote"] = "Words that are nowhere in the booklet, number \(i)." }
    }
    let r = Rig(steps: [.answer(answer, source: .inCloud, model: "gemini-4-hydrogen")])
    r.cloudOn()
    await sent(r)
    let o = try #require(r.app.lastBooklet)
    #expect(r.app.cards.isEmpty && o.kept == 0 && o.left.count == 3 && o.left.allSatisfy { $0.why == .quote })
    #expect(o.words == S.t("booklet.failed"), "as web: no rule kept is a failed read; the left out list still opens")
    #expect(o.leftEntries.map(\.title) == ["Furniture limit", "Proof of loss", "Repair report"])
  }

  @Test func theQuotaWaitKeepsTheJobAndMakesNoCards() async {
    let r = Rig(steps: [.http(429), .http(429), .http(429), .http(429)])
    r.cloudOn()
    await sent(r)
    #expect(r.app.cards.isEmpty)
    let job = r.app.jobs.first { $0.kind == "booklet" }
    #expect(job != nil && job?.status != .done)
    #expect(r.app.jobState(job!).hasPrefix("Waiting"))
  }

  @Test func aRuleDoesNotChangeANumberUntilItIsUsed() async {
    let r = Rig(steps: [.answer(Self.cards(), source: .inCloud, model: "gemini-4-hydrogen")])
    r.cloudOn()
    r.add("Sofa", price: 60000)
    await sent(r)
    var limit = r.app.cards.first { $0.kind == "sub_limit" }!
    #expect(r.app.limits.isEmpty && !r.app.canUse(limit, ticked: true))
    limit.scope = "whole_claim"
    #expect(!r.app.canUse(limit, ticked: false) && r.app.canUse(limit, ticked: true))
    r.app.useRule(limit)
    #expect(r.app.limits.count == 1)
    #expect(r.app.limits[0].result?.status.kind == .over && r.app.limits[0].result?.status.diff == 9950)
    #expect(r.app.limitWords(r.app.limits[0]).contains("over by"))
  }

  @Test func theProofOfLossDateComesFromTheLossDate() async {
    let r = Rig(steps: [.answer(Self.cards(), source: .inCloud, model: "gemini-4-hydrogen")])
    r.cloudOn()
    await sent(r)
    var proof = r.app.cards.first { $0.title == "Proof of loss" }!
    proof.deadlineTask = "proof_of_loss"; proof.countsFrom = "loss_date"
    #expect(r.app.canUse(proof, ticked: true))
    r.app.useRule(proof)
    #expect(r.app.nextDue?.due.due == "2026-12-27" && r.app.nextDue?.due.words == "40 days left")
    #expect(r.app.proofDue == "2026-12-27")
    #expect(r.app.dueChange(newLossDate: "2026-11-01").first?.after == Dates.medium("2026-12-31"))
  }

  /// "What is due" shows Other while nothing is picked, and the card saves what it shows (Android ScreensCard.kt store).
  @Test func aDeadlineWithNothingPickedForWhatIsDueSavesOther() async {
    let r = Rig(steps: [.answer(Self.cards(), source: .inCloud, model: "gemini-4-hydrogen")])
    r.cloudOn()
    await sent(r)
    var proof = r.app.cards.first { $0.title == "Proof of loss" }!
    proof.deadlineTask = nil; proof.dateMode = "calendar_days"; proof.days = 60; proof.countsFrom = "loss_date"
    #expect(r.app.canUse(proof, ticked: true))
    r.app.useRule(proof)
    #expect(r.app.card(proof.id)?.deadlineTask == "other")
    var other = r.app.cards.first { $0.kind == "deadline" && $0.id != proof.id } ?? proof
    other.deadlineTask = nil
    r.app.notMine(other)
    #expect(r.app.card(other.id)?.deadlineTask == "other")
  }

  /// The reason under a greyed Use this rule (Android ScreensCard.kt :226 to :228, web S14Card.tsx :112 to :114).
  @Test func theGreyedReasonNamesWhatIsMissing() async {
    let r = Rig(steps: [.answer(Self.cards(), source: .inCloud, model: "gemini-4-hydrogen")])
    r.cloudOn()
    await sent(r)
    var limit = r.app.cards.first { $0.kind == "sub_limit" }!
    var date = r.app.cards.first { $0.kind == "deadline" }!
    #expect(r.app.ruleWhyKey(limit, read: false, ticked: true) == "card.why_read")
    #expect(r.app.ruleWhyKey(limit, read: true, ticked: false) == "card.why_tick")
    limit.scope = "quote_only"
    #expect(r.app.ruleWhyKey(limit, read: true, ticked: true) == "card.why_limit")
    date.dateMode = nil
    #expect(r.app.ruleWhyKey(date, read: true, ticked: true) == "card.why_date")
    date.dateMode = "quote_only"
    #expect(r.app.ruleWhyKey(date, read: true, ticked: true) == "card.no_math")
    #expect(r.app.ruleNoMath(date))
    date.dateMode = nil
    #expect(!r.app.ruleNoMath(date), "no mode picked: why_date, not no_math")
  }

  @Test func theCsvIsTheGoldenByteForByte() throws {
    let r = Rig(claim: false)
    #expect(r.app.loadWalkthrough())
    let made = Data(Csv.build(r.app.items.map(\.csv), rooms: r.app.rooms.map(\.csv), places: r.app.places, labels: r.app.labels).utf8)
    #expect(made == (try Data(contentsOf: Rig.sharedURL.appending(path: "fixtures/logic/walkthrough.csv"))))
  }

  @Test func thePdfHasTheTotalsAndEveryPageSaysItsNumber() throws {
    let r = Rig(claim: false)
    #expect(r.app.loadWalkthrough())
    let snap = Exporter.Snapshot(claim: r.app.claim!, rooms: r.app.rooms, items: r.app.items.map(\.csv), page: nil, labels: r.app.labels, paper: "letter",
                                 exportDate: "2026-11-17", locale: Locale(identifier: "en_US"), includePhotos: false, thumbnail: { _ in nil }, letterText: nil)
    let data = Exporter.contentsPDF(snap)
    let doc = try #require(PDFDocument(data: data))
    let text = doc.string ?? ""
    #expect(text.contains("Highwater List") && text.contains("By room") && text.contains("Total documented: $4,678.00"))
    #expect(text.contains("Brand or") && text.contains("What happened") && text.contains("Price is"))
    #expect(text.contains("Page 1 of \(doc.pageCount)") && text.contains("Made with Highwater List on"))
    #expect(Int(doc.page(at: 0)!.bounds(for: .mediaBox).width) == 612)
  }

  @Test func theLetterPdfCarriesTheFilledText() throws {
    let data = Exporter.letterPDF(text: "Dear Claims Team,\n\nThe list has 24 items.", paper: "a4", exportDate: "2026-11-17", locale: Locale(identifier: "en_US"))
    #expect(PDFDocument(data: data)?.string?.contains("The list has 24 items.") == true)
  }

  @Test func exportedFilesNeverOverwriteAnExistingName() throws {
    let folder = FileManager.default.temporaryDirectory.appending(path: "exp-\(UUID().uuidString)")
    try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
    let a = try Exporter.write(Data("a".utf8), localDate: "2026-11-17", kind: .csv, folder: folder)
    let b = try Exporter.write(Data("b".utf8), localDate: "2026-11-17", kind: .csv, folder: folder)
    #expect(a.lastPathComponent == "highwater-list-2026-11-17.csv" && b.lastPathComponent == "highwater-list-2026-11-17 (2).csv")
    #expect(try Data(contentsOf: a) == Data("a".utf8))
  }

  @Test func theOfferCheckShowsTheCutAndTheNotice() {
    let r = Rig()
    var i = r.add("Sofa", price: 45000)
    i.insurerPaidMinor = 29250
    r.app.commit([("item", i.id, i)])
    let s = OfferCheck.summary(r.app.items)
    #expect(s.rows.first?.offer.cutPctText == "35.0" && s.heldBack == 15750 && !s.flat)
  }

  @Test func theArchiveHoldsRecordsPrivateFieldsAndPhotos() throws {
    let r = Rig()
    r.add("Sofa")
    _ = r.app.savePage(PersonalPage(insuredName: "Pat Doe", updatedAt: Dates.stamp()))
    _ = r.app.addPhoto(data: AppModel.walkthroughRoomPhoto(), roomId: r.living.id)
    let url = try #require(r.app.makeArchive())
    let root = try #require(try JSONSerialization.jsonObject(with: Data(contentsOf: url)) as? [String: Any])
    #expect(root["format"] as? String == "highwater-list-copy")
    #expect((root["photos"] as? [[String: Any]])?.count == 1)
    #expect(String(data: try Data(contentsOf: url), encoding: .utf8)?.contains("Pat Doe") == true)
  }
}
