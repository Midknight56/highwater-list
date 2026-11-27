import HighwaterLogic
import PhotosUI
import HybridKit
import SwiftUI

/// S7 Item: see and fix one item. A draft survives the app going to the background. Back asks only when there are
/// unsaved changes, with "Save", "Discard" and "Keep editing".
struct ItemScreen: View {
  @Environment(AppModel.self) private var app
  @Environment(Nav.self) private var nav
  let original: Item
  let isNew: Bool

  @State private var draft: Item
  @State private var priceText = ""
  @State private var ageText = ""
  @State private var paidText = ""
  @State private var errors: FieldErrors = [:]
  @State private var confirmBack = false
  @State private var confirmDelete = false
  @State private var noteWords = ""
  @FocusState private var noteFocused: Bool
  @State private var editingOwnNote = false
  @State private var noteSide: SourceChip.Side?
  @State private var credentialWait = CredentialWaitStatus()
  @State private var noteBusy = false
  @State private var request: AppModel.SendRequest?
  @State private var typingOwn = false
  @State private var pick: PhotosPickerItem?
  @Environment(\.scenePhase) private var scenePhase

  init(item: Item, isNew: Bool) {
    original = item
    self.isNew = isNew
    _draft = State(initialValue: Self.restoreDraft(item))
  }

  private var dirty: Bool { draft != original || priceChanged || ageChanged || paidChanged }
  private var priceChanged: Bool { priceText != Self.priceString(original, places: app.places) }
  private var ageChanged: Bool { ageText != (original.ageYears.map(String.init) ?? "") }
  private var paidChanged: Bool { paidText != (original.insurerPaidMinor.map { Money.plainAmount($0, places: app.places) } ?? "") }

  static func priceString(_ i: Item, places: Int) -> String {
    i.priceState == .confirmed ? i.unitPriceMinor.map { Money.plainAmount($0, places: places) } ?? "" : ""
  }

  var body: some View {
    ScreenFrame(title: S.t(isNew ? "item.new" : "item.title"), close: { if dirty { confirmBack = true } else { nav.close() } }, closeLabel: S.t("common.back")) {
      if let side = app.chip(for: original), side == .unknown || (!original.confirmed && original.madeBy == "photo") {
        SourceChip(side: side)
      }
      HintField(label: S.t("item.name"), hint: "Sofa", text: Binding(get: { draft.displayName }, set: { draft.name = $0; stash() }), error: errors["name"])
      HintField(label: S.t("item.brand"), hint: S.t("item.brand"), text: $draft.brandModel)
      ViewThatFits(in: .horizontal) {
        HStack(alignment: .top, spacing: T.gap) { qtyBlock; roomBlock }
        VStack(alignment: .leading, spacing: T.gap) { qtyBlock; roomBlock }
      }
      VStack(alignment: .leading, spacing: T.space.snug) {
        Text(S.t("item.category")).font(T.smallBold).foregroundStyle(T.p.secondText)
        CategoryMenu(category: $draft.category)
      }
      HintField(label: S.t("item.age"), hint: "0 to 99", text: $ageText, error: errors["age"], keyboard: .numberPad)
      ChoiceRow(label: S.t("item.condition"), options: [("new", "New"), ("good", "Good"), ("worn", "Worn")], selection: Binding(get: { draft.condition }, set: { draft.condition = $0 }))
      ChoiceRow(label: S.t("item.state"), options: [("destroyed", "Destroyed"), ("damaged", "Damaged"), ("missing", "Missing")], selection: Binding(get: { draft.damageState }, set: { draft.damageState = $0 }))
      if let e = errors["state"] { ErrorLine(text: e) }
      priceBlock
      noteBlock
      photosBlock
      HintField(label: S.t("item.paid"), hint: "0.00", text: $paidText, error: errors["paid"], keyboard: .decimalPad)
      if !errors.isEmpty { ErrorLine(text: S.t("item.fix_fields")) }
      Button(S.t("common.save")) { save() }.buttonStyle(.sandbag)
      if !isNew { Button(S.t("common.delete")) { confirmDelete = true }.buttonStyle(.sandbagDanger) }
    }
    .onAppear {
      priceText = Self.priceString(draft, places: app.places)
      ageText = draft.ageYears.map(String.init) ?? ""
      paidText = draft.insurerPaidMinor.map { Money.plainAmount($0, places: app.places) } ?? ""
      noteWords = draft.damageNote
    }
    .onChange(of: scenePhase) { _, p in if p != .active { stash() } }
    .alert(S.t("item.unsaved"), isPresented: $confirmBack) {
      Button(S.t("common.save")) { save() }
      Button(S.t("common.discard"), role: .destructive) { Self.clearDraft(original.id); nav.close() }
      Button(S.t("common.keep_editing"), role: .cancel) {}
    }
    .alert(S.t("room.delete_item", ["name": draft.displayName]), isPresented: $confirmDelete) {
      Button(S.t("common.delete"), role: .destructive) { Self.clearDraft(original.id); app.deleteItem(original); nav.close() }
      Button(S.t("common.cancel"), role: .cancel) {}
    }
    .sheet(item: $request) { req in
      SendSheet(request: req, onSend: { request = nil; app.recordSend(req); runNote(grant: true) }, onNotNow: { request = nil; useOwnWords() }).environment(app)
    }
  }

