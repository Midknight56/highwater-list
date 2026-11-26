import HighwaterLogic
import SwiftUI

/// S10 Prices: a replacement price on every row, fast. Suggestions land as estimates with the chip and never count
/// as documented until the person types a price or taps "I checked this price".
struct PricesScreen: View {
  @Environment(AppModel.self) private var app
  @Environment(Nav.self) private var nav
  let roomId: String?
  @State private var texts: [String: String] = [:]
  @State private var credentialWait = CredentialWaitStatus()
  @State private var busy = false
  @State private var message: String?
  @State private var wait: String?
  @State private var side: SourceChip.Side?
  @State private var request: AppModel.SendRequest?
  @State private var queued: [String] = []
  @AppStorage("highwater.priceHelpSeen") private var helpSeen = false

  private var rows: [Item] { app.confirmedItems.filter { ($0.priceState != .confirmed || !$0.priceChecked) && (roomId == nil || $0.roomId == roomId) } }

  var body: some View {
    ScreenFrame(title: S.t("prices.title"), close: { nav.close() }, closeLabel: S.t("common.done")) {
      if rows.isEmpty {
        EmptyStateView(picture: { RoomScene() }, line: S.t("prices.empty"), button: S.t("common.done")) { nav.close() }
      } else {
        if !helpSeen { Text(S.t("prices.help")).font(T.small).foregroundStyle(T.p.secondText).onAppear { helpSeen = true } }
        if let wait { WaitCard(title: wait) }
        if let message { Text(message).font(T.small).foregroundStyle(T.p.text) }
        let needing = rows.filter { $0.priceState == .none }
        MainButton(title: app.online || app.ai.gate.isReady ? S.t("prices.suggest") : S.t("prices.when_connected"), id: "prices.suggest",
                   why: needing.isEmpty ? "Every row has a price. Check each one." : nil,  // words-ok: no key
                   fix: rows.first.map { .point("prices.row.\($0.id)") }, busy: busy ? credentialWait.words ?? S.t("common.reading") : nil, icon: T.icon.cloud) { suggest(needing.map(\.id), grant: false) }
        ForEach(rows) { item in row(item).pointTarget("prices.row.\(item.id)") }
      }
    }
    .sheet(item: $request) { req in
      SendSheet(request: req, onSend: { request = nil; send(req) }, onNotNow: { request = nil }).environment(app)
    }
  }

  private func rowName(_ item: Item) -> some View {
    HStack(spacing: T.space.snug) {
      Text(item.displayName).font(T.row).foregroundStyle(T.p.text).multilineTextAlignment(.leading)
      if item.qty > 1 { Text("x\(item.qty)").font(T.moneySmall).foregroundStyle(T.p.secondText) }
    }
  }

  @ViewBuilder private func rowChip(_ item: Item) -> some View {
    if item.priceState == .estimate { SourceChip(side: item.priceOrigin == "cloud_estimate" ? .cloud : .device) }
  }

  private func row(_ item: Item) -> some View {
    CardBox {
      VStack(alignment: .leading, spacing: T.pad) {
        ViewThatFits(in: .horizontal) {
          HStack { rowName(item); Spacer(); rowChip(item) }
          VStack(alignment: .leading, spacing: T.space.snug) { rowName(item); rowChip(item) }
        }
        if item.priceState == .estimate, let lo = item.estLowMinor, let hi = item.estHighMinor {
          Text(S.t("item.suggested", ["low": app.money(lo), "high": app.money(hi)])).font(T.small).foregroundStyle(T.p.waitWords)
        } else if item.priceState == .confirmed, !item.priceChecked {
          Text("\(app.priceWords(item)). \(S.t("item.accepted"))").font(T.small).foregroundStyle(T.p.waitWords)
        }
        HStack(spacing: T.gap) {
          FieldBox(label: S.t("item.price")) {
            TextField("", text: Binding(get: { texts[item.id] ?? "" }, set: { texts[item.id] = $0 }), prompt: Text("0.00").foregroundStyle(T.p.secondText))
              .keyboardType(.decimalPad).onSubmit { commit(item) }
          }
          Button("Set") { commit(item) }.buttonStyle(.sandbagSecond).frame(width: T.size.setButton)
        }
        if let e = rowError(item) { ErrorLine(text: e) }
        if item.priceState == .confirmed, !item.priceChecked {
          Button { app.commit([("item", item.id, app.markChecked(item))]) } label: {
            Label { Text(S.t("item.i_checked")) } icon: { SymbolIcon(T.icon.check) }.labelStyle(.titleAndIcon)
          }.buttonStyle(.sandbag)
        }
      }
    }
  }

  @State private var rowErrors: [String: String] = [:]
  private func rowError(_ i: Item) -> String? { rowErrors[i.id] }

  private func commit(_ item: Item) {
    let t = texts[item.id] ?? ""
    guard !t.trimmingCharacters(in: .whitespaces).isEmpty else { return }
    switch Money.parse(t, places: app.places) {
    case let .success(m):
      app.commit([("item", item.id, app.setTypedPrice(item, minor: m))])
      texts[item.id] = nil
      rowErrors[item.id] = nil
    case .failure: rowErrors[item.id] = S.t("item.price_error")
    }
  }

  private func suggest(_ ids: [String], grant: Bool) {
    busy = true
    message = nil
    wait = nil
    let status = CredentialWaitStatus()
    credentialWait = status
    Task {
      let r = await status.run { await app.suggestPrices(itemIds: ids, grantSend: grant) }
      busy = false
      switch r {
      case let .applied(kept, none, changed, s):
        side = s
        message = Self.appliedWords(kept: kept, noPrice: none, changed: changed)
      case let .needsSend(req): queued = ids; request = req
      case let .waiting(w): wait = w
      case .queued: message = S.t("wait.signal")
      case let .message(m): message = m
      }
    }
  }

  static func appliedWords(kept: Int, noPrice: Int, changed: Int) -> String {
    if changed > 0 { return S.t("prices.changed") }
    return noPrice > 0 ? S.t("prices.applied_none", ["n": kept, "m": noPrice]) : S.t("prices.applied", ["n": kept])
  }

  /// After the S21 yes: ask now when online, else make a job that runs when signal returns.
  private func send(_ req: AppModel.SendRequest) {
    if app.online || app.ai.gate.isReady {
      app.recordSend(req)
      suggest(queued, grant: true)
    } else {
      busy = true
      Task { await app.queuePrices(itemIds: queued, request: req); busy = false; message = S.t("wait.signal") }
    }
  }
}
