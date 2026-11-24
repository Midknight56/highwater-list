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
    .padding(.vertical, T.space.snug)
    .background(T.p.background)
  }

  /// The full app name stays while it fits; "Highwater" is the last step, at the narrowest width with large text.
  private func bar(wide: Bool, iconOnly: Bool = false, short: Bool = false) -> some View {
    HStack(spacing: T.pad) {
      VStack(spacing: T.space.none) {
        AppMark(size: T.size.markBar)
        Waterline(color: T.p.main, width: T.size.markBar)
      }
      Text(short ? AppInfo.shortName : (title ?? AppInfo.name)).font(T.bodyBold).foregroundStyle(T.p.text).lineLimit(1)
        .accessibilityAddTraits(.isHeader)
      Spacer(minLength: 0)
      if wide {
        ChipView(text: app.signalWords, kind: app.online ? .plain : .waiting, icon: app.online ? "wifi" : "wifi.slash")
        Button(action: openLedger) { ChipView(text: app.syncWords, kind: .plain, icon: T.icon.sync) }
          .buttonStyle(.plain).accessibilityLabel(S.t("chip.sync_label", ["status": app.syncWords]))
      } else {
        Button(action: showStatus) {
          if iconOnly {
            Image(systemName: app.online ? T.icon.sync : T.icon.offline).font(T.glyph.sync)
              .foregroundStyle(app.online ? T.p.text : T.p.waitingText).frame(width: T.size.touch, height: T.size.touch)
              .background(Capsule().fill(app.online ? T.p.raised : T.p.waiting))
          } else {
            ChipView(text: app.online ? app.syncWords : S.t("chip.offline"), kind: app.online ? .plain : .waiting, icon: app.online ? "arrow.triangle.2.circlepath" : "wifi.slash")
          }
        }
        .buttonStyle(.plain).accessibilityLabel("\(S.t("chip.status")): \(app.signalWords). \(app.syncWords).")
      }
    }
    .frame(minHeight: T.size.touch)
    .fixedSize(horizontal: false, vertical: true)
  }
}

enum MainTab: String, CaseIterable, Identifiable {
  case list = "List", policy = "Policy", send = "Send", more = "More"
  var id: String { rawValue }

  var title: String { S.t("tab.\(rawValue.lowercased())") }

  var icon: String {
    switch self {
    case .list: T.icon.tabList
    case .policy: T.icon.tabPolicy
    case .send: T.icon.tabSend
    case .more: T.icon.tabMore
    }
  }
}

/// Four tabs with labels and accessible names. Not shown on capture and edit sheets (those are sheets).
struct BottomBar: View {
  @Binding var tab: MainTab

  var body: some View {
    HStack(spacing: T.space.none) {
      ForEach(MainTab.allCases) { t in
        Button { tab = t } label: {
          VStack(spacing: T.space.hair) {
            Image(systemName: t.icon).font(T.glyph.tab(selected: tab == t))
            Text(t.title).font(T.smallBold).dynamicTypeSize(...DynamicTypeSize.xxxLarge)
            if tab == t { WaveShape().stroke(T.p.main, lineWidth: T.stroke.edge).frame(width: T.size.tabWaveWidth, height: T.size.tabWaveHeight) } else { Color.clear.frame(width: T.size.tabWaveWidth, height: T.size.tabWaveHeight) }
          }
          .foregroundStyle(tab == t ? T.p.main : T.p.secondText)
          .frame(maxWidth: .infinity, minHeight: T.size.listRow)
        }
        .buttonStyle(.plain)
        .accessibilityLabel(t.title)
        .accessibilityShowsLargeContentViewer()
        .accessibilityAddTraits(tab == t ? .isSelected : [])
      }
    }
    .padding(.horizontal, T.pad)
    .background(T.p.surface.overlay(alignment: .top) { Rectangle().fill(T.p.line).frame(height: T.size.hairline) }.ignoresSafeArea(edges: .bottom))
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
      RoundedRectangle(cornerRadius: T.radius.card).fill(T.p.surface)
      GeometryReader { g in
        let h = g.size.height * CGFloat(fill)
        VStack(spacing: T.space.none) {
          Spacer(minLength: 0)
          WaveShape(filled: true).fill(T.p.heroFill).frame(height: max(0, h) + (fill > 0 ? T.size.heroWaveExtra : 0))
        }
      }
      .clipShape(RoundedRectangle(cornerRadius: T.radius.card))
      VStack(alignment: .leading, spacing: T.space.tight) {
        Text(S.t("list.items", ["n": items])).font(T.hero).foregroundStyle(T.p.text).minimumScaleFactor(0.7).lineLimit(1)
        Text(S.t("list.documented", ["amount": documented])).font(T.moneyBody).foregroundStyle(T.p.text)
        Text(S.t("list.checked", ["a": checked, "b": items])).font(T.small).foregroundStyle(T.p.text)
        if let estimated { Text(S.t("list.estimated", ["amount": estimated])).font(T.small).foregroundStyle(T.p.waiting) }
      }
      .padding(T.space.hero)
      .frame(maxWidth: .infinity, alignment: .leading)
    }
    .frame(minHeight: T.size.heroMin)
    .overlay(RoundedRectangle(cornerRadius: T.radius.card).stroke(T.p.line, lineWidth: T.stroke.hairline))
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
        ReadingMark(word: app.modelDownloadPercent.map { S.t("gate.bar", ["pct": $0]) } ?? S.t("gate.bar_start"))
        Spacer(minLength: 0)
      }
      .padding(.horizontal, T.gap).frame(minHeight: T.size.touch)
      .background(RoundedRectangle(cornerRadius: T.radius.card).fill(T.p.surface))
      .padding(.horizontal, T.edge)
    case let .missing(reason):
      CardBox(raised: true) {
        VStack(alignment: .leading, spacing: T.pad) {
          Text(S.t("gate.missing")).font(T.bodyBold).foregroundStyle(T.p.text)
          Text(ModelGate.defaultSentence(.missing(reason))).font(T.small).foregroundStyle(T.p.secondText)
          HStack(spacing: T.gap) {
            if let openType { Button(S.t("gate.type_it"), action: openType).buttonStyle(.sandbag) }
            if app.online, app.cloudBlock(text: "") == nil { Button(S.t("gate.use_cloud")) { nav.sheet = .preview }.buttonStyle(.sandbagSecond) }
          }
        }
      }
      .padding(.horizontal, T.edge)
    }
  }
}

import HybridKit