  private var qtyBlock: some View {
      VStack(alignment: .leading, spacing: T.space.snug) {
        Text(S.t("item.qty")).font(T.smallBold).foregroundStyle(T.p.secondText)
        QtyStepper(qty: $draft.qty)
        if let e = errors["qty"] { ErrorLine(text: e) }
      }
  }

  private var roomBlock: some View {
      VStack(alignment: .leading, spacing: T.space.snug) {
        Text(S.t("item.room")).font(T.smallBold).foregroundStyle(T.p.secondText)
        Menu {
          ForEach(app.rooms) { r in Button(r.name) { draft.roomId = r.id } }
        } label: {
          HStack(spacing: T.space.cozy) {
            Text(app.room(draft.roomId)?.name ?? S.t("item.room")).font(T.body).foregroundStyle(T.p.text)
            Spacer(minLength: 0)
            SymbolIcon(T.icon.chevronDown).foregroundStyle(T.p.link)
          }
          .inputBox()
        }
      }
      
  }

  // MARK: Price

  private var priceBlock: some View {
    VStack(alignment: .leading, spacing: T.pad) {
      if draft.priceState == .estimate, let lo = draft.estLowMinor, let hi = draft.estHighMinor, !typingOwn {
        CardBox(raised: true) {
          VStack(alignment: .leading, spacing: T.pad) {
            Text(S.t("item.suggested", ["low": app.money(lo), "high": app.money(hi)])).font(T.body).foregroundStyle(T.p.text)
            HStack(spacing: T.gap) {
              Button(S.t("item.use", ["amount": app.money(Sums.mid(lo, hi))])) { draft = app.acceptEstimate(draft); priceText = Self.priceString(draft, places: app.places) }.buttonStyle(.sandbag)
              Button(S.t("item.type_own")) { typingOwn = true }.buttonStyle(.sandbagSecond)
            }
          }
        }
      } else {
        HintField(label: S.t("item.price"), hint: "450.00", text: Binding(get: { priceText }, set: { priceText = $0 }), error: errors["price"], keyboard: .decimalPad)
        if let minor = lineMinor { Text(S.t("item.line_total", ["amount": app.money(minor)])).font(T.moneySmall).foregroundStyle(T.p.secondText) }
        if draft.priceState == .confirmed, draft.priceOrigin != "typed", !draft.priceChecked {
          Text(S.t("item.accepted")).font(T.smallBold).foregroundStyle(T.p.waitWords)
          Button(S.t("item.i_checked")) { draft = app.markChecked(draft) }.buttonStyle(.sandbagSecond)
        } else if draft.priceState == .confirmed, draft.priceChecked, draft.priceOrigin != "typed" {
          Label { Text(S.t("item.i_checked")) } icon: { SymbolIcon(T.icon.checked) }.font(T.smallBold).foregroundStyle(T.p.ok)
        }
      }
      if draft.priceState == .none, priceText.isEmpty { Text(S.t("prices.help")).font(T.small).foregroundStyle(T.p.secondText) }
    }
  }

  private var lineMinor: Int? {
    if case let .success(u) = Money.parse(priceText, places: app.places) { return u * draft.qty }
    if let u = draft.unitPriceMinor, draft.priceState == .confirmed, priceText.isEmpty == false { return u * draft.qty }
    return nil
  }

  // MARK: Note

  private var noteBlock: some View {
    VStack(alignment: .leading, spacing: T.pad) {
      HStack {
        Text(S.t("setup.cause")).font(T.smallBold).foregroundStyle(T.p.secondText)
        Spacer()
        if let side = noteSide { SourceChip(side: side) }
      }
      FieldBox(label: S.t("item.note")) {
        let shownNote = Binding(
          get: { editingOwnNote ? draft.damageNote : plainAnswer(draft.damageNote) },
          set: { draft.damageNote = $0; editingOwnNote = true }
        )
        TextField("", text: shownNote, prompt: Text(S.t("item.note_words")).foregroundStyle(T.p.secondText), axis: .vertical).lineLimit(2...4).focused($noteFocused)
      }
      .pointTarget("item.note")
      // A model wrote the note: the person reads it before the save.
      if noteSide != nil { Text(S.t("item.read_note")).font(T.smallBold).foregroundStyle(T.p.waitWords) }
      if let e = errors["note"] { ErrorLine(text: e) }
      let words = draft.damageNote.trimmingCharacters(in: .whitespacesAndNewlines)
      let noteEmpty = draft.damageNote.trimmingCharacters(in: .whitespaces).isEmpty
      MainButton(title: S.t("item.write_it"), id: "item.write_it", why: noteEmpty ? "Type a few words first." : nil,  // words-ok: no key
                 fix: .point("item.note"), busy: noteBusy ? credentialWait.words ?? S.t("common.writing") : nil, kind: .second) { noteWords = draft.damageNote; runNote(grant: false) }
      if !isNew || !words.isEmpty {
        ReadModelCard(model: app.gateState, cloudCanRead: app.canReadInCloud(draft.name + " " + words)) { noteFocused = true }
      }
    }
  }

