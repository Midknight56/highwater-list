import HighwaterLogic
import SwiftUI

extension AppModel {
  static let glyphs: [String: String] = [
    "electronics": "tv", "appliances": "refrigerator", "furniture": "chair.lounge", "kitchenware": "fork.knife", "clothing_shoes": "tshirt",
    "bedding_linens": "bed.double", "tools_garden": "wrench.and.screwdriver", "sports_outdoor": "figure.run", "toys_games": "teddybear",
    "books_media_software": "book", "jewelry_watches": "clock", "art_antiques": "paintpalette", "cash_papers": "doc.text",
    "food_pantry": "takeoutbag.and.cup.and.straw", "other": "shippingbox",
  ]

  /// "$450.00", "No price", or "About $450.00" for an estimate.
  func priceWords(_ i: Item) -> String {
    switch i.priceState {
    case .confirmed: i.unitPriceMinor.map(money) ?? S.t("room.no_price")
    case .estimate: (i.estLowMinor.flatMap { lo in i.estHighMinor.map { S.t("room.about", ["amount": money(Sums.mid(lo, $0))]) } }) ?? S.t("room.no_price")
    case .none: S.t("room.no_price")
    }
  }
}

/// A row of an item: thumbnail or glyph, name, "x2", price, a chip if a model made it.
struct ItemRow: View {
  @Environment(AppModel.self) private var app
  var item: Item

  var body: some View {
    HStack(spacing: T.gap) {
      ZStack {
        RoundedRectangle(cornerRadius: T.radius.control).fill(T.p.raised)
        if let id = item.photoIds.first, let img = app.thumbnail(id) {
          Image(uiImage: img).resizable().scaledToFill().clipShape(RoundedRectangle(cornerRadius: T.radius.control))
        } else {
          Image(systemName: T.icon.category[item.category] ?? T.icon.fallbackItem).font(T.glyph.rowIcon).foregroundStyle(T.p.main)
        }
      }
      .frame(width: T.size.touch, height: T.size.touch)
      VStack(alignment: .leading, spacing: T.space.hair) {
        HStack(spacing: T.space.snug) {
          Text(item.name).font(T.bodyBold).foregroundStyle(T.p.text).lineLimit(2)
          if item.qty > 1 { Text("x\(item.qty)").font(T.moneySmall).foregroundStyle(T.p.secondText) }
        }
        HStack(spacing: T.space.snug) {
          Text(app.priceWords(item)).font(T.moneySmall).foregroundStyle(item.priceState == .none ? T.p.secondText : T.p.text)
          if let side = AppModel.chip(for: item.source) { SourceChip(side: side) }
        }
      }
      Spacer(minLength: 0)
    }
    .padding(T.pad)
    .frame(minHeight: T.size.itemRow)
    .background(RoundedRectangle(cornerRadius: T.radius.card).fill(T.p.surface))
    .overlay(
      RoundedRectangle(cornerRadius: T.radius.card)
        .stroke(T.p.line, style: StrokeStyle(lineWidth: item.confirmed ? 1 : 2, dash: item.confirmed ? [] : [6, 4]))
    )
    .accessibilityElement(children: .combine)
  }
}

/// S4 Room: everything in one room and the ways to add.
struct RoomScreen: View {
  @Environment(AppModel.self) private var app
  @Environment(Nav.self) private var nav
  let roomId: String
  @State private var confirmDelete: Item?
  @State private var renaming = false
  @State private var newName = ""
  @State private var refusal: String?
  @State private var keepingAll = false
  @State private var pendingKeep: [String] = []
  @State private var askDeleteRoom = false
  /// A Keep or Drop that did not save, by row: the row says "Not saved, retry" and a tap runs it again.
  @State private var retry: [String: RowAction] = [:]

  enum RowAction { case keep(String?), drop }

  @Environment(\.dynamicTypeSize) private var textSize
  private var room: Room? { app.room(roomId) }
  private var rows: [Item] { app.items(in: roomId) }

