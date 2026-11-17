import HighwaterLogic
import SwiftUI

/// S17 Export: real files out. Files are made on the device by plain code. A dismissed share sheet still says
/// "File ready", never "Sent".
struct ExportScreen: View {
  @Environment(AppModel.self) private var app
  @Environment(Nav.self) private var nav
  @State private var pdf = true
  @State private var csv = true
  @State private var letterPDF = false
  @State private var photos = false
  @State private var paper = Exporter.defaultPaper()
  @State private var state = ExportState.idle
  @State private var task: Task<Void, Never>?

  enum ExportState: Equatable { case idle, running, failed, done([URL]) }

  var body: some View {
    ScreenFrame(title: "Export", close: { task?.cancel(); nav.close() }, closeLabel: "Back") {
      if app.confirmedItems.isEmpty {
        EmptyStateView(picture: { RoomScene() }, line: "Add an item first.", button: "Back") { nav.close() }
      } else {
        option("Contents list (PDF)", $pdf)
        option("Contents list (CSV)", $csv)
        option("Letter (PDF)", $letterPDF)
        option("Include photos in the PDF", $photos)
        ChoiceRow(label: "Paper", options: [("a4", "A4"), ("letter", "Letter")], selection: Binding(get: { paper }, set: { paper = $0 ?? paper; app.prefs.paper = paper; app.savePrefs() }))
        if letterPDF, app.letter == nil { ErrorLine(text: "Write the letter first.") }
        if letterPDF, app.missingPolicyNumber { ErrorLine(text: "Your policy number is missing. Add it on Policy first.") }
        switch state {
        case .running:
          ReadingMark(word: "Writing")
          Button("Cancel") { task?.cancel(); state = .idle }.buttonStyle(.sandbagSecond)
        case .failed:
          ErrorLine(text: "Could not make the file.")
          Button("Try again") { make() }.buttonStyle(.sandbag)
        case let .done(urls):
          Label("File ready", systemImage: "checkmark.circle.fill").font(T.bodyBold).foregroundStyle(T.p.deviceChip)
          ForEach(urls, id: \.self) { u in
            ShareLink(item: u) { Label(u.lastPathComponent, systemImage: "square.and.arrow.up").lineLimit(1) }.buttonStyle(.sandbagSecond)
          }
          Text("This file leaves the device when you share it.").font(T.small).foregroundStyle(T.p.secondText)
        case .idle:
          Button("Make the files") { make() }.buttonStyle(.sandbag).disabled(!(pdf || csv || letterPDF) || (letterPDF && app.letter == nil))
        }
      }
    }
    .onAppear { if let p = app.prefs.paper { paper = p } }
  }

  private func option(_ title: String, _ on: Binding<Bool>) -> some View {
    Button { on.wrappedValue.toggle() } label: {
      HStack(spacing: T.gap) {
        Image(systemName: on.wrappedValue ? "checkmark.square.fill" : "square").font(.system(size: 22)).foregroundStyle(T.p.main)
        Text(title).font(T.body).foregroundStyle(T.p.text)
        Spacer()
      }
      .frame(minHeight: 44)
    }
    .buttonStyle(.plain).accessibilityAddTraits(on.wrappedValue ? .isSelected : [])
  }

  private func make() {
    guard let claim = app.claim else { return }
    state = .running
    let snap = Exporter.Snapshot(claim: claim, rooms: app.rooms, items: app.items.map(\.csv), page: app.page, labels: app.labels, paper: paper,
                                 exportDate: app.today(), locale: .current, includePhotos: photos, thumbnail: { app.thumbnail($0) }, letterText: nil)
    let letterText = letterPDF ? app.composedLetter(body: app.letter?.body ?? "") : nil
    let date = app.today()
    let rows = app.confirmedItems.count
    task = Task {
      do {
        var urls: [URL] = []
        if pdf {
          app.log("export_start", ["format": .word("pdf"), "rows": .number(rows), "ok": .word("1")])
          urls.append(try Exporter.write(Exporter.contentsPDF(snap), localDate: date, kind: .pdf))
        }
        if csv {
          let text = Csv.build(snap.items, rooms: snap.rooms.map(\.csv), places: claim.currencyPlaces, labels: snap.labels)
          urls.append(try Exporter.write(Data(text.utf8), localDate: date, kind: .csv))
        }
        if let letterText {
          urls.append(try Exporter.write(Exporter.letterPDF(text: letterText, paper: paper, exportDate: date, locale: .current), localDate: date, kind: .letter))
        }
        try Task.checkCancellation()
        app.log("export_end", ["format": .word(pdf ? "pdf" : (csv ? "csv" : "letter")), "rows": .number(rows), "ok": .word("1")])
        state = .done(urls)
      } catch is CancellationError {
        state = .idle
      } catch {
        app.log("export_end", ["format": .word("pdf"), "rows": .number(rows), "ok": .word("0")])
        state = .failed
      }
    }
  }
}

