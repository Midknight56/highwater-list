import HighwaterLogic
import HybridKit
import SwiftUI

/// S15 Send: finish and hand it over. The ready check is plain code; each line is a link to the fix.
struct SendScreen: View {
  @Environment(AppModel.self) private var app
  @Environment(Nav.self) private var nav

  var body: some View {
    ScrollView {
      VStack(alignment: .leading, spacing: T.gap) {
        Text(S.t("tab.send")).font(T.title).foregroundStyle(T.p.text)
        readyCard
        CardBox {
          VStack(alignment: .leading, spacing: T.pad) {
            Text(S.t("send.letter")).font(T.bodyBold).foregroundStyle(T.p.text)
            Text(app.letter == nil ? S.t("letter.write") : (app.letter?.origin == "builtin" ? S.t("letter.standard") : S.t("letter.title"))).font(T.small).foregroundStyle(T.p.secondText)
            Button(S.t("send.letter")) { nav.sheet = .letter }.buttonStyle(.sandbagSecond)
          }
        }
        CardBox {
          VStack(alignment: .leading, spacing: T.pad) {
            Text(S.t("send.export")).font(T.bodyBold).foregroundStyle(T.p.text)
            Text(S.t("send.export_kinds")).font(T.small).foregroundStyle(T.p.secondText)
            Button(S.t("send.export")) { nav.sheet = .export }.buttonStyle(.sandbag)
          }
        }
        CardBox {
          VStack(alignment: .leading, spacing: T.pad) {
            Text(S.t("send.offer")).font(T.bodyBold).foregroundStyle(T.p.text)
            Text(S.t("offer.empty")).font(T.small).foregroundStyle(T.p.secondText)
            Button(S.t("send.offer")) { nav.sheet = .offer }.buttonStyle(.sandbagSecond)
          }
        }
      }
      .padding(.horizontal, T.edge)
      .padding(.bottom, T.edge)
    }
    .background(T.p.background)
  }

  private var readyCard: some View {
    let r = app.ready
    return CardBox(raised: true) {
      VStack(alignment: .leading, spacing: T.pad) {
        if r.empty {
          Label { Text(S.t("send.add_first")) } icon: { SymbolIcon(T.icon.addCircle) }.font(T.bodyBold).foregroundStyle(T.p.text)
        } else if r.ready {
          Label { Text(S.t("send.ready")) } icon: { SymbolIcon(T.icon.ready) }.font(T.bodyBold).foregroundStyle(T.p.ok)
        } else {
          Text(S.t("send.not_ready")).font(T.bodyBold).foregroundStyle(T.p.text)
        }
        if r.uncheckedPrice > 0 { fix(S.t("send.no_price", ["n": r.uncheckedPrice])) { nav.sheet = .prices(nil) } }
        if r.noAge > 0 { fix(S.t("send.no_age", ["n": r.noAge])) { openFirst { $0.ageYears == nil } } }
        if r.unconfirmed > 0 { fix(S.t("send.unconfirmed", ["n": r.unconfirmed])) { openRoom { !$0.confirmed } } }
        if r.pairs > 0 { fix(S.t("send.doubles", ["n": r.pairs])) { nav.sheet = .doubles } }
        if r.noCondition > 0 || r.noPhoto > 0 { Text(S.t("send.optional")).font(T.small).foregroundStyle(T.p.secondText) }
        if r.noCondition > 0 { Text(S.t("send.no_condition", ["n": r.noCondition])).font(T.small).foregroundStyle(T.p.secondText) }
        if r.noPhoto > 0 { Text(S.t("send.no_photo", ["n": r.noPhoto])).font(T.small).foregroundStyle(T.p.secondText) }
      }
    }
  }

  private func fix(_ text: String, _ action: @escaping () -> Void) -> some View {
    Button(action: action) {
      HStack {
        Text(text).font(T.body).foregroundStyle(T.p.text).multilineTextAlignment(.leading)
        Spacer()
        SymbolIcon(T.icon.chevronRight).foregroundStyle(T.p.link)
      }
      .frame(minHeight: T.size.touch)
    }
    .buttonStyle(.plain)
  }

  private func openFirst(_ test: (Item) -> Bool) {
    if let i = app.confirmedItems.first(where: test) { nav.sheet = .item(i.id) }
  }

  private func openRoom(_ test: (Item) -> Bool) {
    if let i = app.items.first(where: test) { nav.tab = .list; nav.listPath = [i.roomId] }
  }
}

/// S16 Letter: a short cover letter with every number put in by code. Filled numbers are underlined so the person sees
/// they are the app's. The text is editable; the slot tokens are not, because they refill on every change of the list.
struct LetterScreen: View {
  @Environment(AppModel.self) private var app
  @Environment(Nav.self) private var nav
  @State private var asks: Set<Letter.Ask> = []
  @State private var body_ = ""
  @State private var origin = "builtin"
  @State private var side: SourceChip.Side?
  @State private var credentialWait = CredentialWaitStatus()
  @State private var busy = false
  @State private var draft: String?
  @State private var draftSide: SourceChip.Side?
  @State private var note: String?
  @State private var request: AppModel.SendRequest?
  @State private var editing = false
  @State private var task: Task<Void, Never>?
  @State private var comparing = false

