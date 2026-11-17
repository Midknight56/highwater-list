import Foundation
import HighwaterLogic
import Testing

struct DatesBytesNamesTests {
  @Test func dueDatesGolden() {
    for c in cases("due_dates") {
      let i = c.input as! [String: Any]
      let d = DueDates.dueFor(decode(i), today: i["today"] as! String)
      let e = c.expect as! [String: Any]
      #expect(d.due == str(e["due"]) && d.words == e["words"] as! String, "\(c.name)")
    }
  }

  @Test func dueToneGolden() {
    for c in cases("due_tone") {
      let left = int((c.input as! [String: Any])["left"])!
      #expect(DueDates.tone(left).rawValue == c.expect as! String, "\(c.name)")
    }
  }

  @Test func calendarMath() {
    #expect(DueDates.addDays("2028-01-01", 60) == "2028-03-01")
    #expect(DueDates.isRealDate("2027-02-29") == false)
    #expect(DueDates.isRealDate("2028-02-29"))
    #expect(DueDates.startFor(countsFrom: "loss_date", startDate: "2026-01-01", lossDate: "2026-10-28") == "2026-10-28")
    #expect(DueDates.startFor(countsFrom: "insurer_request", startDate: nil, lossDate: "2026-10-28") == nil)
  }

  @Test func bytesGolden() {
    for c in cases("bytes_text") {
      #expect(Bytes.text(int(c.input)!) == c.expect as! String, "\(c.name)")
    }
  }

  @Test func bytesLineDropsPhotoWordsWithNoPhotos() {
    let none = Bytes.line(sent: 38_000, keptPhotos: 0)
    #expect(none.key == "list.bytes_no_photos")
    #expect(none.vars["sent"] == "38 KB")
    let some = Bytes.line(sent: 38_000, keptPhotos: 212_000_000)
    #expect(some.key == "list.bytes")
    #expect(some.vars["kept"] == "212 MB")
  }

  @Test func normalNames() {
    for c in cases("normal_name") {
      #expect(Names.normal(c.input as! String) == c.expect as! String, "\(c.name)")
    }
  }

  @Test func doublesGolden() {
    for c in cases("doubles") {
      let i = c.input as! [String: Any]
      #expect(Names.isDoublePair(i["a"] as! String, i["b"] as! String, sameRoom: i["same_room"] as! Bool) == (c.expect as! Bool), "\(c.name)")
    }
  }

  @Test func pairsSkipSettledAndSamePhoto() {
    func row(_ id: String, _ name: String, room: String = "r", not: [String] = [], photos: [String] = [], by: String = "line") -> DoubleRow {
      DoubleRow(id: id, roomId: room, name: name, confirmed: true, notDoubleOf: not, photoIds: photos, madeBy: by)
    }
    #expect(Names.findPairs([row("a", "Sofa"), row("b", "sofas")]).count == 1)
    #expect(Names.findPairs([row("a", "Sofa"), row("b", "sofas", not: ["a"])]).isEmpty)
    #expect(Names.findPairs([row("a", "Sofa"), row("b", "sofas", room: "other")]).isEmpty)
    #expect(Names.findPairs([row("a", "Sofa", photos: ["p"], by: "photo"), row("b", "sofa", photos: ["p"], by: "photo")]).isEmpty)
  }
}
