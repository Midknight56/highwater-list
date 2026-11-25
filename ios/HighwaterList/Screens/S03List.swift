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
            HStack(alignment: .top, spacing: T.pad) {
              SymbolIcon(T.icon.device).foregroundStyle(T.p.secondText)
              Text(app.bytesLineText)
                .font(T.small).foregroundStyle(T.p.secondText).multilineTextAlignment(.leading)
            }
            .frame(maxWidth: .infinity, minHeight: T.size.touch, alignment: .leading)
          }
          .buttonStyle(.plain)
          .accessibilityHint(S.t("list.bytes_hint"))
          if let due = app.nextDue { dueLine(due) }
          MergeUndoLine()
          if t.items == 0 && app.proposals.isEmpty { emptyState } else { rooms }
          if !app.pairs.isEmpty {
            Button { nav.sheet = .doubles } label: { ChipView(text: "\(S.t("list.check_doubles")) (\(app.pairs.count))", kind: .waiting, icon: T.icon.doubles) }
              .buttonStyle(.plain).frame(minHeight: T.size.touch)
          }
          Button(S.t("list.add_items")) { addItems() }.buttonStyle(.sandbag)
          Button(S.t("list.add_room")) { nav.sheet = .addRoom }.buttonStyle(.sandbagSecond)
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
    let (bg, fg): (Color, Color) = tone == .flare ? (T.p.raised, T.p.error) : (tone == .amber ? (T.p.waiting, T.p.waitingText) : (T.p.raised, T.p.text))
    return Label {
      Text(d.card.deadlineTask == "proof_of_loss" ? S.t("list.due", ["words": "\(d.due.words.lowercased()) (\(Dates.medium(d.due.due ?? "")))"]) : "\(d.card.displayTitle) \(d.due.words.lowercased()) (\(Dates.medium(d.due.due ?? "")))").font(T.smallBold)
    } icon: { SymbolIcon(T.icon.calendar) }
      .foregroundStyle(fg)
      .padding(.horizontal, T.space.choice).padding(.vertical, T.space.menu)
      .frame(maxWidth: .infinity, alignment: .leading)
      .background(RoundedRectangle(cornerRadius: T.radius.input).fill(bg))
  }

  private var emptyState: some View {
    EmptyStateView(picture: { RoomScene() }, line: S.t("list.empty"))
  }

  private var rooms: some View {
    ListCard {
      ForEach(app.rooms) { room in
        let n = app.items(in: room.id).filter(\.confirmed).count
        NavigationLink(value: room.id) {
          ListRowLabel(name: room.name, value: app.money(app.roomTotal(room.id)),
                       detail: n == 0 ? S.t("list.nothing_yet") : S.t("list.items", ["n": n]),
                       icon: T.roomIcon[room.kind] ?? T.roomIcon["other"])
        }
        .buttonStyle(.plain)
        .accessibilityLabel("\(room.name), \(S.t("list.items", ["n": n]))")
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
    ScreenFrame(title: S.t("list.add_room"), close: { nav.close() }, closeLabel: S.t("common.cancel")) {
      HintField(label: S.t("list.room_name"), hint: S.t("list.room_hint"), text: $name, error: name.count > 40 ? S.t("common.name_long", ["max": 40]) : nil).pointTarget("room.name")
      ChoiceRow(label: S.t("list.room_kind"), options: app.labels.roomKind.sorted { $0.value < $1.value }.map { ($0.key, $0.value) }, selection: $kind)
      MainButton(title: S.t("list.add_room"), id: "room.add",
                 why: name.trimmingCharacters(in: .whitespaces).isEmpty ? S.t("item.name_error") : (name.count > 40 ? S.t("common.name_long", ["max": 40]) : nil),
                 fix: .point("room.name")) {
        if let room = app.addRoom(name: name, kind: kind ?? "other") {
          nav.close()
          nav.tab = .list
          nav.listPath = [room.id]
        }
      }
    }
  }
}
