import Foundation
import HighwaterLogic
import UIKit

/// Real files out (S17), made on the device by plain code. The PDF is vector text with the app's own fonts; a table
/// row never clips, headings repeat after a page break, and every page says "Page 2 of 5".
struct Exporter {
  struct Snapshot {
    var claim: Claim
    var rooms: [Room]
    var items: [CsvRow]
    var page: PersonalPage?
    var labels: Labels
    var paper: String
    var exportDate: String
    var locale: Locale
    var includePhotos: Bool
    var thumbnail: (String) -> UIImage?
    var letterText: String?
    var appName = "Highwater List"  // words-ok: the app name, as the web passes it
  }

  static func paperSize(_ paper: String) -> CGSize {
    paper == "letter" ? T.paper.letterPage : T.paper.a4Page
  }

  /// Letter for the US and Canada, A4 for the rest. The person's pick is kept (`prefs.paper`).
  static func defaultPaper(_ locale: Locale = .current) -> String {
    ["US", "CA"].contains(locale.region?.identifier ?? "") ? "letter" : "a4"
  }

  private static func font(_ size: CGFloat, bold: Bool = false) -> UIFont {
    UIFont(name: T.words, size: size).map { bold ? UIFont(descriptor: $0.fontDescriptor.withSymbolicTraits(.traitBold) ?? $0.fontDescriptor, size: size) : $0 }
      ?? (bold ? .boldSystemFont(ofSize: size) : .systemFont(ofSize: size))
  }

  private static func mono(_ size: CGFloat) -> UIFont { UIFont(name: T.mono, size: size) ?? .monospacedSystemFont(ofSize: size, weight: .regular) }

  // MARK: Contents list PDF

  static func contentsPDF(_ s: Snapshot) -> Data {
    let size = paperSize(s.paper)
    // Two passes: the first counts the pages so every page can say "Page 2 of 5".
    var total = 0
    for pass in 0..<2 {
      let r = UIGraphicsPDFRenderer(bounds: CGRect(origin: .zero, size: size))
      var pageNo = 0
      let data = r.pdfData { ctx in
        draw(s, size: size, ctx: ctx, total: total, pageCounter: &pageNo)
      }
      if pass == 1 { return data }
      total = pageNo
    }
    return Data()
  }

