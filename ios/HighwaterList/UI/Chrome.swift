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
    .modifier(WindowControlClearance())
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
        StatusChips.signal(app)
        Button(action: openLedger) { StatusChips.sync(app) }
          .buttonStyle(.plain).accessibilityLabel(S.t("chip.sync_label", ["status": app.syncWords]))
      } else {
        Button(action: showStatus) {
          if iconOnly {
            SymbolIcon(app.online ? app.syncIcon : T.icon.offline)
              .foregroundStyle(app.online ? T.p.text : T.p.waitingText).frame(width: T.size.touch, height: T.size.touch)
              .background(Capsule().fill(app.online ? T.p.raised : T.p.waiting))
          } else {
            ChipView(text: app.online ? app.syncWords : S.t("chip.offline"), kind: app.online ? .plain : .waiting,
                     icon: app.online ? app.syncIcon : T.icon.offline)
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

/// The tab bar: icon over label, each tab at least 52 high, in columns at least 60 wide (both grow with the text size)
/// with gaps 4 and 12. All tabs sit in one row when they fit and fold to fewer columns when they do not. The active tab
/// has the filled icon, a heavier label and the raised fill.
struct BottomBar: View {
  @Binding var tab: MainTab
  @ScaledMetric(relativeTo: .caption) private var column = T.size.tabColumn
  @ScaledMetric(relativeTo: .caption) private var height = T.size.tab

  var body: some View {
    TabGrid(minColumn: TabGrid.column(column), rowGap: T.space.tight, columnGap: T.gap) {
      ForEach(MainTab.allCases) { t in
        let selected = tab == t
        Button { tab = t } label: {
          VStack(spacing: T.space.hair) {
            SymbolIcon(t.icon, filled: selected)
            Text(t.title).font(T.tab(selected: selected)).multilineTextAlignment(.center).fixedSize()
          }
          .foregroundStyle(selected ? T.p.text : T.p.secondText)
          .padding(T.space.tight)
          .frame(maxWidth: .infinity, minHeight: min(max(height, T.size.tab), T.size.tab * 2))
          .background(RoundedRectangle(cornerRadius: T.radius.tab).fill(selected ? T.p.raised : .clear))
          .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(t.title)
        .accessibilityIdentifier("tab.\(t.rawValue.lowercased())")
        .accessibilityAddTraits(selected ? .isSelected : [])
      }
    }
    .padding(.horizontal, T.edge)
    .padding(.top, T.space.snug)
    .background { T.p.surface.ignoresSafeArea(.container, edges: .bottom) }
    .overlay(alignment: .top) { Rectangle().fill(T.p.hair).frame(height: T.size.hairline).allowsHitTesting(false) }
  }
}

/// `repeat(auto-fit, minmax(minColumn, 1fr))`: as many equal columns as fit at `minColumn` or wider, never more
/// columns than items. Each row is as high as its tallest item, and every item is stretched to that height.
struct TabGrid: Layout {
  var minColumn: CGFloat
  var rowGap: CGFloat
  var columnGap: CGFloat

  /// The design scales to 200% text; past that the column stops growing, so the tabs keep two columns at 320 points.
  @MainActor static func column(_ scaled: CGFloat) -> CGFloat { min(scaled, T.size.tabColumn * 2) }

  static func columns(width: CGFloat, count: Int, minColumn: CGFloat, gap: CGFloat) -> Int {
    guard count > 0, width.isFinite else { return max(count, 1) }
    return max(1, min(count, Int((width + gap) / (minColumn + gap))))
  }

  private func rows(_ width: CGFloat, _ subviews: Subviews) -> (cols: Int, cell: CGFloat, heights: [CGFloat]) {
    let cols = Self.columns(width: width, count: subviews.count, minColumn: minColumn, gap: columnGap)
    let cell = width.isFinite ? (width - columnGap * CGFloat(cols - 1)) / CGFloat(cols) : minColumn
    var heights: [CGFloat] = []
    for start in stride(from: 0, to: subviews.count, by: cols) {
      let row = subviews[start..<min(start + cols, subviews.count)]
      heights.append(row.map { $0.sizeThatFits(ProposedViewSize(width: cell, height: nil)).height }.max() ?? 0)
    }
    return (cols, cell, heights)
  }

  func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
    let width = proposal.width ?? minColumn * CGFloat(subviews.count) + columnGap * CGFloat(max(subviews.count - 1, 0))
    let r = rows(width, subviews)
    return CGSize(width: width, height: r.heights.reduce(0, +) + rowGap * CGFloat(max(r.heights.count - 1, 0)))
  }

  func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
    let r = rows(bounds.width, subviews)
    var y = bounds.minY
    for (index, view) in subviews.enumerated() {
      let row = index / r.cols, col = index % r.cols
      if col == 0 && row > 0 { y += r.heights[row - 1] + rowGap }
      let x = bounds.minX + CGFloat(col) * (r.cell + columnGap)
      view.place(at: CGPoint(x: x, y: y), proposal: ProposedViewSize(width: r.cell, height: r.heights[row]))
    }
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
      RoundedRectangle(cornerRadius: T.radius.hero).fill(T.p.surface)
      GeometryReader { g in
        let h = g.size.height * CGFloat(fill)
        VStack(spacing: T.space.none) {
          Spacer(minLength: 0)
          WaveShape(filled: true).fill(T.p.heroFill).frame(height: max(0, h) + (fill > 0 ? T.size.heroWaveExtra : 0))
        }
      }
      .clipShape(RoundedRectangle(cornerRadius: T.radius.hero))
      VStack(alignment: .leading, spacing: T.space.tight) {
        Text(S.t("list.items", ["n": items])).font(T.hero).foregroundStyle(T.p.text).minimumScaleFactor(0.7).lineLimit(1)
        Text(S.t("list.documented", ["amount": documented])).font(T.moneyBody).foregroundStyle(T.p.text)
        Text(S.t("list.checked", ["a": checked, "b": items])).font(T.small).foregroundStyle(T.p.text)
        if let estimated {
          Label { Text(S.t("list.estimated", ["amount": estimated])).font(T.small) } icon: { SymbolIcon(T.icon.estimated, scale: T.iconSize.chip) }
            .foregroundStyle(T.p.waitWords)
        }
      }
      .padding(T.space.hero)
      .frame(maxWidth: .infinity, alignment: .leading)
    }
    .frame(minHeight: T.size.heroMin)
    .overlay(RoundedRectangle(cornerRadius: T.radius.hero).strokeBorder(T.p.hair, lineWidth: T.stroke.hairline))
    .accessibilityElement(children: .combine)
  }
}

/// The two status chips (signal, sync) with an icon and a word each. The top bar makes sync a button to the ledger; a
/// form screen shows both as words only, so a tap cannot leave a half filled form.
enum StatusChips {
  static func signal(_ app: AppModel) -> some View {
    ChipView(text: app.signalWords, kind: app.online ? .plain : .waiting, icon: app.online ? T.icon.online : T.icon.offline)
      .fixedSize()
  }

  static func sync(_ app: AppModel) -> some View {
    ChipView(text: app.syncWords, kind: .plain, icon: app.syncIcon).fixedSize()
  }
}

/// Row 1's leave control on a screen: the word and its icon (Back an arrow, Done a check, Cancel and Close a cross).
struct HeaderLead {
  var label: String
  var action: () -> Void

  var icon: String {
    switch label {
    case S.t("common.done"): T.icon.check
    case S.t("common.back"): T.icon.back
    default: T.icon.close
    }
  }
}

/// The two row header of a screen: row 1 holds the leave control at the left and the status chips at the right (the
/// chips wrap under the control when there is no space); row 2 is the large title.
struct Header: View {
  var title: String
  var lead: HeaderLead?
  @Environment(AppModel.self) private var app: AppModel?

  var body: some View {
    VStack(alignment: .leading, spacing: T.space.none) {
      ViewThatFits(in: .horizontal) {
        HStack(spacing: T.gap) { leadButton; Spacer(minLength: 0); chips }
        VStack(alignment: .leading, spacing: T.space.none) { leadButton; chips }
        VStack(alignment: .leading, spacing: T.space.none) {
          leadButton
          if let app { StatusChips.signal(app); StatusChips.sync(app) }
        }
      }
      .frame(maxWidth: .infinity, minHeight: T.size.touch, alignment: .leading)
      .fixedSize(horizontal: false, vertical: true)
      .padding(.top, T.space.snug)
      Text(title).font(T.title).foregroundStyle(T.p.text).accessibilityAddTraits(.isHeader)
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.top, T.space.hair)
      Color.clear.frame(height: T.gap)
    }
    .padding(.horizontal, T.edge)
    .modifier(WindowControlClearance())
  }

  @ViewBuilder private var leadButton: some View {
    if let lead {
      Button(action: lead.action) {
        HStack(spacing: T.space.tight) {
          SymbolIcon(lead.icon)
          Text(lead.label).font(T.button)
        }
        .foregroundStyle(T.p.link)
        .frame(minHeight: T.size.touch)
        .contentShape(Rectangle())
      }
      .buttonStyle(.plain)
    }
  }

  @ViewBuilder private var chips: some View {
    if let app { HStack(spacing: T.gap) { StatusChips.signal(app); StatusChips.sync(app) } }
  }
}

