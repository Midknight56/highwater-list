import Foundation
import HighwaterLogic
import Testing

struct OfferReadyScanTests {
  @Test func offerRowGolden() {
    for c in cases("offer_row") {
      let i = c.input as! [String: Any]
      let r = OfferCheck.row(line: int(i["line"])!, paid: int(i["paid"])!)
      let e = c.expect as! [String: Any]
      #expect(r.cutPctText == e["cut_pct"] as! String, "\(c.name)")
      #expect(r.paidInFull == (str(e["note"]) == "paid_in_full"), "\(c.name)")
    }
  }

  @Test func offerFlatGolden() {
    for c in cases("offer_flat") {
      let rows = (c.input as! [[String: Any]]).map { OfferLine(line: int($0["line"])!, paid: int($0["paid"])!) }
      #expect(OfferCheck.flatFlag(rows) == (c.expect as! Bool), "\(c.name)")
    }
  }

  @Test func readyCheckGolden() {
    for c in cases("ready_check") {
      let i = c.input as! [String: Any]
      let items: [ReadyItem] = decode(i["items"]!)
      let r = ReadyCheck.check(items, pairs: int(i["pairs"])!)
      let e = c.expect as! [String: Any]
      #expect(r.unconfirmed == int(e["unconfirmed"]) && r.uncheckedPrice == int(e["unchecked_price"]) && r.noAge == int(e["no_age"]), "\(c.name)")
      #expect(r.pairs == int(e["pairs"]) && r.noCondition == int(e["no_condition"]) && r.noPhoto == int(e["no_photo"]), "\(c.name)")
      #expect(r.ready == (e["ready"] as! Bool) && r.empty == (e["empty"] as! Bool), "\(c.name)")
    }
  }

  @Test func personalScanGolden() {
    for c in cases("personal_scan") {
      let i = c.input as! [String: Any]
      let values: PersonalValues = decode(i["values"] ?? [String: String]())
      let kind = PersonalScan.Kind(rawValue: i["kind"] as? String ?? "text")!
      #expect(PersonalScan.hit(i["text"] as! String, values: values, kind: kind) == (c.expect as! Bool), "\(c.name)")
    }
  }

  @Test func scanNamesTheReason() {
    let v = PersonalValues(insuredName: "Adrian Ferguson", address: "12 Palm Road\nKingston", policyNumber: "HO-4471 220")
    #expect(PersonalScan.reason("note about 12 palm road", values: v) == .value)
    #expect(PersonalScan.reason("mail pat@example.com", values: v) == .email)
    #expect(PersonalScan.reason("call +1 902 555 0142", values: v) == .phone)
    #expect(PersonalScan.reason("Named Insured: Pat", values: v, kind: .page) == .pageLabel)
    #expect(PersonalScan.reason("Named Insured: Pat", values: v, kind: .text) == nil)
  }

  @Test func offerSummaryHoldsBackAndFlags() {
    let t = "2026-11-17T12:00:00.000Z"
    func item(_ id: String, _ unit: Int, paid: Int?, cat: String) -> Item {
      Item(id: id, roomId: "r", name: id, qty: 1, category: cat, unitPriceMinor: unit, priceState: .confirmed,
           priceOrigin: "typed", priceChecked: true, insurerPaidMinor: paid, createdAt: t, updatedAt: t)
    }
    let s = OfferCheck.summary([
      item("a", 45000, paid: 29250, cat: "furniture"),
      item("b", 20000, paid: 20000, cat: "jewelry_watches"),
      item("c", 10000, paid: 5000, cat: "jewelry_watches"),
      item("d", 10000, paid: nil, cat: "other"),
    ])
    #expect(s.rows.map(\.id) == ["a", "b", "c"])
    #expect(s.heldBack == 15750 + 5000)
    #expect(s.notCut == ["c"])
    #expect(s.flat == false)
  }
}
