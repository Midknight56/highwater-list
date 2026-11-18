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
            Text(app.bytesLineText)
              .font(T.moneySmall).foregroundStyle(T.p.secondText).multilineTextAlignment(.leading)
              .frame(maxWidth: .infinity, minHeight: T.size.touch, alignment: .leading)
          }
          .buttonStyle(.plain)
          .accessibilityHint("Opens what was sent")  // words-ok: no key
          if let due = app.nextDue { dueLine(due) }
          if let undo = app.lastMerge, undo.expires > Date() {
            HStack {
              Text("\(S.t("list.merged")) \(undo.deleted.name)").font(T.small).foregroundStyle(T.p.text)
              Spacer()
              Button(S.t("common.undo")) { app.undoMerge() }.buttonStyle(QuietButtonStyle())
            }
          }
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
    let color: Color = tone == .flare ? T.p.error : (tone == .amber ? T.p.waiting : T.p.text)
    return Label {
      Text(d.card.deadlineTask == "proof_of_loss" ? S.t("list.due", ["words": "\(d.due.words.lowercased()) (\(Dates.medium(d.due.due ?? "")))"]) : "\(d.card.title) \(d.due.words.lowercased()) (\(Dates.medium(d.due.due ?? "")))").font(T.smallBold)
    } icon: { Image(systemName: T.icon.calendar) }
      .foregroundStyle(color).frame(maxWidth: .infinity, alignment: .leading)
  }

  private var emptyState: some View {
    EmptyStateView(picture: { RoomScene() }, line: S.t("list.empty"))
  }

  private var rooms: some View {
    VStack(spacing: T.space.cozy) {
      ForEach(app.rooms) { room in
        NavigationLink(value: room.id) {
          HStack(spacing: T.gap) {
            VStack(alignment: .leading, spacing: T.space.hair) {
              Text(room.name).font(T.bodyBold).foregroundStyle(T.p.text)
              let n = app.items(in: room.id).filter(\.confirmed).count
              Text(n == 0 ? S.t("list.nothing_yet") : S.t("list.items", ["n": n])).font(T.small).foregroundStyle(T.p.secondText)
            }
            Spacer()
            Text(app.money(app.roomTotal(room.id))).font(T.moneyRow).foregroundStyle(T.p.text)
            Image(systemName: T.icon.chevronRight).font(T.glyph.disclosure).foregroundStyle(T.p.main)
          }
          .padding(T.gap)
          .frame(minHeight: T.size.listRow)
          .background(RoundedRectangle(cornerRadius: T.radius.card).fill(T.p.surface))
          .overlay(RoundedRectangle(cornerRadius: T.radius.card).stroke(T.p.line))
        }
        .buttonStyle(.plain)
        .accessibilityLabel("\(room.name), \(S.t("list.items", ["n": app.items(in: room.id).filter(\.confirmed).count]))")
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
      HintField(label: S.t("list.room_name"), hint: "Spare room", text: $name, error: name.count > 40 ? "The name is up to 40 letters" : nil)  // words-ok: no key
      ChoiceRow(label: S.t("list.room_kind"), options: app.labels.roomKind.sorted { $0.value < $1.value }.map { ($0.key, $0.value) }, selection: $kind)
      Button(S.t("list.add_room")) {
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
