import Foundation
import HighwaterLogic
import Testing

struct TotalsTests {
  @Test func totalsGolden() {
    for c in cases("totals") {
      let rows: [PricedRow] = decode((c.input as! [String: Any])["rows"]!)
      let t = Sums.totals(rows)
      let e = c.expect as! [String: Any]
      let got: [Int] = [t.items, t.documented, t.estimated, t.checked]
      let want: [Int] = [int(e["items"])!, int(e["documented"])!, int(e["estimated"])!, int(e["checked"])!]
      #expect(got == want, "\(c.name)")
    }
  }

  @Test func midRoundsHalfUp() {
    #expect(Sums.mid(380, 520) == 450)
    #expect(Sums.mid(5, 10) == 8)
    #expect(Sums.mid(100, 101) == 101)
  }

  @Test func fillIsTheShareOfCheckedPrices() {
    let a = PricedRow(qty: 1, confirmed: true, priceState: .confirmed, unitPriceMinor: 100, priceChecked: true)
    let b = PricedRow(qty: 1, confirmed: true, priceState: .confirmed, unitPriceMinor: 100, priceChecked: false)
    #expect(Sums.totals([a, b]).fill == 0.5)
    #expect(Sums.totals([]).fill == 0)
  }

  @Test func limitStatusGolden() {
    for c in cases("limit_status") {
      let i = c.input as! [String: Any]
      let s = Limits.status(listed: int(i["listed"])!, amount: int(i["amount"])!, covered: int(i["covered"])!)
      let e = c.expect as! [String: Any]
      #expect(s.kind.rawValue == e["status"] as! String && s.diff == int(e["diff"])!, "\(c.name)")
    }
  }

  @Test func limitListedGolden() {
    for c in cases("limit_listed") {
      let i = c.input as! [String: Any]
      let card: LimitCard = decode(i["card"]!)
      let items: [PricedRow] = decode(i["items"]!)
      let r = Limits.listed(card: card, items: items)
      if c.expect is NSNull { #expect(r == nil, "\(c.name)"); continue }
      let e = c.expect as! [String: Any]
      #expect(r?.listed == int(e["listed"]) && r?.covered == int(e["covered"]) && r?.missing == int(e["missing"]), "\(c.name)")
      #expect(r?.status.kind.rawValue == e["status"] as? String && r?.status.diff == int(e["diff"]), "\(c.name)")
    }
  }
}
