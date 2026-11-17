import SwiftUI

/// The top bar: the app mark with the high water line under it, the signal chip and the sync chip. Below 360 points
/// wide the two chips merge into one status button that opens a status sheet (3a).
struct TopBar: View {
  @Environment(AppModel.self) private var app
  var title: String?
  var showStatus: () -> Void
  var openLedger: () -> Void

  var body: some View {
    ViewThatFits(in: .horizontal) {
      bar(wide: true)
      bar(wide: false)
    }
    .padding(.horizontal, T.edge)
    .padding(.vertical, 6)
    .background(T.p.background)
  }

  private func bar(wide: Bool) -> some View {
    HStack(spacing: T.pad) {
      VStack(spacing: 0) {
        AppMark(size: 26)
        Waterline(color: T.p.main, width: 26)
      }
      Text(wide ? (title ?? "Highwater List") : "Highwater").font(T.bodyBold).foregroundStyle(T.p.text).lineLimit(1)
        .accessibilityAddTraits(.isHeader)
      Spacer(minLength: 0)
      if wide {
        ChipView(text: app.signalWords, kind: app.online ? .plain : .waiting, icon: app.online ? "wifi" : "wifi.slash")
        Button(action: openLedger) { ChipView(text: app.syncWords, kind: .plain, icon: "arrow.triangle.2.circlepath") }
          .buttonStyle(.plain).accessibilityLabel("Sync: \(app.syncWords). Opens the ledger.")
      } else {
        Button(action: showStatus) {
          ChipView(text: app.online ? app.syncWords : "0 bars", kind: app.online ? .plain : .waiting, icon: app.online ? "arrow.triangle.2.circlepath" : "wifi.slash")
        }
        .buttonStyle(.plain).accessibilityLabel("Status: \(app.signalWords). \(app.syncWords).")
      }
    }
    .frame(minHeight: 44)
    .fixedSize(horizontal: false, vertical: true)
  }
}

enum MainTab: String, CaseIterable, Identifiable {
  case list = "List", policy = "Policy", send = "Send", more = "More"
  var id: String { rawValue }

  var icon: String {
    switch self {
    case .list: "list.bullet.rectangle"
    case .policy: "doc.text"
    case .send: "paperplane"
    case .more: "ellipsis.circle"
    }
  }
}

/// Four tabs with labels and accessible names. Not shown on capture and edit sheets (those are sheets).
struct BottomBar: View {
  @Binding var tab: MainTab

  var body: some View {
    HStack(spacing: 0) {
      ForEach(MainTab.allCases) { t in
        Button { tab = t } label: {
          VStack(spacing: 2) {
            Image(systemName: t.icon).font(.system(size: 20, weight: tab == t ? .bold : .regular))
            Text(t.rawValue).font(T.smallBold)
            if tab == t { WaveShape().stroke(T.p.main, lineWidth: 2).frame(width: 24, height: 6) } else { Color.clear.frame(width: 24, height: 6) }
          }
          .foregroundStyle(tab == t ? T.p.main : T.p.secondText)
          .frame(maxWidth: .infinity, minHeight: 56)
        }
        .buttonStyle(.plain)
        .accessibilityLabel(t.rawValue)
        .accessibilityAddTraits(tab == t ? .isSelected : [])
      }
    }
    .padding(.horizontal, T.pad)
    .background(T.p.surface.overlay(alignment: .top) { Rectangle().fill(T.p.line).frame(height: 1) }.ignoresSafeArea(edges: .bottom))
  }
}

/// The hero card (S3): the number, what is documented, how many prices are checked. It fills from the bottom to the
/// share of prices checked, with a wavy top edge (the high water line).
struct HeroCard: View {
  var items: Int
  var documented: String
  var checked: Int
  var estimated: String?
  var fill: Double

  var body: some View {
    ZStack(alignment: .bottom) {
      RoundedRectangle(cornerRadius: T.corner).fill(T.p.surface)
      GeometryReader { g in
        let h = g.size.height * CGFloat(fill)
        VStack(spacing: 0) {
          Spacer(minLength: 0)
          WaveShape(filled: true).fill(T.p.heroFill).frame(height: max(0, h) + (fill > 0 ? 6 : 0))
        }
      }
      .clipShape(RoundedRectangle(cornerRadius: T.corner))
      VStack(alignment: .leading, spacing: 4) {
        Text(counted(items, "item")).font(T.hero).foregroundStyle(T.p.text).minimumScaleFactor(0.7).lineLimit(1)
        Text("\(documented) documented").font(T.money(17, .semibold)).foregroundStyle(T.p.text)
        Text("\(checked) of \(items) prices checked").font(T.small).foregroundStyle(T.p.text)
        if let estimated { Text("+ \(estimated) estimated, check me").font(T.small).foregroundStyle(T.p.waiting) }
      }
      .padding(T.gap + 4)
      .frame(maxWidth: .infinity, alignment: .leading)
    }
    .frame(minHeight: 150)
    .overlay(RoundedRectangle(cornerRadius: T.corner).stroke(T.p.line, lineWidth: 1))
    .accessibilityElement(children: .combine)
  }
}
