import Foundation
import HighwaterLogic
import Testing

struct ExportTests {
  let walk = json("fixtures/walkthrough/claim.json")

  @Test func walkthroughTotals() {
    let rows: [PricedRow] = decode(walk["items"]!)
    let t = Sums.totals(rows)
    #expect([t.documented, t.estimated, t.items] as [Int] == [467_800, 0, 24] as [Int])
    #expect(rows.reduce(0) { $0 + $1.qty } == 47)
  }

  @Test func csvEqualsTheGoldenByteForByte() throws {
    let items: [CsvRow] = decode(walk["items"]!)
    let rooms: [CsvRoom] = decode(walk["rooms"]!)
    let places = int((walk["claim"] as! [String: Any])["currency_places"])!
    _ = sharedURL
    let made = Data(Csv.build(items, rooms: rooms, places: places, labels: labels).utf8)
    let golden = try Data(contentsOf: sharedURL.appending(path: "fixtures/logic/walkthrough.csv"))
    #expect(made == golden)
  }

  @Test func formulaGuard() {
    let got = ["=SUM(A1)", "+1", "-2", "@x", "\tx", "Sofa"].map(Csv.guardCell)
    #expect(got == ["'=SUM(A1)", "'+1", "'-2", "'@x", "'\tx", "Sofa"])
  }

  @Test func fileNames() {
    #expect(Csv.exportName("2026-11-17", .csv) == "highwater-list-2026-11-17.csv")
    #expect(Csv.exportName("2026-11-17", .letter) == "highwater-list-2026-11-17-letter.pdf")
    #expect(Csv.exportName("2026-11-17", .pdf, taken: ["highwater-list-2026-11-17.pdf", "highwater-list-2026-11-17 (2).pdf"])
      == "highwater-list-2026-11-17 (3).pdf")
  }

  @Test func columnsAreInTheSpecOrder() {
    _ = sharedURL
    #expect(Csv.columns.count == 17)
    #expect(Csv.columns.first == "No" && Csv.columns.last == "Estimate high")
  }
}
