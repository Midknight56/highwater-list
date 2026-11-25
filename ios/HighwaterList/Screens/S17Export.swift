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
    ScreenFrame(title: S.t("export.title"), close: { task?.cancel(); nav.close() }, closeLabel: S.t("common.back")) {
      if app.confirmedItems.isEmpty {
        EmptyStateView(picture: { RoomScene() }, line: S.t("send.add_first"), button: S.t("common.back")) { nav.close() }
      } else {
        ListCard {
          option(S.t("export.pdf"), $pdf).pointTarget("export.options")
          option(S.t("export.csv"), $csv)
          option(S.t("export.letter"), $letterPDF)
          option(S.t("export.photos"), $photos)
        }
        ChoiceRow(label: S.t("export.paper"), options: [("a4", S.t("export.paper_a4")), ("letter", S.t("export.paper_letter"))], selection: Binding(get: { paper }, set: { paper = $0 ?? paper; app.prefs.paper = paper; app.savePrefs() }))
        if letterPDF, app.missingPolicyNumber { ErrorLine(text: S.t("send.policy_number")) }
        switch state {
        case .running:
          ReadingMark(word: S.t("export.running"))
          Button(S.t("common.cancel")) { task?.cancel(); state = .idle }.buttonStyle(.sandbagSecond)
        case .failed:
          ErrorLine(text: S.t("export.failed"))
          Button(S.t("common.retry")) { make() }.buttonStyle(.sandbag)
        case let .done(urls):
          Label { Text(S.t("export.ready")) } icon: { SymbolIcon(T.icon.ready) }.font(T.bodyBold).foregroundStyle(T.p.ok)
          ForEach(urls, id: \.self) { u in
            ShareLink(item: u) { Label { Text(u.lastPathComponent) } icon: { SymbolIcon(T.icon.share) }.lineLimit(1) }.buttonStyle(.sandbagSecond)
          }
          Text(S.t("export.leaves")).font(T.small).foregroundStyle(T.p.secondText)
        case .idle:
          EmptyView()
        }
      }
    } bar: {
      // Make files is the one amber button of the screen, pinned at the bottom while nothing is running.
      if !app.confirmedItems.isEmpty, case .idle = state {
        MainButton(title: S.t("export.make"), id: "export.make", why: makeWhy, fix: makeFix, icon: T.icon.makeFiles) { make() }
          .pinnedBar()
      }
    }
    .onAppear { if let p = app.prefs.paper { paper = p } }
  }

  /// Greyed with nothing ticked, or with the letter ticked before it is written. Each says so under the button.
  private var makeWhy: String? {
    if !(pdf || csv || letterPDF) { return "Pick what to make first." }  // words-ok: no key
    if letterPDF, app.letter == nil { return S.t("export.letter_first") }
    return nil
  }

  private var makeFix: Fix? { !(pdf || csv || letterPDF) ? .point("export.options") : .open { nav.sheet = .letter } }

  private func option(_ title: String, _ on: Binding<Bool>) -> some View {
    Button { on.wrappedValue.toggle() } label: {
      HStack(spacing: T.gap) {
        SymbolIcon(on.wrappedValue ? T.icon.checkboxOn : T.icon.checkboxOff).foregroundStyle(T.p.link)
        Text(title).font(T.body).foregroundStyle(T.p.text).multilineTextAlignment(.leading)
        Spacer(minLength: 0)
      }
      .padding(.horizontal, T.space.choice).padding(.vertical, T.space.cozy)
      .frame(minHeight: T.size.listRow)
      .contentShape(Rectangle())
    }
    .buttonStyle(.plain).accessibilityAddTraits(on.wrappedValue ? .isSelected : [])
  }

  private func make() {
    guard let claim = app.claim else { return }
    state = .running
    let snap = Exporter.Snapshot(claim: claim, rooms: app.rooms, items: app.items.map(\.csv), page: app.page, labels: app.labels, paper: paper,
                                 exportDate: app.today(), locale: .current, includePhotos: photos, thumbnail: { app.thumbnail($0) }, letterText: nil)
    let letterBody = app.letter.map { LetterRec.displayBody($0.body, origin: $0.origin) } ?? ""
    let letterText = letterPDF ? app.composedLetter(body: letterBody) : nil
    let date = app.today()
    let rows = app.confirmedItems.count
    task = Task {
      do {
        var urls: [URL] = []
        if pdf {
          app.log("export_start", ["format": .word("pdf"), "rows": .number(rows), "ok": .word("1")])
          urls.append(try Exporter.write(Exporter.contentsPDF(snap), localDate: date, kind: .pdf, folder: app.exportFolder))
        }
        if csv {
          let text = Csv.build(snap.items, rooms: snap.rooms.map(\.csv), places: claim.currencyPlaces, labels: snap.labels)
          urls.append(try Exporter.write(Data(text.utf8), localDate: date, kind: .csv, folder: app.exportFolder))
        }
        if let letterText {
          urls.append(try Exporter.write(Exporter.letterPDF(text: letterText, paper: paper, exportDate: date, locale: .current), localDate: date, kind: .letter, folder: app.exportFolder))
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
    ScreenFrame(title: S.t("offer.title"), close: { nav.close() }, closeLabel: S.t("common.done")) {
      let eligible = app.confirmedItems.filter { $0.priceState == .confirmed && $0.unitPriceMinor != nil }
      let summary = OfferCheck.summary(app.items)
      if eligible.isEmpty { Text(S.t("offer.empty")).font(T.body).foregroundStyle(T.p.secondText) }
      ForEach(eligible) { i in row(i, summary) }
      if !summary.rows.isEmpty { summaryView(summary) }
      Text(S.t("offer.foot")).font(T.small).foregroundStyle(T.p.secondText)
    }
    .onAppear {
      app.log("offer_check_start", ["rows_with_paid": .number(app.items.filter { $0.insurerPaidMinor != nil }.count), "flat_flag": .word("0")])
      for i in app.items { if let p = i.insurerPaidMinor { texts[i.id] = Money.plainAmount(p, places: app.places) } }
    }
    .onDisappear {
      app.log("offer_check_end", ["rows_with_paid": .number(app.items.filter { $0.insurerPaidMinor != nil }.count), "flat_flag": .word("0")])
    }
  }

  private func row(_ i: Item, _ s: OfferSummary) -> some View {
    CardBox {
      VStack(alignment: .leading, spacing: T.pad) {
        HStack {
          Text(i.displayName).font(T.bodyBold).foregroundStyle(T.p.text)
          Spacer()
          Text(app.money(i.qty * (i.unitPriceMinor ?? 0))).font(T.moneySmall).foregroundStyle(T.p.secondText)
        }
        HintField(label: S.t("offer.paid_row"), hint: "0.00", text: Binding(get: { texts[i.id] ?? "" }, set: { texts[i.id] = $0; store(i, $0) }), keyboard: .decimalPad)
        if let r = s.rows.first(where: { $0.id == i.id }) {
          if r.offer.paidInFull { Text(S.t("offer.paid_full")).font(T.smallBold).foregroundStyle(T.p.ok) }
          else {
            Text(S.t("offer.less", ["pct": "\(r.offer.cutPctText)%"])).font(T.smallBold).foregroundStyle(T.p.waitWords)
            Text(S.t("offer.diff", ["amount": app.money(r.offer.cut)])).font(T.small).foregroundStyle(T.p.text)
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
        Text(S.t("offer.held_back", ["amount": app.money(s.heldBack)])).font(T.bodyBold).foregroundStyle(T.p.text)
        if s.flat {
          flag(S.t("offer.flat"), rows: s.flatRows, source: app.offerSources.cited("flat"))
        }
        if !s.notCut.isEmpty {
          flag(S.t("offer.not_cut", ["n": s.notCut.count]), rows: s.notCut, source: app.offerSources.cited("not_cut"))
        }
      }
    }
  }

  private func flag(_ title: String, rows: [String], source: String) -> some View {
    VStack(alignment: .leading, spacing: T.space.tight) {
      Label { Text(title) } icon: { SymbolIcon(T.icon.flag) }.font(T.smallBold).foregroundStyle(T.p.waitWords)
      Text(rows.compactMap { app.item($0)?.displayName }.joined(separator: ", ")).font(T.small).foregroundStyle(T.p.text)
      Text(source).font(T.small).foregroundStyle(T.p.secondText)
    }
  }
}