/// S18 Offer check: after the insurer answers, show what was held back and what to ask.
struct OfferScreen: View {
  @Environment(AppModel.self) private var app
  @Environment(Nav.self) private var nav
  @State private var texts: [String: String] = [:]

  var body: some View {
    ScreenFrame(title: "Offer check", close: { nav.close() }, closeLabel: "Done") {
      let eligible = app.confirmedItems.filter { $0.priceState == .confirmed && $0.unitPriceMinor != nil }
      let summary = OfferCheck.summary(app.items)
      if eligible.isEmpty { Text("Type what the insurer paid for an item to see the cut.").font(T.body).foregroundStyle(T.p.secondText) }
      ForEach(eligible) { i in row(i, summary) }
      if !summary.rows.isEmpty { summaryView(summary) }
      Text("Information, not advice. Your policy's words decide.").font(T.small).foregroundStyle(T.p.secondText)
    }
    .onAppear {
      app.log("offer_check_start", ["rows_with_paid": .number(app.items.filter { $0.insurerPaidMinor != nil }.count), "flat_flag": .word("0")])
      for i in app.items { if let p = i.insurerPaidMinor { texts[i.id] = Money.plainAmount(p, places: app.places) } }
    }
  }

  private func row(_ i: Item, _ s: OfferSummary) -> some View {
    CardBox {
      VStack(alignment: .leading, spacing: T.pad) {
        HStack {
          Text(i.name).font(T.bodyBold).foregroundStyle(T.p.text)
          Spacer()
          Text(app.money(i.qty * (i.unitPriceMinor ?? 0))).font(T.money(14)).foregroundStyle(T.p.secondText)
        }
        HintField(label: "Paid for this whole row", hint: "0.00", text: Binding(get: { texts[i.id] ?? "" }, set: { texts[i.id] = $0; store(i, $0) }), keyboard: .decimalPad)
        if let r = s.rows.first(where: { $0.id == i.id }) {
          if r.offer.paidInFull { Text("Paid in full").font(T.smallBold).foregroundStyle(T.p.deviceChip) }
          else {
            Text("\(r.offer.cutPctText)% less").font(T.smallBold).foregroundStyle(T.p.waiting)
            Text("Difference from your listed price: \(app.money(r.offer.cut)).").font(T.small).foregroundStyle(T.p.text)
          }
        }
      }
    }
  }

  private func store(_ i: Item, _ t: String) {
    var x = i
    let s = t.trimmingCharacters(in: .whitespaces)
    if s.isEmpty { x.insurerPaidMinor = nil }
    else if s.allSatisfy({ "0.,".contains($0) }) { x.insurerPaidMinor = 0 }
    else if let v = Money.parseOrNil(s, places: app.places, max: Money.lineMax) { x.insurerPaidMinor = v }
    else { return }
    x.revision += 1
    x.updatedAt = Dates.stamp()
    app.commit([("item", x.id, x)])
  }

  private func summaryView(_ s: OfferSummary) -> some View {
    CardBox(raised: true) {
      VStack(alignment: .leading, spacing: T.pad) {
        Text("Held back \(app.money(s.heldBack))").font(T.money(20, .semibold)).foregroundStyle(T.p.text)
        Text("Ask the insurer what explains the difference. Your policy may not pay the full amount.").font(T.small).foregroundStyle(T.p.text)
        if s.flat {
          flag("Similar reductions in the compared items", rows: s.flatRows, source: "Often an insurer must apply a depreciation specific to each item (United Policyholders, Depreciation Basics).")
        }
        if !s.notCut.isEmpty {
          flag("Often not depreciated: \(s.notCut.count) items", rows: s.notCut, source: "Examples are antiques, fine art and jewelry, computer media and software (United Policyholders, Depreciation Basics).")
        }
      }
    }
  }

  private func flag(_ title: String, rows: [String], source: String) -> some View {
    VStack(alignment: .leading, spacing: 4) {
      Label(title, systemImage: "flag.fill").font(T.smallBold).foregroundStyle(T.p.waiting)
      Text(rows.compactMap { app.item($0)?.name }.joined(separator: ", ")).font(T.small).foregroundStyle(T.p.text)
      Text(source).font(T.small).foregroundStyle(T.p.secondText)
    }
  }
}
