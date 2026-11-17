import SwiftUI

/// The top bar: the app mark with the high water line under it, the signal chip and the sync chip. Below 360 points
/// wide the two chips merge into one status button that opens a status sheet.
struct TopBar: View {
  @Environment(AppModel.self) private var app
  var title: String?
  var showStatus: () -> Void
  var openLedger: () -> Void

  var body: some View {
    ViewThatFits(in: .horizontal) {
      bar(wide: true)
      bar(wide: false)
      bar(wide: false, iconOnly: true)
      bar(wide: false, iconOnly: true, short: true)
    }
    .padding(.horizontal, T.edge)
    .padding(.vertical, 6)
    .background(T.p.background)
  }

  /// The full app name stays while it fits; "Highwater" is the last step, at the narrowest width with large text.
  private func bar(wide: Bool, iconOnly: Bool = false, short: Bool = false) -> some View {
    HStack(spacing: T.pad) {
      VStack(spacing: 0) {
        AppMark(size: 26)
        Waterline(color: T.p.main, width: 26)
      }
      Text(short ? "Highwater" : (title ?? "Highwater List")).font(T.bodyBold).foregroundStyle(T.p.text).lineLimit(1)
        .accessibilityAddTraits(.isHeader)
      Spacer(minLength: 0)
      if wide {
        ChipView(text: app.signalWords, kind: app.online ? .plain : .waiting, icon: app.online ? "wifi" : "wifi.slash")
        Button(action: openLedger) { ChipView(text: app.syncWords, kind: .plain, icon: "arrow.triangle.2.circlepath") }
          .buttonStyle(.plain).accessibilityLabel("Sync: \(app.syncWords). Opens the ledger.")
      } else {
        Button(action: showStatus) {
          if iconOnly {
            Image(systemName: app.online ? "arrow.triangle.2.circlepath" : "wifi.slash").font(.system(size: 16, weight: .bold))
              .foregroundStyle(app.online ? T.p.text : T.p.waitingText).frame(width: 44, height: 44)
              .background(Capsule().fill(app.online ? T.p.raised : T.p.waiting))
          } else {
            ChipView(text: app.online ? app.syncWords : "0 bars", kind: app.online ? .plain : .waiting, icon: app.online ? "arrow.triangle.2.circlepath" : "wifi.slash")
          }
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

/// The model states of 3a on a capture surface. "Model downloading": a slim bar under the top bar, capture stays
/// usable by hand. "Model missing": a card with the reason and the two ways on, "Type it in" and, when online and
/// allowed, "Use the cloud".
struct ModelBanner: View {
  @Environment(AppModel.self) private var app
  @Environment(Nav.self) private var nav
  var roomId: String?
  var openType: (() -> Void)?

  var body: some View {
    switch app.gateState {
    case .ready: EmptyView()
    case .missing(.modelDownloading):
      HStack(spacing: T.pad) {
        ReadingMark(word: app.modelDownloadPercent.map { "Getting the on device model \($0)%" } ?? "Getting the on device model")
        Spacer(minLength: 0)
      }
      .padding(.horizontal, T.gap).frame(minHeight: 44)
      .background(RoundedRectangle(cornerRadius: T.corner).fill(T.p.surface))
      .padding(.horizontal, T.edge)
    case let .missing(reason):
      CardBox(raised: true) {
        VStack(alignment: .leading, spacing: T.pad) {
          Text("No on device model here.").font(T.bodyBold).foregroundStyle(T.p.text)
          Text(ModelGate.defaultSentence(.missing(reason))).font(T.small).foregroundStyle(T.p.secondOnRaised)
          HStack(spacing: T.gap) {
            if let openType { Button("Type it in", action: openType).buttonStyle(.sandbag) }
            if app.online, app.cloudBlock(text: "") == nil { Button("Use the cloud") { nav.sheet = .preview }.buttonStyle(.sandbagSecond) }
          }
        }
      }
      .padding(.horizontal, T.edge)
    }
  }
}

import HybridKit