  private static func draw(_ s: Snapshot, size: CGSize, ctx: UIGraphicsPDFRendererContext, total: Int, pageCounter: inout Int) {
    let margin: CGFloat = 40
    let width = size.width - margin * 2
    let places = s.claim.currencyPlaces
    let money = { (m: Int) in Money.format(m, currency: s.claim.currency, places: places, locale: s.locale) }
    let rows = Csv.exportRows(s.items, s.rooms.map(\.csv))
    let t = Sums.totals(rows.map(\.priced))
    var y: CGFloat = 0
    let ink = T.paper.ink
    let soft = T.paper.soft

    func foot() {
      let left = S.t("pdf.made_with", ["app": s.appName, "date": Dates.medium(s.exportDate, locale: s.locale)]) as NSString
      left.draw(at: CGPoint(x: margin, y: size.height - 30), withAttributes: [.font: font(8), .foregroundColor: soft])
      let right = S.t("pdf.page", ["n": pageCounter, "total": total]) as NSString
      let w = right.size(withAttributes: [.font: font(8)]).width
      right.draw(at: CGPoint(x: size.width - margin - w, y: size.height - 30), withAttributes: [.font: font(8), .foregroundColor: soft])
    }

    func newPage() {
      if pageCounter > 0 { foot() }
      ctx.beginPage()
      pageCounter += 1
      y = margin
    }

    func text(_ str: String, _ f: UIFont, color: UIColor = ink, x: CGFloat = margin, w: CGFloat? = nil, gap: CGFloat = 4) {
      let area = CGRect(x: x, y: y, width: w ?? width, height: T.paper.measureHeight)
      let r = (str as NSString).boundingRect(with: area.size, options: .usesLineFragmentOrigin, attributes: [.font: f], context: nil)
      (str as NSString).draw(in: CGRect(x: x, y: y, width: area.width, height: ceil(r.height)), withAttributes: [.font: f, .foregroundColor: color])
      y += ceil(r.height) + gap
    }

    newPage()
    text(s.appName, font(22, bold: true), gap: 6)
    if let p = s.page {
      for line in [p.insuredName, p.address, p.policyNumber.isEmpty ? "" : S.t("pdf.policy_number", ["v": p.policyNumber]), p.claimNumber.isEmpty ? "" : S.t("pdf.claim_number", ["v": p.claimNumber])] where !line.isEmpty {
        text(line, font(10), gap: 1)
      }
      y += 4
    }
    text("\(S.t("pdf.loss_date", ["date": Dates.long(s.claim.lossDate, locale: s.locale)])). \(s.labels.cause[s.claim.cause] ?? s.claim.cause).", font(10), gap: 8)
    text(S.t("pdf.total_documented", ["amount": money(t.documented)]), font(13, bold: true), gap: 2)
    if t.estimates > 0 { text(S.t("pdf.total_estimated", ["amount": money(t.estimated)]), font(13, bold: true), gap: 8) } else { y += 6 }

    // Totals by room and by category.
    text(S.t("pdf.by_room"), font(11, bold: true), gap: 2)
    for room in s.rooms {
      let rr = rows.filter { $0.roomId == room.id }
      if rr.isEmpty { continue }
      let sum = rr.reduce(0) { $0 + Sums.rowValue($1.priced) }
      text(S.t("pdf.group_row", ["name": room.name, "n": rr.count, "amount": money(sum)]), font(10), gap: 1)
    }
    y += 6
    text(S.t("pdf.by_category"), font(11, bold: true), gap: 2)
    for (key, label) in s.labels.category.sorted(by: { $0.value < $1.value }) {
      let rr = rows.filter { $0.category == key }
      if rr.isEmpty { continue }
      text(S.t("pdf.group_row", ["name": label, "n": rr.count, "amount": money(rr.reduce(0) { $0 + Sums.rowValue($1.priced) })]), font(10), gap: 1)
    }
    y += 10

    // The table. Widths are shares of the page width, so A4 and Letter both fit.
    let shares: [CGFloat] = [0.03, 0.09, 0.17, 0.10, 0.04, 0.04, 0.08, 0.09, 0.08, 0.08, 0.07, 0.13]
    let heads = ["no", "room", "item", "brand", "qty", "age", "condition", "state", "each", "total", "price_is", "what"].map { S.t("pdf.col_\($0)") }
    var xs: [CGFloat] = []
    var acc = margin
    for sh in shares { xs.append(acc); acc += sh * width }
    let ws = shares.map { $0 * width - 4 }
    let bodyFont = font(8)
    let thumb: CGFloat = s.includePhotos ? 36 : 0

    func header() {
      // A heading that does not fit one line wraps, and the row grows to hold it.
      let hf = font(7, bold: true)
      let h = heads.enumerated().map { i, t in ceil((t as NSString).boundingRect(with: CGSize(width: ws[i], height: T.paper.measureHeight), options: .usesLineFragmentOrigin, attributes: [.font: hf], context: nil).height) }.max() ?? T.paper.headerRow
      for (i, t) in heads.enumerated() { (t as NSString).draw(in: CGRect(x: xs[i], y: y, width: ws[i], height: h), withAttributes: [.font: hf, .foregroundColor: soft]) }
      y += h + 4
      T.paper.rule.setFill()
      UIRectFill(CGRect(x: margin, y: y - 2, width: width, height: T.paper.hairline))
    }
    if y > size.height - 120 { newPage() }
    header()
    let roomName = Dictionary(s.rooms.map { ($0.id, $0.name) }, uniquingKeysWith: { a, _ in a })
    for (n, r) in rows.enumerated() {
      let each: Int? = r.priceState == .confirmed ? r.unitPriceMinor : (r.priceState == .estimate ? (r.estLowMinor.flatMap { lo in r.estHighMinor.map { Sums.mid(lo, $0) } }) : nil)
      let cells: [String] = [
        String(n + 1), roomName[r.roomId] ?? "", r.name, r.brandModel,
        String(r.qty), r.ageYears.map(String.init) ?? "", r.condition.flatMap { s.labels.condition[$0] } ?? "", r.damageState.flatMap { s.labels.damageState[$0] } ?? "",
        each.map { r.priceState == .estimate ? S.t("pdf.each_estimate", ["amount": money($0)]) : money($0) } ?? "", each.map { money($0 * r.qty) } ?? "", Csv.priceIs(r, s.labels), r.damageNote,
      ]
      var rowH: CGFloat = max(12, thumb)
      for (i, c) in cells.enumerated() {
        let h = (c as NSString).boundingRect(with: CGSize(width: ws[i] - (i == 2 && s.includePhotos ? thumb + 4 : 0), height: T.paper.measureHeight), options: .usesLineFragmentOrigin, attributes: [.font: bodyFont], context: nil).height
        rowH = max(rowH, ceil(h) + 2)
      }
      if y + rowH > size.height - 50 {
        newPage()
        header()
      }
      for (i, c) in cells.enumerated() {
        let money = [8, 9].contains(i)
        let f = money ? mono(7.5) : bodyFont
        let inset: CGFloat = (i == 2 && s.includePhotos) ? thumb + 4 : 0
        (c as NSString).draw(in: CGRect(x: xs[i] + inset, y: y, width: ws[i] - inset, height: rowH), withAttributes: [.font: f, .foregroundColor: ink])
      }
      if s.includePhotos, let id = r.photoIds.first, let img = s.thumbnail(id) {
        img.draw(in: CGRect(x: xs[2], y: y, width: thumb, height: thumb))
      }
      y += rowH + 2
    }
    foot()
  }

