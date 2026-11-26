import HighwaterLogic
import HybridKit
import SwiftUI

extension Item {
  var displayName: String {
    source == "device" || source == "cloud" ? plainAnswer(name) : name
  }
}

extension AppModel {
  /// "$450.00", "No price", or "About $450.00" for an estimate.
  func priceWords(_ i: Item) -> String {
    switch i.priceState {
    case .confirmed: i.unitPriceMinor.map(money) ?? S.t("room.no_price")
    case .estimate: (i.estLowMinor.flatMap { lo in i.estHighMinor.map { S.t("room.about", ["amount": money(Sums.mid(lo, $0))]) } }) ?? S.t("room.no_price")
    case .none: S.t("room.no_price")
    }
  }
}

/// A row of an item: thumbnail or icon tile, name, "x2", price and a chevron, set in the room's grouped list. A
/// proposal the model made is its own dashed card with the price and a source chip under the name.
struct ItemRow: View {
  @Environment(AppModel.self) private var app
  var item: Item

  var body: some View {
    if item.confirmed { confirmed } else { proposal }
  }

  private var tile: some View {
    ZStack {
      RoundedRectangle(cornerRadius: T.radius.field).fill(T.p.raised)
      if let id = item.photoIds.first, let img = app.thumbnail(id) {
        Image(uiImage: img).resizable().scaledToFill().clipShape(RoundedRectangle(cornerRadius: T.radius.field))
      } else {
        SymbolIcon(T.icon.category[item.category] ?? T.icon.fallbackItem).foregroundStyle(T.p.link)
      }
    }
    .frame(width: T.size.itemTile, height: T.size.itemTile)
  }

  private var name: some View {
    HStack(spacing: T.space.snug) {
      Text(item.displayName).font(T.row).foregroundStyle(T.p.text).lineLimit(2).multilineTextAlignment(.leading)
      if item.qty > 1 { Text("x\(item.qty)").font(T.moneySmall).foregroundStyle(T.p.secondText) }
    }
  }

  private var price: some View {
    Text(app.priceWords(item)).font(T.moneyBody).foregroundStyle(item.priceState == .none ? T.p.secondText : T.p.text)
  }

  /// Name at the left and the price at the right; the price drops under the name when the line is too narrow.
  private var confirmed: some View {
    HStack(spacing: T.gap) {
      tile
      ViewThatFits(in: .horizontal) {
        HStack(spacing: T.gap) { name; Spacer(minLength: 0); price.fixedSize() }
        VStack(alignment: .leading, spacing: T.space.hair) { name; price }
          .frame(maxWidth: .infinity, alignment: .leading)
      }
      SymbolIcon(T.icon.chevronRight).foregroundStyle(T.p.secondText)
    }
    .padding(.leading, T.space.cozy + T.space.tight)
    .padding(.trailing, T.space.menu)
    .padding(.vertical, T.space.cozy)
    .frame(minHeight: T.size.cardRowTall)
    .contentShape(Rectangle())
    .accessibilityElement(children: .combine)
  }

  private var proposalPrice: some View {
    Text(app.priceWords(item)).font(T.moneySmall).foregroundStyle(T.p.secondText)
  }

  @ViewBuilder private var proposalChip: some View {
    if let side = AppModel.chip(for: item.source) { SourceChip(side: side) }
  }