  var body: some View {
    VStack(spacing: T.space.none) {
      header
      if let refusal { ErrorLine(text: refusal).padding(.horizontal, T.edge) }
      ModelBanner(roomId: roomId) { nav.sheet = .line(roomId) }
      if rows.isEmpty { emptyBody } else { list }
      if !textSize.isAccessibilitySize { addBar }
    }
    .background(T.p.background)
    .toolbar(.hidden, for: .navigationBar)
    .onAppear { app.useRoom(roomId) }
    .alert(S.t("room.rename"), isPresented: $renaming) {
      TextField(S.t("list.room_name"), text: $newName)
      Button(S.t("common.save")) { if let room { app.renameRoom(room, to: newName) } }
      Button(S.t("common.cancel"), role: .cancel) {}
    }
    .alert(S.t("room.delete_item", ["name": confirmDelete?.name ?? ""]), isPresented: Binding(get: { confirmDelete != nil }, set: { if !$0 { confirmDelete = nil } })) {
      Button(S.t("common.delete"), role: .destructive) { if let i = confirmDelete { app.deleteItem(i) } }
      Button(S.t("common.cancel"), role: .cancel) {}
    }
    .alert(S.t("room.delete_ask", ["name": room?.name ?? ""]), isPresented: $askDeleteRoom) {
      Button(S.t("common.delete"), role: .destructive) { if let room { refusal = app.deleteRoom(room); if refusal == nil { nav.listPath = [] } } }
      Button(S.t("common.cancel"), role: .cancel) {}
    }
    .sheet(isPresented: $keepingAll) { DamageChoiceSheet { state in run(pendingKeep, .keep(state)); keepingAll = false } }
  }

  private var header: some View {
    HStack(spacing: T.gap) {
      Button { nav.listPath = [] } label: { Image(systemName: T.icon.chevronLeft).font(T.glyph.back).frame(width: T.size.touch, height: T.size.touch) }
        .foregroundStyle(T.p.main).accessibilityLabel(S.t("common.back"))
      Menu {
        Button(S.t("room.rename")) { newName = room?.name ?? ""; renaming = true }
        Button(S.t("room.move_up")) { if let room { app.moveRoom(room, by: -1) } }
        Button(S.t("room.move_down")) { if let room { app.moveRoom(room, by: 1) } }
        Button(S.t("common.delete"), role: .destructive) { askDeleteRoom = true }
      } label: {
        HStack(spacing: T.space.snug) {
          Text(room?.name ?? S.t("item.room")).font(T.title).foregroundStyle(T.p.text).lineLimit(textSize.isAccessibilitySize ? 2 : 1)
          Image(systemName: T.icon.chevronDown).font(T.glyph.dropdown).foregroundStyle(T.p.main)
        }
      }
      .accessibilityLabel(S.t("room.menu_label", ["name": room?.name ?? S.t("item.room")]))
      Spacer(minLength: 0)
      if !app.priceRows(room: roomId).isEmpty {
        Button { nav.sheet = .prices(roomId) } label: { ChipView(text: S.t("room.prices"), kind: .waiting, icon: T.icon.tag) }.buttonStyle(.plain).frame(minHeight: T.size.touch)
      }
    }
    .padding(.horizontal, T.pad)
  }

  private var emptyBody: some View {
    ScrollView {
      VStack(spacing: T.gap) {
        if textSize.isAccessibilitySize { addColumn }
        EmptyStateView(picture: { RoomScene() }, line: S.t("room.empty"))
        Text(app.proposalNote ?? "").font(T.small).foregroundStyle(T.p.secondText)
      }
      .padding(.horizontal, T.edge)
    }
  }