  private func runNote(grant: Bool) {
    noteBusy = true
    let words = noteWords
    let status = CredentialWaitStatus()
    credentialWait = status
    Task {
      let r = await status.run { await app.writeNote(item: draft, words: words, grantSend: grant) }
      noteBusy = false
      switch r {
      case let .note(text, side): draft.damageNote = text; editingOwnNote = false; noteSide = side
      case let .own(own): draft.damageNote = own; editingOwnNote = true; noteSide = nil
      case let .needsSend(req): request = req
      }
    }
  }

  private func useOwnWords() { noteSide = nil }

  // MARK: Photos

  private var photosBlock: some View {
    VStack(alignment: .leading, spacing: T.pad) {
      Text(S.t("item.photos")).font(T.smallBold).foregroundStyle(T.p.secondText)
      ScrollView(.horizontal, showsIndicators: false) {
        HStack(spacing: T.gap) {
          ForEach(draft.photoIds, id: \.self) { id in
            VStack(spacing: T.space.tight) {
              Button { nav.sheet = .photoView(id) } label: {
                Group {
                  if let img = app.thumbnail(id) { Image(uiImage: img).resizable().scaledToFill() } else { SymbolIcon(T.icon.photo).foregroundStyle(T.p.link) }
                }
                .frame(width: T.size.photoTile, height: T.size.photoTile).background(T.p.raised).clipShape(RoundedRectangle(cornerRadius: T.radius.control))
              }
              .accessibilityLabel(S.t("viewer.title"))
              Button("Remove") { draft.photoIds.removeAll { $0 == id } }.font(T.small).foregroundStyle(T.p.link).frame(minHeight: T.size.touch)
            }
          }
          if draft.photoIds.count < 12 {
            PhotosPicker(selection: $pick, matching: .images) {
              SymbolIcon(T.icon.plus).frame(width: T.size.photoTile, height: T.size.photoTile).foregroundStyle(T.p.link)
                .background(RoundedRectangle(cornerRadius: T.radius.control).stroke(T.p.line, style: StrokeStyle(lineWidth: T.stroke.edge, dash: T.stroke.dash)))
            }
            .accessibilityLabel(S.t("item.add_photo"))
          }
        }
        .padding(.vertical, T.space.hair)
      }
    }
    .onChange(of: pick) { _, item in
      guard let item else { return }
      Task {
        if let data = try? await item.loadTransferable(type: Data.self), case let .success(p) = app.addPhoto(data: data, roomId: draft.roomId) { draft.photoIds.append(p.id) }
        pick = nil
      }
    }
  }

  // MARK: Save and draft

  private func save() {
    var d = draft
    d.ageYears = ageText.trimmingCharacters(in: .whitespaces).isEmpty ? nil : Int(ageText)
    var e = app.itemErrors(d, priceText: priceText)
    if !ageText.isEmpty, Int(ageText) == nil { e["age"] = S.t("item.age_error") }
    var paid: Int?
    let paidTrim = paidText.trimmingCharacters(in: .whitespaces)
    if !paidTrim.isEmpty {
      if paidTrim.allSatisfy({ "0.,".contains($0) }) { paid = 0 }
      else if case let .success(v) = Money.parse(paidTrim, places: app.places, max: Money.lineMax) { paid = v }
      else { e["paid"] = S.t("item.places_error", ["n": app.places]) }
    }
    errors = e
    guard e.isEmpty else { return }
    d.insurerPaidMinor = paid
    if !priceText.trimmingCharacters(in: .whitespaces).isEmpty, case let .success(u) = Money.parse(priceText, places: app.places) {
      if d.unitPriceMinor != u || d.priceState != .confirmed || d.priceOrigin != "typed" { d = app.setTypedPrice(d, minor: u) }
    } else if priceText.trimmingCharacters(in: .whitespaces).isEmpty, d.priceState == .confirmed, original.priceState == .confirmed, d.priceOrigin == "typed" {
      d.priceState = .none; d.unitPriceMinor = nil; d.priceOrigin = "none"; d.priceChecked = false
    }
    d.confirmed = true
    if app.saveItem(d) {
      Self.clearDraft(original.id)
      nav.close()
    }
  }

  private static func key(_ id: String) -> String { "highwater.draft.\(id)" }

  private func stash() {
    guard dirty, let data = try? JSONEncoder().encode(draft) else { return }
    UserDefaults.standard.set(data, forKey: Self.key(original.id))
  }

  static func restoreDraft(_ item: Item) -> Item {
    guard let data = UserDefaults.standard.data(forKey: key(item.id)), let d = try? JSONDecoder().decode(Item.self, from: data) else { return item }
    return d
  }

  static func clearDraft(_ id: String) { UserDefaults.standard.removeObject(forKey: key(id)) }
}