  private var proposal: some View {
    HStack(spacing: T.gap) {
      tile
      VStack(alignment: .leading, spacing: T.space.hair) {
        name
        ViewThatFits(in: .horizontal) {
          HStack(spacing: T.space.snug) { proposalPrice; proposalChip }
          VStack(alignment: .leading, spacing: T.space.snug) { proposalPrice; proposalChip }
        }
      }
      Spacer(minLength: 0)
    }
    .padding(T.pad)
    .frame(minHeight: T.size.itemRow)
    .background(RoundedRectangle(cornerRadius: T.radius.card).fill(T.p.surface))
    .overlay(
      RoundedRectangle(cornerRadius: T.radius.card)
        .strokeBorder(T.p.line, style: StrokeStyle(lineWidth: T.stroke.edge, dash: T.stroke.dash))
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

  @ScaledMetric(relativeTo: .caption) private var addColumn: CGFloat = T.size.addColumn
  @Environment(\.dynamicTypeSize) private var typeSize

  /// At the accessibility text sizes the header and tabs are tall, so the add tiles scroll with the list instead of
  /// sitting in a pinned bar.
  private var addScrolls: Bool { typeSize.isAccessibilitySize }

  private var room: Room? { app.room(roomId) }
  private var rows: [Item] { app.items(in: roomId) }

  var body: some View {
    VStack(spacing: T.space.none) {
      header
      if let refusal { ErrorLine(text: refusal).padding(.horizontal, T.edge) }
      ModelBanner(roomId: roomId) { nav.sheet = .line(roomId) }
      if rows.isEmpty { emptyBody } else { list }
      if !addScrolls { addBar }
    }
    .background(T.p.background)
    .toolbar(.hidden, for: .navigationBar)
    .onAppear { app.useRoom(roomId) }
    .alert(S.t("room.rename"), isPresented: $renaming) {
      TextField(S.t("list.room_name"), text: $newName)
      Button(S.t("common.save")) { if let room { app.renameRoom(room, to: newName) } }
      Button(S.t("common.cancel"), role: .cancel) {}
    }
    .alert(S.t("room.delete_item", ["name": confirmDelete?.displayName ?? ""]), isPresented: Binding(get: { confirmDelete != nil }, set: { if !$0 { confirmDelete = nil } })) {
      Button(S.t("common.delete"), role: .destructive) { if let i = confirmDelete { app.deleteItem(i) } }
      Button(S.t("common.cancel"), role: .cancel) {}
    }
    .alert(S.t("room.delete_ask", ["name": room?.name ?? ""]), isPresented: $askDeleteRoom) {
      Button(S.t("common.delete"), role: .destructive) { if let room { refusal = app.deleteRoom(room); if refusal == nil { nav.listPath = [] } } }
      Button(S.t("common.cancel"), role: .cancel) {}
    }
    .sheet(isPresented: $keepingAll) { DamageChoiceSheet { state in run(pendingKeep, .keep(state)); keepingAll = false } }
  }

  /// Row 1: Back in a raised square at the left, the status chips at the right (under Back when they do not fit).
  /// Row 2: the room name as a menu, and the Prices chip when there are prices to check.
  private var header: some View {
    VStack(alignment: .leading, spacing: T.space.none) {
      ViewThatFits(in: .horizontal) {
        HStack(spacing: T.gap) { backButton; Spacer(minLength: 0); chips }
        VStack(alignment: .leading, spacing: T.space.none) { backButton; chips }
        VStack(alignment: .leading, spacing: T.space.none) { backButton; StatusChips.signal(app); StatusChips.sync(app) }
      }
      .frame(maxWidth: .infinity, minHeight: T.size.touch, alignment: .leading)
      .fixedSize(horizontal: false, vertical: true)
      .padding(.top, T.space.snug)
      ViewThatFits(in: .horizontal) {
        HStack(spacing: T.gap) { roomMenu; Spacer(minLength: 0); pricesChip }
        VStack(alignment: .leading, spacing: T.space.none) { roomMenu; pricesChip }
      }
      .frame(maxWidth: .infinity, alignment: .leading)
      .fixedSize(horizontal: false, vertical: true)
      .padding(.top, T.space.hair)
    }
    .padding(.horizontal, T.edge)
    .padding(.bottom, T.space.cozy)
    .modifier(WindowControlClearance())
  }

  private var backButton: some View {
    Button { nav.listPath = [] } label: {
      IconButtonFace(icon: T.icon.back).foregroundStyle(T.p.text)
        .background(RoundedRectangle(cornerRadius: T.radius.card).fill(T.p.raised))
    }
    .buttonStyle(.plain).accessibilityLabel(S.t("common.back"))
  }

  private var chips: some View { HStack(spacing: T.gap) { StatusChips.signal(app); StatusChips.sync(app) } }

  private var roomMenu: some View {
    Menu {
      Button(S.t("room.rename")) { newName = room?.name ?? ""; renaming = true }
      Button(S.t("room.move_up")) { if let room { app.moveRoom(room, by: -1) } }
      Button(S.t("room.move_down")) { if let room { app.moveRoom(room, by: 1) } }
      Button(S.t("common.delete"), role: .destructive) { askDeleteRoom = true }
    } label: {
      HStack(spacing: T.space.tight) {
        Text(room?.name ?? S.t("item.room")).font(T.title).foregroundStyle(T.p.text).lineLimit(2).multilineTextAlignment(.leading)
        SymbolIcon(T.icon.chevronDown).foregroundStyle(T.p.link)
      }
      .frame(minHeight: T.size.touch)
    }
    .accessibilityLabel(S.t("room.menu_label", ["name": room?.name ?? S.t("item.room")]))
  }

  @ViewBuilder private var pricesChip: some View {
    if !app.priceRows(room: roomId).isEmpty {
      Button { nav.sheet = .prices(roomId) } label: { ChipView(text: S.t("room.prices"), kind: .waiting, icon: T.icon.tag) }
        .buttonStyle(.plain).frame(minHeight: T.size.touch)
    }
  }

  private var emptyBody: some View {
    ScrollView {
      VStack(spacing: T.gap) {
        EmptyStateView(picture: { RoomScene() }, line: S.t("room.empty"))
        Text(app.proposalNote ?? "").font(T.small).foregroundStyle(T.p.secondText)
        if addScrolls { addTiles }
      }
      .padding(.horizontal, T.edge)
    }
  }

  /// Proposals first, each its own dashed card, then Keep all and Drop all under them; the kept items follow in one
  /// grouped list with hairlines.
  private var list: some View {
    List {
      let unconfirmed = rows.filter { !$0.confirmed }
      let kept = rows.filter(\.confirmed)
      ForEach(unconfirmed) { item in
        VStack(spacing: T.space.snug) {
          Button { nav.sheet = .item(item.id) } label: { ItemRow(item: item) }.buttonStyle(.plain)
          HStack(spacing: T.gap) {
            Button(S.t("common.keep")) { pendingKeep = [item.id]; keepingAll = true }.buttonStyle(.sandbag)
            Button(S.t("common.drop")) { run([item.id], .drop) }.buttonStyle(.sandbagSecond)
          }
          if let again = retry[item.id] {
            Button(S.t("common.not_saved")) { run([item.id], again) }.buttonStyle(.sandbagDanger).accessibilityIdentifier("row.retry")
          }
        }
        .listRowBackground(Color.clear).listRowSeparator(.hidden)
        .listRowInsets(EdgeInsets(top: T.space.tight, leading: T.edge, bottom: T.space.tight, trailing: T.edge))
        .swipeActions(edge: .trailing) { Button(S.t("common.delete"), role: .destructive) { confirmDelete = item } }
      }
      if unconfirmed.count > 1 {
        HStack(spacing: T.gap) {
          Button { pendingKeep = unconfirmed.map(\.id); keepingAll = true } label: {
            Label { Text(S.t("photo.keep_all")) } icon: { SymbolIcon(T.icon.check) }.labelStyle(.titleAndIcon)
          }.buttonStyle(.sandbag)
          Button { run(unconfirmed.map(\.id), .drop) } label: {
            Label { Text(S.t("photo.drop_all")) } icon: { SymbolIcon(T.icon.close) }.labelStyle(.titleAndIcon)
          }.buttonStyle(.sandbagDanger)
        }
        .listRowBackground(Color.clear).listRowSeparator(.hidden)
        .listRowInsets(EdgeInsets(top: T.space.tight, leading: T.edge, bottom: T.space.tight, trailing: T.edge))
      }
      ForEach(Array(kept.enumerated()), id: \.element.id) { index, item in
        VStack(spacing: T.space.none) {
          Button { nav.sheet = .item(item.id) } label: { ItemRow(item: item) }.buttonStyle(.plain)
          if let again = retry[item.id] {
            Button(S.t("common.not_saved")) { run([item.id], again) }.buttonStyle(.sandbagDanger).accessibilityIdentifier("row.retry")
              .padding(.horizontal, T.space.cozy).padding(.bottom, T.space.cozy)
          }
        }
        .listRowBackground(groupBackground(first: index == 0, last: index == kept.count - 1))
        .listRowSeparator(.hidden)
        .listRowInsets(EdgeInsets(top: T.space.none, leading: T.edge, bottom: T.space.none, trailing: T.edge))
        .swipeActions(edge: .trailing) { Button(S.t("common.delete"), role: .destructive) { confirmDelete = item } }
      }
      if addScrolls {
        addTiles
          .listRowBackground(Color.clear).listRowSeparator(.hidden)
          .listRowInsets(EdgeInsets(top: T.gap, leading: T.edge, bottom: T.gap, trailing: T.edge))
      }
    }
    .listStyle(.plain)
    .listRowSpacing(0)
    .scrollContentBackground(.hidden)
  }

  /// One row's part of the grouped list: the surface colour and a hairline edge, with the corners (18) rounded only
  /// at the top of the first row and the bottom of the last. A hairline divides it from the row above.
  private func groupBackground(first: Bool, last: Bool) -> some View {
    let shape = UnevenRoundedRectangle(topLeadingRadius: first ? T.radius.list : 0, bottomLeadingRadius: last ? T.radius.list : 0,
                                       bottomTrailingRadius: last ? T.radius.list : 0, topTrailingRadius: first ? T.radius.list : 0)
    return shape.fill(T.p.surface)
      .overlay(alignment: .top) { if !first { Rectangle().fill(T.p.hair).frame(height: T.size.hairline) } }
      .overlay { shape.strokeBorder(T.p.hair, lineWidth: T.stroke.hairline) }
      .padding(.horizontal, T.edge)
  }

  private func run(_ ids: [String], _ action: RowAction) {
    let ok = switch action {
    case let .keep(state): app.keep(ids, damage: state)
    case .drop: app.drop(ids)
    }
    for id in ids { retry[id] = ok ? nil : action }
  }

  /// "Photo", "Type", "What else?" and "By hand": icon over label, in one pinned bar. They fold to fewer columns when
  /// the words do not fit; they never shrink below the rules.
  private var addBar: some View { addTiles.pinnedBar() }

  private var addTiles: some View {
    TabGrid(minColumn: min(addColumn, T.size.addColumn * 1.5), rowGap: T.gap, columnGap: T.gap) {
      addButton(S.t("room.photo"), T.icon.camera) { nav.sheet = .photo(roomId) }
      addButton(S.t("room.type"), T.icon.type) { nav.sheet = .line(roomId) }
      addButton(S.t("room.what_else"), T.icon.whatElse) { nav.sheet = .whatElse(roomId) }
      addButton(S.t("room.by_hand"), T.icon.byHand) { nav.sheet = .newItem(roomId) }
    }
  }

  private func addButton(_ title: String, _ icon: String, _ action: @escaping () -> Void) -> some View {
    let shape = RoundedRectangle(cornerRadius: T.radius.card)
    return Button(action: action) {
      VStack(spacing: T.space.hair) {
        SymbolIcon(icon)
        Text(title).font(T.tab(selected: false)).multilineTextAlignment(.center)
      }
      .foregroundStyle(T.p.text)
      .padding(.horizontal, T.space.tight).padding(.vertical, T.space.snug)
      .frame(maxWidth: .infinity, minHeight: T.size.addTile)
      .background {
        ZStack {
          shape.fill(T.p.line)
          shape.fill(T.p.surface)
            .padding(EdgeInsets(top: T.stroke.edge, leading: T.stroke.edge, bottom: T.size.buttonFoot, trailing: T.stroke.edge))
        }
      }
      .contentShape(Rectangle())
    }
    .buttonStyle(.plain)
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
    .modifier(WindowControlClearance(existingTopPadding: T.edge))
    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
    .background(T.p.background.ignoresSafeArea())
    .presentationDetents([.medium])
  }
}