  // MARK: Letter PDF

  static func letterPDF(text: String, paper: String, exportDate: String, locale: Locale) -> Data {
    let size = paperSize(paper)
    let margin: CGFloat = 56
    let r = UIGraphicsPDFRenderer(bounds: CGRect(origin: .zero, size: size))
    return r.pdfData { ctx in
      let storage = NSTextStorage(string: text, attributes: [.font: font(11), .foregroundColor: T.paper.letter])
      let layout = NSLayoutManager()
      storage.addLayoutManager(layout)
      var pages = 0
      var location = 0
      let area = CGRect(x: margin, y: margin, width: size.width - margin * 2, height: size.height - margin * 2 - 20)
      while location < storage.length || pages == 0 {
        let container = NSTextContainer(size: area.size)
        container.lineFragmentPadding = 0
        layout.addTextContainer(container)
        ctx.beginPage()
        pages += 1
        let glyphs = layout.glyphRange(for: container)
        layout.drawGlyphs(forGlyphRange: glyphs, at: area.origin)
        let chars = layout.characterRange(forGlyphRange: glyphs, actualGlyphRange: nil)
        location = chars.location + chars.length
        if glyphs.length == 0 { break }
      }
    }
  }

  // MARK: Files

  static func exportFolder() -> URL {
    let url = FileManager.default.temporaryDirectory.appending(path: "exports")
    try? FileManager.default.createDirectory(at: url, withIntermediateDirectories: true)
    return url
  }

  /// A name that exists gets " (2)" and so on: a user's file is never overwritten without a choice.
  static func write(_ data: Data, localDate: String, kind: Csv.Kind, folder: URL = exportFolder()) throws -> URL {
    let taken = (try? FileManager.default.contentsOfDirectory(atPath: folder.path)) ?? []
    let name = Csv.exportName(localDate, kind, taken: taken)
    let url = folder.appending(path: name)
    try data.write(to: url, options: .atomic)
    return url
  }
}
