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

  @Test func cardsLeftOutAreListedWithQuoteAmountOrTiming() {
    let pages = [SentPage(page: 1, text: "The limit for furniture is USD 500.50 in total. A proof of loss is due within sixty (60) calendar days after the date of loss.")]
    let good = AIChecks.RawCard(kind: "deadline", title: "Proof of loss", quote: "A proof of loss is due within sixty (60) calendar days after the date of loss.",
                                timingText: "within sixty (60) calendar days")
    let badQuote = AIChecks.RawCard(kind: "duty", title: "Invented", quote: "Send photos within a week of the loss.")
    let badAmount = AIChecks.RawCard(kind: "sub_limit", title: "Furniture limit", quote: "The limit for furniture is USD 500.50 in total.", amountText: "USD 900")
    let badTiming = AIChecks.RawCard(kind: "deadline", title: "Proof of loss", quote: "A proof of loss is due within sixty (60) calendar days after the date of loss.",
                                     timingText: "within ten (10) business days")
    let r = AIChecks.checkCards([good, badQuote, badAmount, badTiming], pages: pages)
    #expect(r.kept == [.init(index: 0, page: 1, endPage: 1)] && r.dropped == 3)
    #expect(r.left.map(\.why) == [.quote, .amount, .timing])
    #expect(r.left[0] == .init(kind: "duty", title: "Invented", quote: "Send photos within a week of the loss.", why: .quote))
  }

  @Test func aCardThatFailsQuoteAndAmountIsLeftOutForItsQuote() {
    let pages = [SentPage(page: 1, text: "Something else entirely.")]
    let c = AIChecks.RawCard(kind: "sub_limit", title: String(repeating: "t", count: 100), quote: "The limit is USD 10.", amountText: "USD 99")
    let r = AIChecks.checkCards([c], pages: pages)
    #expect(r.left.map(\.why) == [.quote] && r.left[0].title.count == 80)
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

  @Test func letterDraftCheckGolden() throws {
    let rules = try #require(Letter.OpeningRules.load(shared: sharedURL))
    let prefix = "Please help me with my claim"
    let allowed = prefix + " after this recent home contents damage loss flood."
    #expect(rules.checkLetterOpening(allowed, cause: "flood") == .ok(allowed))
    #expect(rules.checkLetterOpening("Help me with my claim after the flood.", cause: "flood") == .rejected("schema"))

    for suffix in [
      "after the flood", "after the fire.", "after the flood and fire.", "after the flood fire.",
      "after the flood. Please help.", "after the flood!", "after the {{ITEM_COUNT}} flood.",
      "after the [flood].", "after the **flood**.", "after the flood\nhome.",
    ] {
      #expect(rules.checkLetterOpening(prefix + " " + suffix, cause: "flood") == .rejected("schema"), "\(suffix)")
    }
    let long = prefix + " after this recent home contents damage loss flood for me."
    #expect(rules.checkLetterOpening(long, cause: "flood") == .rejected("words"))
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
    _ = sharedURL
    let l = Letter.compose(Letter.Head(today: "November 17, 2026"), filledBody: "Body.")
    #expect(l == "November 17, 2026\n\nDear Claims Team,\n\nBody.\n\nSincerely,")
  }

  @Test func proofDueText() {
    _ = sharedURL
    #expect(Letter.proofDueText([], format: { $0 }) == "the date my policy sets")
    #expect(Letter.proofDueText(["2027-01-05", "2026-12-27"], format: { "on " + $0 }) == "on 2026-12-27")
  }
}