  var body: some View {
    ScreenFrame(title: S.t("send.letter"), close: { task?.cancel(); save(); nav.close() }, closeLabel: S.t("common.done")) {
      SectionTitle("Asks")
      ForEach(Letter.Ask.allCases, id: \.self) { a in
        Button { if asks.contains(a) { asks.remove(a) } else { asks.insert(a) } } label: {
          HStack(spacing: T.gap) {
            SymbolIcon(asks.contains(a) ? T.icon.checkboxOn : T.icon.checkboxOff).font(T.glyph.checkbox).foregroundStyle(T.p.link)
            Text(label(a)).font(T.body).foregroundStyle(T.p.text)
          }
          .frame(minHeight: T.size.touch, alignment: .leading)
        }
        .buttonStyle(.plain).accessibilityAddTraits(asks.contains(a) ? .isSelected : [])
      }
      if busy {
        ReadingMark(word: credentialWait.words ?? S.t("common.writing"))
        Button(S.t("common.stop")) { task?.cancel(); busy = false }.buttonStyle(.sandbagSecond)
      } else {
        Button(S.t("letter.write")) { write(grant: false) }.buttonStyle(.sandbag)
      }
      ReadModelCard(model: app.gateState, cloudCanRead: app.canReadInCloud("")) {
        if body_.isEmpty { useBuiltin() }
        editing = true
      }
      if let note { Text(note).font(T.small).foregroundStyle(T.p.text) }
      if app.missingPolicyNumber { ErrorLine(text: S.t("send.policy_number")) }
      if let draft { compare(draft) }
      if !body_.isEmpty { letterBody }
    }
    .onAppear {
      if let l = app.letter { body_ = l.body; origin = l.origin; asks = Set(l.asks.compactMap(Letter.Ask.init)); side = l.origin == "device" ? .device : (l.origin == "cloud" ? .cloud : nil) }
    }
    .sheet(item: $request) { req in
      SendSheet(request: req, onSend: { request = nil; app.recordSend(req); write(grant: true) }, onNotNow: { request = nil; useBuiltin() }).environment(app)
    }
  }

  private func label(_ a: Letter.Ask) -> String {
    switch a {
    case .advance: S.t("letter.advance")
    case .adjusterVisit: S.t("letter.visit")
    case .moreTime: S.t("letter.time")
    }
  }

  private var letterBody: some View {
    VStack(alignment: .leading, spacing: T.pad) {
      HStack {
        SectionTitle(S.t("letter.title"))
        Spacer()
        if let side { SourceChip(side: side) }
      }
      CardBox {
        VStack(alignment: .leading, spacing: T.pad) {
          Text(app.letterHead().insuredName.isEmpty ? "" : app.letterHead().insuredName).font(T.small).foregroundStyle(T.p.text)
          ForEach(Array(LetterRec.displayBody(body_, origin: origin).components(separatedBy: "\n\n").enumerated()), id: \.offset) { _, para in
            paragraph(para)
          }
        }
      }
      Button(editing ? S.t("common.done") : S.t("letter.edit")) { editing.toggle(); if !editing { save(edited: true) } }.buttonStyle(.sandbagSecond)
      if editing {
        FieldBox(label: S.t("letter.words_label")) {
          TextEditor(text: Binding(
            get: { LetterRec.displayBody(body_, origin: origin) },
            set: { body_ = $0 }
          )).font(T.body).frame(minHeight: T.size.editorMin).scrollContentBackground(.hidden)
        }
      }
    }
  }

  /// A paragraph with the app's numbers underlined.
  private func paragraph(_ text: String) -> Text {
    Letter.fillParts(text, values: app.slotValues()).reduce(Text("")) { acc, p in
      var t = Text(p.text)
      if p.slot != nil { t = t.underline().bold().foregroundColor(p.missing ? T.p.error : T.p.link) }
      return acc + t
    }
    .font(T.body)
  }

  private func compare(_ d: String) -> some View {
    CardBox(raised: true) {
      VStack(alignment: .leading, spacing: T.gap) {
        Text(S.t("letter.new_draft")).font(T.bodyBold).foregroundStyle(T.p.text)
        if comparing { Text(app.filledBody(draftSide == nil ? d : plainAnswer(d))).font(T.small).foregroundStyle(T.p.text) }
        Button(S.t(comparing ? "letter.hide" : "letter.see")) { comparing.toggle() }.buttonStyle(.sandbagSecond)
        HStack(spacing: T.gap) {
          Button(S.t("letter.use_draft")) { body_ = d; side = draftSide; origin = draftSide == nil ? "builtin" : (draftSide == .device ? "device" : "cloud"); draft = nil; save() }.buttonStyle(.sandbag)
          Button(S.t("letter.keep_mine")) { draft = nil }.buttonStyle(.sandbagSecond)
        }
      }
    }
  }

  private func save(edited: Bool = false) {
    guard !body_.isEmpty else { return }
    app.saveLetter(body: body_, asks: Array(asks), origin: origin, model: nil, edited: edited || app.letter?.edited == true)
  }

  private func useBuiltin() {
    let b = app.builtinLetterBody(asks: Array(asks))
    apply(b, side: nil, builtin: true)
  }

  private func apply(_ text: String, side s: SourceChip.Side?, builtin: Bool) {
    if body_.isEmpty { body_ = text; side = s; origin = builtin ? "builtin" : (s == .device ? "device" : "cloud"); save() }
    else { draft = text; draftSide = s }
  }

  private func write(grant: Bool) {
    busy = true
    note = nil
    app.log("letter_start", ["source": .word("device"), "ms": .word("lt1s"), "ok": .word("1")])
    let status = CredentialWaitStatus()
    credentialWait = status
    task = Task {
      let r = await status.run { await app.writeLetterDraft(asks: Array(asks), grantSend: grant) }
      guard !Task.isCancelled else { return }
      busy = false
      switch r {
      case let .draft(b, s, _): apply(b, side: s, builtin: false)
      case let .builtin(b): note = S.t("letter.standard"); apply(b, side: nil, builtin: true)
      case let .needsSend(req): request = req
      }
    }
  }
}
