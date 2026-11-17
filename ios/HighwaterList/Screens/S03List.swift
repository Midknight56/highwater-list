import HighwaterLogic
import SwiftUI

/// S3 List (home): the number, the rooms, one tap to add.
struct ListScreen: View {
  @Environment(AppModel.self) private var app
  @Environment(Nav.self) private var nav

  var body: some View {
    @Bindable var nav = nav
    NavigationStack(path: $nav.listPath) {
      ScrollView {
        VStack(alignment: .leading, spacing: T.gap) {
          let t = app.totals
          HeroCard(items: t.items, documented: app.money(t.documented), checked: t.checked,
                   estimated: t.estimates > 0 ? app.money(t.estimated) : nil, fill: t.fill)
          Button { nav.sheet = .preview } label: {
            Text("\(app.bytesSentText) sent. \(app.bytesKeptText) of photos never sent.")
              .font(T.money(14)).foregroundStyle(T.p.secondText).multilineTextAlignment(.leading)
              .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
          }
          .buttonStyle(.plain)
          .accessibilityHint("Opens what was sent")
          if let due = app.nextDue { dueLine(due) }
          if let undo = app.lastMerge, undo.expires > Date() {
            HStack {
              Text("Merged \(undo.deleted.name).").font(T.small).foregroundStyle(T.p.text)
              Spacer()
              Button("Undo") { app.undoMerge() }.buttonStyle(QuietButtonStyle())
            }
          }
          if t.items == 0 && app.proposals.isEmpty { emptyState } else { rooms }
          if !app.pairs.isEmpty {
            Button { nav.sheet = .doubles } label: { ChipView(text: "Check doubles (\(app.pairs.count))", kind: .waiting, icon: "square.on.square") }
              .buttonStyle(.plain).frame(minHeight: 44)
          }
          Button("Add items") { addItems() }.buttonStyle(.sandbag)
          Button("Add room") { nav.sheet = .addRoom }.buttonStyle(.sandbagSecond)
        }
        .padding(.horizontal, T.edge)
        .padding(.bottom, T.edge)
      }
      .background(T.p.background)
      .toolbar(.hidden, for: .navigationBar)
      .navigationDestination(for: String.self) { id in RoomScreen(roomId: id) }
    }
  }

  private func dueLine(_ d: AppModel.DueLine) -> some View {
    let tone = DueDates.tone(d.due.left ?? 99)
    let color: Color = tone == .flare ? T.p.error : (tone == .amber ? T.p.waiting : T.p.text)
    return Label {
      Text("\(d.card.title) \(d.due.words.lowercased()) (\(Dates.medium(d.due.due ?? "")))").font(T.smallBold)
    } icon: { Image(systemName: "calendar.badge.clock") }
      .foregroundStyle(color).frame(maxWidth: .infinity, alignment: .leading)
  }

  private var emptyState: some View {
    EmptyStateView(picture: { RoomScene() }, line: "Pick a room and take a photo.")
  }

  private var rooms: some View {
    VStack(spacing: 8) {
      ForEach(app.rooms) { room in
        NavigationLink(value: room.id) {
          HStack(spacing: T.gap) {
            VStack(alignment: .leading, spacing: 2) {
              Text(room.name).font(T.bodyBold).foregroundStyle(T.p.text)
              let n = app.items(in: room.id).filter(\.confirmed).count
              Text(n == 0 ? "Nothing yet" : counted(n, "item")).font(T.small).foregroundStyle(T.p.secondText)
            }
            Spacer()
            Text(app.money(app.roomTotal(room.id))).font(T.money(15)).foregroundStyle(T.p.text)
            Image(systemName: "chevron.right").font(.system(size: 13, weight: .bold)).foregroundStyle(T.p.main)
          }
          .padding(T.gap)
          .frame(minHeight: 56)
          .background(RoundedRectangle(cornerRadius: T.corner).fill(T.p.surface))
          .overlay(RoundedRectangle(cornerRadius: T.corner).stroke(T.p.line))
        }
        .buttonStyle(.plain)
        .accessibilityLabel("\(room.name), \(app.items(in: room.id).filter(\.confirmed).count) items")
      }
    }
  }

  private func addItems() {
    guard let room = app.lastRoom() else { nav.sheet = .addRoom; return }
    nav.listPath = [room.id]
  }
}

/// Sheet: a name box and a kind picker, then S4.
struct AddRoomSheet: View {
  @Environment(AppModel.self) private var app
  @Environment(Nav.self) private var nav
  @State private var name = ""
  @State private var kind: String? = "other"

  var body: some View {
    ScreenFrame(title: "Add room", close: { nav.close() }, closeLabel: "Cancel") {
      HintField(label: "Room name", hint: "Spare room", text: $name, error: name.count > 40 ? "The name is up to 40 letters" : nil)
      ChoiceRow(label: "Kind", options: app.labels.roomKind.sorted { $0.value < $1.value }.map { ($0.key, $0.value) }, selection: $kind)
      Button("Add room") {
        if let room = app.addRoom(name: name, kind: kind ?? "other") {
          nav.close()
          nav.tab = .list
          nav.listPath = [room.id]
        }
      }
      .buttonStyle(.sandbag)
      .disabled(name.trimmingCharacters(in: .whitespaces).isEmpty || name.count > 40)
    }
  }
}