  private var list: some View {
    List {
      if textSize.isAccessibilitySize {
        addColumn
          .listRowBackground(Color.clear).listRowSeparator(.hidden)
          .listRowInsets(EdgeInsets(top: 4, leading: T.edge, bottom: 4, trailing: T.edge))
      }
      let unconfirmed = rows.filter { !$0.confirmed }
      if unconfirmed.count > 1 {
        HStack(spacing: T.gap) {
          Button(S.t("photo.keep_all")) { pendingKeep = unconfirmed.map(\.id); keepingAll = true }.buttonStyle(.sandbag)
          Button(S.t("photo.drop_all")) { run(unconfirmed.map(\.id), .drop) }.buttonStyle(.sandbagDanger)
        }
        .listRowBackground(Color.clear).listRowSeparator(.hidden)
        .listRowInsets(EdgeInsets(top: 4, leading: T.edge, bottom: 4, trailing: T.edge))
      }
      ForEach(rows) { item in
        VStack(spacing: T.space.snug) {
          Button { nav.sheet = .item(item.id) } label: { ItemRow(item: item) }.buttonStyle(.plain)
          if !item.confirmed {
            HStack(spacing: T.gap) {
              Button(S.t("common.keep")) { pendingKeep = [item.id]; keepingAll = true }.buttonStyle(.sandbag)
              Button(S.t("common.drop")) { run([item.id], .drop) }.buttonStyle(.sandbagSecond)
            }
          }
          if let again = retry[item.id] {
            Button(S.t("common.not_saved")) { run([item.id], again) }.buttonStyle(.sandbagDanger).accessibilityIdentifier("row.retry")
          }
        }
        .listRowBackground(Color.clear).listRowSeparator(.hidden)
        .listRowInsets(EdgeInsets(top: 4, leading: T.edge, bottom: 4, trailing: T.edge))
        .swipeActions(edge: .trailing) { Button(S.t("common.delete"), role: .destructive) { confirmDelete = item } }
      }
    }
    .listStyle(.plain)
    .scrollContentBackground(.hidden)
  }

  private func run(_ ids: [String], _ action: RowAction) {
    let ok = switch action {
    case let .keep(state): app.keep(ids, damage: state)
    case .drop: app.drop(ids)
    }
    for id in ids { retry[id] = ok ? nil : action }
  }

  /// "Photo", "Type", "What else?" and "By hand". At 320 wide they wrap to two rows; they never shrink below the rules.
  private var addBar: some View {
    LazyVGrid(columns: [GridItem(.flexible(), spacing: T.gap), GridItem(.flexible(), spacing: T.gap)], spacing: T.gap) {
      addButton(S.t("room.photo"), "camera") { nav.sheet = .photo(roomId) }
      addButton(S.t("room.type"), "text.cursor") { nav.sheet = .line(roomId) }
      addButton(S.t("room.what_else"), "questionmark.bubble") { nav.sheet = .whatElse(roomId) }
      addButton(S.t("room.by_hand"), "square.and.pencil") { nav.sheet = .newItem(roomId) }
    }
    .padding(.horizontal, T.edge)
    .padding(.vertical, T.gap)
    .frame(maxWidth: .infinity)
    .background(T.p.surface.overlay(alignment: .top) { Rectangle().fill(T.p.line).frame(height: T.size.hairline) })
  }

  private var addColumn: some View {
    VStack(spacing: T.gap) {
      addButton(S.t("room.photo"), "camera") { nav.sheet = .photo(roomId) }
      addButton(S.t("room.type"), "text.cursor") { nav.sheet = .line(roomId) }
      addButton(S.t("room.what_else"), "questionmark.bubble") { nav.sheet = .whatElse(roomId) }
      addButton(S.t("room.by_hand"), "square.and.pencil") { nav.sheet = .newItem(roomId) }
    }
  }

  private func addButton(_ title: String, _ icon: String, _ action: @escaping () -> Void) -> some View {
    Button(action: action) { Label(title, systemImage: icon).labelStyle(.titleAndIcon) }
      .buttonStyle(.sandbagSecond)
  }
}

extension AppModel {
  var proposalNote: String? { nil }
}

/// "What happened to these items?" Damaged, Destroyed or Missing, with nothing picked until the person picks (E20).
struct DamageChoiceSheet: View {
  @Environment(AppModel.self) private var app
  var picked: (String) -> Void
  @State private var choice: String?

  var body: some View {
    PointingScroll {
      VStack(alignment: .leading, spacing: T.gap) {
        Text(S.t("photo.what_happened")).font(T.title).foregroundStyle(T.p.text)
        ChoiceRow(label: S.t("common.pick_one"), options: ["damaged", "destroyed", "missing"].map { ($0, app.labels.damageState[$0] ?? $0) }, selection: $choice).pointTarget("damage.choice")
        MainButton(title: S.t("common.keep"), id: "damage.keep", why: choice == nil ? S.t("room.pick_to_go") : nil, fix: .point("damage.choice")) { if let choice { picked(choice) } }
      }
    }
    .padding(T.edge)
    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
    .background(T.p.background.ignoresSafeArea())
    .presentationDetents([.medium])
  }
}
