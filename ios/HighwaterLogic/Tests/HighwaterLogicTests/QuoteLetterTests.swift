import Foundation
import HighwaterLogic
import Testing

struct QuoteLetterTests {
  @Test func quoteCheckGolden() {
    for c in cases("quote_check") {
      let i = c.input as! [String: Any]
      let pages: [SentPage] = decode(i["pages"]!)
      let r = QuoteCheck.findQuote(pages, i["quote"] as! String, amountText: str(i["amount_text"]), timingText: str(i["timing_text"]))
      let e = c.expect as! [String: Any]
      if e["found"] as! Bool {
        #expect(r == .found(page: int(e["page"])!, endPage: int(e["end_page"])!, places: int(e["places"])!), "\(c.name)")
      } else {
        if case .found = r { Issue.record("should be dropped: \(c.name)") }
      }
    }
  }

  @Test func numberWordsGolden() {
    for c in cases("number_words") {
      #expect(QuoteCheck.numberFromWords(c.input as! String) == int(c.expect), "\(c.name)")
    }
  }

  @Test func timingDaysGolden() {
    for c in cases("timing_days") {
      let r = QuoteCheck.timingDays(c.input as! String)
      let e = c.expect as! [String: Any]
      #expect(r.days == int(e["days"]) && r.dateMode == e["date_mode"] as! String, "\(c.name)")
    }
  }

  @Test func numbersAUserStated() {
    #expect(QuoteCheck.numbersIn("microwave 2 years, two bar stools, ninety nine cups") == [2, 2, 99])
    #expect(QuoteCheck.numbersIn("55 inch tv, 3 years old") == [55, 3])
    #expect(QuoteCheck.numbersIn("sofa") == [])
  }

  @Test func scansAndReadablePages() {
    #expect(QuoteCheck.isScan(["short", "also short"]))
    #expect(!QuoteCheck.isScan([String(repeating: "word ", count: 60)]))
    #expect(!QuoteCheck.pageReadable("12 34"))
    #expect(QuoteCheck.pageReadable("The policy pays for loss of personal property."))
  }

  @Test func amountIsAWholeToken() {
    #expect(QuoteCheck.amountInQuote("USD 1500.50", "limit USD 1500.50 total"))
    #expect(!QuoteCheck.amountInQuote("USD 1500.50", "limit USD 11500.50 total"))
  }

  @Test func letterBuiltinGolden() throws {
    let tpl = try String(contentsOf: sharedURL.appending(path: "tables/letter_builtin.txt"), encoding: .utf8)
    for c in cases("letter_builtin") {
      let i = c.input as! [String: Any]
      let asks = (i["asks"] as! [String]).map { Letter.Ask(rawValue: $0)! }
      let body = Letter.builtinBody(tpl, estimates: i["estimates"] as! Bool, asks: asks)
      let e = c.expect as! [String: Any]
      for s in e["has"] as! [String] { #expect(body.contains(s), "\(c.name) has \(s)") }
      for s in e["not"] as! [String] { #expect(!body.contains(s), "\(c.name) not \(s)") }
      #expect(body.components(separatedBy: "\n\n").count == int(e["paragraphs"])!, "\(c.name)")
    }
  }

  @Test func aKeptPartAfterAFullStopGetsItsSpace() throws {
    let tpl = try String(contentsOf: sharedURL.appending(path: "tables/letter_builtin.txt"), encoding: .utf8)
    let body = Letter.builtinBody(tpl, estimates: true, asks: [.advance, .moreTime])
    #expect(body.contains("{{TOTAL_CONFIRMED}}. A further {{TOTAL_ESTIMATED}}"))
    #expect(!body.contains(".A further"))
  }

  @Test func letterDraftCheckGolden() {
    for c in cases("letter_check") {
      let i = c.input as! [String: Any]
      let r = Letter.checkDraft(i["text"] as! String, estimates: i["estimates"] as! Bool)
      #expect((r ?? "ok") == c.expect as! String, "\(c.name)")
    }
  }

  @Test func slotsFillAndAMissingPolicyNumberShowsABracket() throws {
    let tpl = try String(contentsOf: sharedURL.appending(path: "tables/letter_builtin.txt"), encoding: .utf8)
    let body = Letter.builtinBody(tpl, estimates: false, asks: [])
    let filled = Letter.fillSlots(body, values: ["LOSS_DATE": "October 28, 2026", "ITEM_COUNT": "24", "ROOM_COUNT": "5", "TOTAL_CONFIRMED": "$4,678.00"])
    #expect(!filled.contains("{{"))
    #expect(filled.contains("The list has 24 items from 5 rooms."))
    #expect(Letter.fillSlots("Policy {{POLICY_NUMBER}}", values: [:]) == "Policy [policy number]")
  }

  @Test func headBlockLeavesEmptyLinesOut() {
    let l = Letter.compose(Letter.Head(today: "November 17, 2026"), filledBody: "Body.")
    #expect(l == "November 17, 2026\n\nDear Claims Team,\n\nBody.\n\nSincerely,")
  }

  @Test func proofDueText() {
    #expect(Letter.proofDueText([], format: { $0 }) == "the date my policy sets")
    #expect(Letter.proofDueText(["2027-01-05", "2026-12-27"], format: { "on " + $0 }) == "on 2026-12-27")
  }
}
