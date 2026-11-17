import Foundation
import HighwaterLogic
import Testing

/// T42: the journeys of 16.A12 whose layer is "logic" run here on their data, as the web test does.
struct JourneyTests {
  nonisolated(unsafe) static let all: [[String: Any]] = {
    let dir = sharedURL.appending(path: "fixtures/journeys")
    let files = try! FileManager.default.contentsOfDirectory(at: dir, includingPropertiesForKeys: nil).filter { $0.pathExtension == "json" }
    return files.sorted { $0.lastPathComponent < $1.lastPathComponent }.map {
      try! JSONSerialization.jsonObject(with: Data(contentsOf: $0)) as! [String: Any]
    }
  }()

  @Test func thereAre48() {
    #expect(Self.all.map { $0["id"] as! String } == (1...48).map { String(format: "R%02d", $0) })
  }

  @Test func logicJourneys() {
    var ran = 0
    for j in Self.all where j["layer"] as? String == "logic" {
      let d = j["data"] as! [String: Any]
      let id = j["id"] as! String
      run(d["check"] as! String, d, id)
      ran += 1
    }
    #expect(ran == 14)
  }

  func run(_ check: String, _ d: [String: Any], _ id: String) {
    switch check {
    case "personal_scan":
      let v: PersonalValues = decode(d["values"]!)
      let got = (d["texts"] as! [String]).map { PersonalScan.hit($0, values: v) }
      #expect(got == d["expect"] as! [Bool], "\(id)")
    case "normalize_f2":
      // A native answer may leave out nullable fields: they become null, and a missing name stays missing.
      let items = (d["input"] as! [String: Any])["items"] as! [[String: Any]]
      let normal = items.map { AIChecks.normalizeLine($0) }
      #expect(same(["items": normal], d["expect"]), "\(id)")
      #expect(AIChecks.normalizeLine(["qty": 1, "cat": "furniture"])["name"] == nil, "\(id)")
    case "f2":
      let line = d["line"] as! String
      let got = (d["answers"] as! [Any]).map { a -> String in
        switch AIChecks.checkF2(line: line, items: decode(a), rooms: []) {
        case .ok: "ok"
        case .empty: "empty"
        }
      }
      #expect(got == d["expect"] as! [String], "\(id)")
    case "caps":
      let unit = int(d["unit"])!, qty = int(d["qty"])!, rows = int(d["rows"])!
      #expect(rows * qty * unit == int(d["expect"]), "\(id)")
      let have: [Int] = [Money.unitMax, Money.qtyMax, Money.rowsMax, Money.claimMax]
      let want: [Int] = [unit, qty, rows, int(d["expect"])!]
      #expect(have == want, "\(id)")
      #expect({ if case .success = Money.parse(String(unit + 1), places: 0) { return false } else { return true } }(), "\(id)")
    case "money":
      for c in d["cases"] as! [[Any]] {
        var got: Int?
        if case let .success(v) = Money.parse(c[0] as! String, places: int(c[1])!) { got = v }
        #expect(got == int(c[2]), "\(id) \(c[0])")
      }
      for c in (d["amount_in_quote"] as? [[Any]]) ?? [] {
        #expect(QuoteCheck.amountInQuote(c[0] as! String, c[1] as! String) == (c[2] as! Bool), "\(id)")
      }
    case "totals":
      let rows: [PricedRow] = decode(d["rows"]!)
      #expect(Sums.totals(rows).estimated == int((d["expect"] as! [String: Any])["estimated"]), "\(id)")
    case "offer_flat":
      let rows = (d["rows"] as! [[String: Any]]).map { OfferLine(line: int($0["line"])!, paid: int($0["paid"])!) }
      #expect(OfferCheck.flatFlag(rows) == (d["expect"] as! Bool), "\(id)")
    case "quote":
      let pages: [SentPage] = decode(d["pages"]!)
      let r = QuoteCheck.findQuote(pages, d["quote"] as! String)
      var found = false
      if case .found = r { found = true }
      #expect(found == ((d["expect"] as! [String: Any])["found"] as! Bool), "\(id)")
    case "proof_due":
      let cards = d["cards"] as! [[String: Any]]
      let due = cards.filter { $0["deadline_task"] as? String == "proof_of_loss" }.map { $0["due"] as! String }.sorted().first
      #expect(due == d["expect"] as? String, "\(id)")
    case "csv_guard":
      let name = d["name"] as! String
      #expect("\"" + Csv.guardCell(name).replacingOccurrences(of: "\"", with: "\"\"") + "\"" == d["expect_cell"] as! String, "\(id)")
    case "csv_order":
      let items: [CsvRow] = decode(d["items"]!)
      let rooms: [CsvRoom] = decode(d["rooms"]!)
      #expect(Csv.exportRows(items, rooms).map(\.name) == d["expect_names"] as! [String], "\(id)")
    case "ready":
      let items: [ReadyItem] = decode(d["items"]!)
      let r = ReadyCheck.check(items, pairs: int(d["pairs"])!)
      let e = d["expect"] as! [String: Any]
      #expect(r.ready == (e["ready"] as! Bool) && r.empty == (e["empty"] as! Bool), "\(id)")
    case "f8":
      let sent = (d["sent"] as! [Any]).map { int($0)! }
      let got = (d["answers"] as! [[[String: Any]]]).map { a -> String in
        let entries = a.map { AIChecks.PriceEntry(n: int($0["n"])!, low: int($0["low"]), high: int($0["high"])) }
        if case .ok = AIChecks.checkF8(sent: sent, estimates: entries, places: 2) { return "ok" }
        return "ids"
      }
      #expect(got == d["expect"] as! [String], "\(id)")
    default:
      Issue.record("\(id): no runner for \(check)")
    }
  }
}