/// Reserve space above the header when the system extends the leading corner for window controls.
/// An iPhone app in an iPad window reports the phone idiom, so the uneven top corners identify the controls.
struct WindowControlClearance: ViewModifier {
  var existingTopPadding: CGFloat = T.space.snug
  @State private var topInset: CGFloat = 0
  private static let mayMove = !ProcessInfo.processInfo.isiOSAppOnMac

  func body(content: Content) -> some View {
    if Self.mayMove { cleared(content) } else { content }
  }

  private func cleared(_ content: Content) -> some View {
    // Back fills the 44 pt touch row here, so its tap area starts at the row's top: no allowance below the corner
    // region (the kit's 8 pt left that tap area 2 pt inside the window controls on an iPad Pro 12.9).
    let cornerBottomAllowance: CGFloat = 0
    return content
      .padding(.top, topInset)
      .onGeometryChange(for: CGFloat.self) { [existingTopPadding] geometry in
        let corners = geometry.containerCornerInsets
        // The controls extend the leading corner beyond the opposite corner's radius.
        guard corners.topLeading.width > corners.topTrailing.width else { return 0 }
        // The outer origin already includes the safe area.
        let rowTop = geometry.frame(in: .global).minY + existingTopPadding
        return max(0, corners.topLeading.height - cornerBottomAllowance - rowTop)
      } action: { topInset = $0 }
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
    case .missing, .checking, .checkFailed:
      CardBox(raised: true) {
        VStack(alignment: .leading, spacing: T.pad) {
          Text(S.t("gate.missing")).font(T.bodyBold).foregroundStyle(T.p.text)
          Text(ModelGate.defaultSentence(app.gateState)).font(T.small).foregroundStyle(T.p.secondText)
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
