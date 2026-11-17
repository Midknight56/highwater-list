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
    case .confirmed: i.unitPriceMinor.map(money) ?? "No price"
    case .estimate: (i.estLowMinor.flatMap { lo in i.estHighMinor.map { "About \(money(Sums.mid(lo, $0)))" } }) ?? "No price"
    case .none: "No price"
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
        RoundedRectangle(cornerRadius: 8).fill(T.p.raised)
        if let id = item.photoIds.first, let img = app.thumbnail(id) {
          Image(uiImage: img).resizable().scaledToFill().clipShape(RoundedRectangle(cornerRadius: 8))
        } else {
          Image(systemName: AppModel.glyphs[item.category] ?? "shippingbox").font(.system(size: 20)).foregroundStyle(T.p.main)
        }
      }
      .frame(width: 44, height: 44)
      VStack(alignment: .leading, spacing: 2) {
        HStack(spacing: 6) {
          Text(item.name).font(T.bodyBold).foregroundStyle(T.p.text).lineLimit(2)
          if item.qty > 1 { Text("x\(item.qty)").font(T.money(14)).foregroundStyle(T.p.secondText) }
        }
        HStack(spacing: 6) {
          Text(app.priceWords(item)).font(T.money(14)).foregroundStyle(item.priceState == .none ? T.p.secondText : T.p.text)
          if let side = AppModel.chip(for: item.source) { SourceChip(side: side) }
        }
      }
      Spacer(minLength: 0)
    }
    .padding(T.pad)
    .frame(minHeight: 60)
    .background(RoundedRectangle(cornerRadius: T.corner).fill(T.p.surface))
    .overlay(
      RoundedRectangle(cornerRadius: T.corner)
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

  private var room: Room? { app.room(roomId) }
  private var rows: [Item] { app.items(in: roomId) }

  var body: some View {
    VStack(spacing: 0) {
      header
      if let refusal { ErrorLine(text: refusal).padding(.horizontal, T.edge) }
      ModelBanner(roomId: roomId) { nav.sheet = .line(roomId) }
      if rows.isEmpty { emptyBody } else { list }
      addBar
    }
    .background(T.p.background)
    .toolbar(.hidden, for: .navigationBar)
    .onAppear { app.useRoom(roomId) }
    .alert("Rename room", isPresented: $renaming) {
      TextField("Room name", text: $newName)
      Button("Save") { if let room { app.renameRoom(room, to: newName) } }
      Button("Cancel", role: .cancel) {}
    }
    .alert("Delete \(confirmDelete?.name ?? "item")?", isPresented: Binding(get: { confirmDelete != nil }, set: { if !$0 { confirmDelete = nil } })) {
      Button("Delete", role: .destructive) { if let i = confirmDelete { app.deleteItem(i) } }
      Button("Cancel", role: .cancel) {}
    }
    .sheet(isPresented: $keepingAll) { DamageChoiceSheet { state in app.keep(pendingKeep, damage: state); keepingAll = false } }
  }

  private var header: some View {
    HStack(spacing: T.gap) {
      Button { nav.listPath = [] } label: { Image(systemName: "chevron.left").font(.system(size: 17, weight: .bold)).frame(width: 44, height: 44) }
        .foregroundStyle(T.p.main).accessibilityLabel("Back to List")
      Menu {
        Button("Rename") { newName = room?.name ?? ""; renaming = true }
        Button("Move up") { if let room { app.moveRoom(room, by: -1) } }
        Button("Move down") { if let room { app.moveRoom(room, by: 1) } }
        Button("Delete room", role: .destructive) { if let room { refusal = app.deleteRoom(room); if refusal == nil { nav.listPath = [] } } }
      } label: {
        HStack(spacing: 6) {
          Text(room?.name ?? "Room").font(T.title).foregroundStyle(T.p.text).lineLimit(1)
          Image(systemName: "chevron.down").font(.system(size: 12, weight: .bold)).foregroundStyle(T.p.main)
        }
      }
      .accessibilityLabel("\(room?.name ?? "Room"). Rename or delete.")
      Spacer(minLength: 0)
      if !app.priceRows(room: roomId).isEmpty {
        Button { nav.sheet = .prices(roomId) } label: { ChipView(text: "Prices", kind: .waiting, icon: "tag") }.buttonStyle(.plain).frame(minHeight: 44)
      }
    }
    .padding(.horizontal, T.pad)
  }

  private var emptyBody: some View {
    ScrollView {
      VStack(spacing: T.gap) {
        EmptyStateView(picture: { RoomScene() }, line: "What was in this room?")
        Text(app.proposalNote ?? "").font(T.small).foregroundStyle(T.p.secondText)
      }
      .padding(.horizontal, T.edge)
    }
  }

  private var list: some View {
    List {
      let unconfirmed = rows.filter { !$0.confirmed }
      if unconfirmed.count > 1 {
        HStack(spacing: T.gap) {
          Button("Keep all") { pendingKeep = unconfirmed.map(\.id); keepingAll = true }.buttonStyle(.sandbag)
          Button("Drop all") { app.drop(unconfirmed.map(\.id)) }.buttonStyle(.sandbagDanger)
        }
        .listRowBackground(Color.clear).listRowSeparator(.hidden)
        .listRowInsets(EdgeInsets(top: 4, leading: T.edge, bottom: 4, trailing: T.edge))
      }
      ForEach(rows) { item in
        VStack(spacing: 6) {
          Button { nav.sheet = .item(item.id) } label: { ItemRow(item: item) }.buttonStyle(.plain)
          if !item.confirmed {
            HStack(spacing: T.gap) {
              Button("Keep") { pendingKeep = [item.id]; keepingAll = true }.buttonStyle(.sandbag)
              Button("Drop") { app.drop([item.id]) }.buttonStyle(.sandbagSecond)
            }
          }
        }
        .listRowBackground(Color.clear).listRowSeparator(.hidden)
        .listRowInsets(EdgeInsets(top: 4, leading: T.edge, bottom: 4, trailing: T.edge))
        .swipeActions(edge: .trailing) { Button("Delete", role: .destructive) { confirmDelete = item } }
      }
    }
    .listStyle(.plain)
    .scrollContentBackground(.hidden)
  }

  /// "Photo", "Type", "What else?" and "By hand". At 320 wide they wrap to two rows; they never shrink below the rules.
  private var addBar: some View {
    LazyVGrid(columns: [GridItem(.flexible(), spacing: T.gap), GridItem(.flexible(), spacing: T.gap)], spacing: T.gap) {
      addButton("Photo", "camera") { nav.sheet = .photo(roomId) }
      addButton("Type", "text.cursor") { nav.sheet = .line(roomId) }
      addButton("What else?", "questionmark.bubble") { nav.sheet = .whatElse(roomId) }
      addButton("By hand", "square.and.pencil") { nav.sheet = .newItem(roomId) }
    }
    .padding(.horizontal, T.edge)
    .padding(.vertical, T.gap)
    .frame(maxWidth: .infinity)
    .background(T.p.surface.overlay(alignment: .top) { Rectangle().fill(T.p.line).frame(height: 1) })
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
  var picked: (String) -> Void
  @State private var choice: String?

  var body: some View {
    VStack(alignment: .leading, spacing: T.gap) {
      Text("What happened to these items?").font(T.title).foregroundStyle(T.p.text)
      ChoiceRow(label: "Pick one", options: [("damaged", "Damaged"), ("destroyed", "Destroyed"), ("missing", "Missing")], selection: $choice)
      Button("Keep") { if let choice { picked(choice) } }.buttonStyle(.sandbag).disabled(choice == nil)
      if choice == nil { Text("Pick one to go on.").font(T.small).foregroundStyle(T.p.secondText) }
    }
    .padding(T.edge)
    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
    .background(T.p.background.ignoresSafeArea())
    .presentationDetents([.medium])
  }
}
