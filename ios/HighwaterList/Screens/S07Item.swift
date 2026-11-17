import HighwaterLogic
import PhotosUI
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
  @State private var noteSide: SourceChip.Side?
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
    ScreenFrame(title: isNew ? "New item" : "Item", close: { if dirty { confirmBack = true } else { nav.close() } }, closeLabel: "Back") {
      HintField(label: "Name", hint: "Sofa", text: Binding(get: { draft.name }, set: { draft.name = $0; stash() }), error: errors["name"])
      HintField(label: "Brand or model (optional)", hint: "Brand and model", text: $draft.brandModel)
      HStack(alignment: .top, spacing: T.gap) {
        VStack(alignment: .leading, spacing: 6) {
          Text("Quantity").font(T.smallBold).foregroundStyle(T.p.secondText)
          QtyStepper(qty: $draft.qty)
          if let e = errors["qty"] { ErrorLine(text: e) }
        }
        VStack(alignment: .leading, spacing: 6) {
          Text("Room").font(T.smallBold).foregroundStyle(T.p.secondText)
          Menu {
            ForEach(app.rooms) { r in Button(r.name) { draft.roomId = r.id } }
          } label: {
            HStack { Text(app.room(draft.roomId)?.name ?? "Room").font(T.smallBold).foregroundStyle(T.p.text); Image(systemName: "chevron.down").font(.system(size: 10, weight: .bold)).foregroundStyle(T.p.main) }
              .padding(.horizontal, 10).frame(minHeight: 44).background(RoundedRectangle(cornerRadius: 8).fill(T.p.raised))
          }
        }
      }
      VStack(alignment: .leading, spacing: 6) {
        Text("Category").font(T.smallBold).foregroundStyle(T.p.secondText)
        CategoryMenu(category: $draft.category)
      }
      HintField(label: "Age (years)", hint: "0 to 99", text: $ageText, error: errors["age"], keyboard: .numberPad)
      ChoiceRow(label: "Condition", options: [("new", "New"), ("good", "Good"), ("worn", "Worn")], selection: Binding(get: { draft.condition }, set: { draft.condition = $0 }))
      ChoiceRow(label: "State", options: [("destroyed", "Destroyed"), ("damaged", "Damaged"), ("missing", "Missing")], selection: Binding(get: { draft.damageState }, set: { draft.damageState = $0 }))
      if let e = errors["state"] { ErrorLine(text: e) }
      priceBlock
      noteBlock
      photosBlock
      HintField(label: "Insurer paid for the whole row (optional)", hint: "0.00", text: $paidText, error: errors["paid"], keyboard: .decimalPad)
      if !errors.isEmpty { ErrorLine(text: "Fix the marked fields to save.") }
      Button("Save") { save() }.buttonStyle(.sandbag)
      if !isNew { Button("Delete") { confirmDelete = true }.buttonStyle(.sandbagDanger) }
    }
    .onAppear {
      priceText = Self.priceString(draft, places: app.places)
      ageText = draft.ageYears.map(String.init) ?? ""
      paidText = draft.insurerPaidMinor.map { Money.plainAmount($0, places: app.places) } ?? ""
      noteWords = draft.damageNote
    }
    .onChange(of: scenePhase) { _, p in if p != .active { stash() } }
    .alert("Save changes?", isPresented: $confirmBack) {
      Button("Save") { save() }
      Button("Discard", role: .destructive) { Self.clearDraft(original.id); nav.close() }
      Button("Keep editing", role: .cancel) {}
    }
    .alert("Delete \(draft.name.isEmpty ? "this item" : draft.name)?", isPresented: $confirmDelete) {
      Button("Delete", role: .destructive) { Self.clearDraft(original.id); app.deleteItem(original); nav.close() }
      Button("Cancel", role: .cancel) {}
    }
    .sheet(item: $request) { req in
      SendSheet(request: req, onSend: { request = nil; app.recordSend(req); runNote(grant: true) }, onNotNow: { request = nil; useOwnWords() }).environment(app)
    }
  }

  // MARK: Price

  private var priceBlock: some View {
    VStack(alignment: .leading, spacing: T.pad) {
      if draft.priceState == .estimate, let lo = draft.estLowMinor, let hi = draft.estHighMinor, !typingOwn {
        CardBox(raised: true) {
          VStack(alignment: .leading, spacing: T.pad) {
            Text("Suggested range \(app.money(lo)) to \(app.money(hi)). Check a store price.").font(T.body).foregroundStyle(T.p.text)
            HStack(spacing: T.gap) {
              Button("Use \(app.money(Sums.mid(lo, hi)))") { draft = app.acceptEstimate(draft); priceText = Self.priceString(draft, places: app.places) }.buttonStyle(.sandbag)
              Button("Type my own") { typingOwn = true }.buttonStyle(.sandbagSecond)
            }
          }
        }
      } else {
        HintField(label: "Price to replace, each", hint: "450.00", text: Binding(get: { priceText }, set: { priceText = $0 }), error: errors["price"], keyboard: .decimalPad)
        if let minor = lineMinor { Text("Line total \(app.money(minor))").font(T.money(14)).foregroundStyle(T.p.secondText) }
        if draft.priceState == .confirmed, draft.priceOrigin != "typed", !draft.priceChecked {
          Text("Estimate you accepted").font(T.smallBold).foregroundStyle(T.p.waiting)
          Button("I checked this price") { draft = app.markChecked(draft) }.buttonStyle(.sandbagSecond)
        } else if draft.priceState == .confirmed, draft.priceChecked, draft.priceOrigin != "typed" {
          Label("Price checked", systemImage: "checkmark.circle").font(T.smallBold).foregroundStyle(T.p.deviceChip)
        }
      }
      if draft.priceState == .none, priceText.isEmpty { Text("Use the price to buy it new at an ordinary store.").font(T.small).foregroundStyle(T.p.secondText) }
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
        Text("What happened").font(T.smallBold).foregroundStyle(T.p.secondText)
        Spacer()
        if let side = noteSide { SourceChip(side: side) }
      }
      FieldBox(label: "Damage note") {
        TextField("", text: $draft.damageNote, prompt: Text("wet, swollen, will not power on").foregroundStyle(T.p.secondText), axis: .vertical).lineLimit(2...4)
      }
      if let e = errors["note"] { ErrorLine(text: e) }
      if noteBusy {
        ReadingMark(word: "Writing")
      } else {
        Button("Write it for me") { noteWords = draft.damageNote; runNote(grant: false) }
          .buttonStyle(.sandbagSecond).disabled(draft.damageNote.trimmingCharacters(in: .whitespaces).isEmpty)
      }
    }
  }

  private func runNote(grant: Bool) {
    noteBusy = true
    let words = noteWords
    Task {
      let r = await app.writeNote(item: draft, words: words, grantSend: grant)
      noteBusy = false
      switch r {
      case let .note(text, side): draft.damageNote = text; noteSide = side
      case let .own(own): draft.damageNote = own; noteSide = nil
      case let .needsSend(req): request = req
      }
    }
  }

  private func useOwnWords() { noteSide = nil }

  // MARK: Photos

  private var photosBlock: some View {
    VStack(alignment: .leading, spacing: T.pad) {
      Text("Photos").font(T.smallBold).foregroundStyle(T.p.secondText)
      ScrollView(.horizontal, showsIndicators: false) {
        HStack(spacing: T.gap) {
          ForEach(draft.photoIds, id: \.self) { id in
            VStack(spacing: 4) {
              Button { nav.sheet = .photoView(id) } label: {
                Group {
                  if let img = app.thumbnail(id) { Image(uiImage: img).resizable().scaledToFill() } else { Image(systemName: "photo").foregroundStyle(T.p.main) }
                }
                .frame(width: 64, height: 64).background(T.p.raised).clipShape(RoundedRectangle(cornerRadius: 8))
              }
              .accessibilityLabel("View photo")
              Button("Remove") { draft.photoIds.removeAll { $0 == id } }.font(T.small).foregroundStyle(T.p.main).frame(minHeight: 44)
            }
          }
          if draft.photoIds.count < 12 {
            PhotosPicker(selection: $pick, matching: .images) {
              Image(systemName: "plus").frame(width: 64, height: 64).foregroundStyle(T.p.main)
                .background(RoundedRectangle(cornerRadius: 8).stroke(T.p.line, style: StrokeStyle(lineWidth: 2, dash: [5, 4])))
            }
            .accessibilityLabel("Add photo")
          }
        }
        .padding(.vertical, 2)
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
    if !ageText.isEmpty, Int(ageText) == nil { e["age"] = "Age is 0 to 99 years" }
    var paid: Int?
    let paidTrim = paidText.trimmingCharacters(in: .whitespaces)
    if !paidTrim.isEmpty {
      if paidTrim.allSatisfy({ "0.,".contains($0) }) { paid = 0 }
      else if case let .success(v) = Money.parse(paidTrim, places: app.places, max: Money.lineMax) { paid = v }
      else { e["paid"] = "Use up to \(app.places) decimal places" }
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
