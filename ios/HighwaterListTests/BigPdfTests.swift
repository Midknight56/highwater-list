import Foundation
import HighwaterLogic
import PDFKit
import Testing
@testable import Highwater_List

/// HW-IOS-GAPS 8.12 (R48, web big-pdf.test.ts, Android BigPdfTest): a 2,000 row list PDF with long names and text
/// outside plain English. No row is lost, no amount is cut short, no letter turns into "?", and the last page says
/// its real number. The amounts are R17's: 99,999,999 minor units each, quantity 999, total 199,799,998,002,000.
@MainActor
struct BigPdfTests {
  @Test func twoThousandRowsWithLongNamesAndOtherAlphabetsLoseNothing() throws {
    let r = Rig()
    var rooms = Array(r.app.rooms.prefix(3))
    for (i, name) in ["Łazienka", "Кухня", "Σαλόνι"].enumerated() { rooms[i].name = name }
    let rows: [CsvRow] = try (1...2000).map { n in
      let tag = String(format: "Lamp%04d", n)
      let json: [String: Any] = [
        "id": "i\(n)", "room_id": rooms[n % 3].id, "name": "\(tag) Café łóżko Ελληνικά Кухня 中 a very long name that does not fit its column",
        "brand_model": "Żółć Ёлка", "qty": 999, "category": "furniture", "age_years": 2, "condition": NSNull(), "damage_state": "damaged",
        "damage_note": "Wasser über alles, ñandú", "unit_price_minor": 99_999_999, "price_state": "confirmed", "est_low_minor": NSNull(),
        "est_high_minor": NSNull(), "price_origin": "typed", "price_checked": true, "confirmed": true, "photo_ids": [String](),
        "created_at": String(format: "2026-11-17T00:00:%02d.%03dZ", n / 1000, n % 1000),
      ]
      return try JSONDecoder().decode(CsvRow.self, from: JSONSerialization.data(withJSONObject: json))
    }
    let snap = Exporter.Snapshot(claim: r.app.claim!, rooms: rooms, items: rows, page: nil, labels: r.app.labels, paper: "letter",
                                 exportDate: "2026-11-18", locale: Locale(identifier: "en_US"), includePhotos: false, thumbnail: { _ in nil }, letterText: nil)
    let doc = try #require(PDFDocument(data: Exporter.contentsPDF(snap)))
    let text = doc.string ?? ""
    let flat = text.filter { !$0.isWhitespace }
    let lost = (1...2000).map { String(format: "Lamp%04d", $0) }.filter { !text.contains($0) }
    #expect(lost.isEmpty, "rows lost: \(lost.prefix(5)) of \(lost.count)")
    for word in ["Café", "łóżko", "Ελληνικά", "Кухня", "Łazienka", "Σαλόνι", "Żółć", "Ёлка", "über", "ñandú", "中"] {
      #expect(text.contains(word), "the PDF holds \(word)")
    }
    #expect(!text.contains("?"), "no letter became ?")
    let money = { (m: Int) in Money.format(m, currency: "USD", places: 2, locale: Locale(identifier: "en_US")) }
    let rowTotal = money(999 * 99_999_999).filter { !$0.isWhitespace }
    let unit = money(99_999_999).filter { !$0.isWhitespace }
    #expect(flat.components(separatedBy: rowTotal).count - 1 == 2000, "every row's total is whole (\(rowTotal))")
    #expect(flat.components(separatedBy: unit).count - 1 >= 2000, "every unit amount is whole (\(unit))")
    #expect(text.contains(S.t("pdf.total_documented", ["amount": money(199_799_998_002_000)])), "the total is whole")
    let last = doc.page(at: doc.pageCount - 1)?.string ?? ""
    #expect(last.contains("Page \(doc.pageCount) of \(doc.pageCount)"))
  }
}
