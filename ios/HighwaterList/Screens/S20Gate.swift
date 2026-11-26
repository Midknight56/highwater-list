import HybridKit
import SwiftUI

/// S20 On device model: say plainly whether this device has a model, and get it if it can. "Try it" runs a full sentence
/// through the router as ONLY_ON_DEVICE and never falls back to the cloud. "Try cloud" goes through S21 first.
struct GateScreen: View {
  @Environment(AppModel.self) private var app
  @Environment(Nav.self) private var nav
  @State private var result: String?
  @State private var ms: Int?
  @State private var model: String?
  @State private var side: SourceChip.Side?
  @State private var credentialWait = CredentialWaitStatus()
  @State private var busy = false
  @State private var request: AppModel.SendRequest?
  @State private var error: String?
  /// Check again was pressed and there is still no model: the line under the button says so, and VoiceOver reads it.
  @State private var stillNone = false
  @Environment(\.openURL) private var openURL

  var body: some View {
    ScreenFrame(title: S.t("more.model"), close: { nav.close() }, closeLabel: S.t("common.back")) {
      CardBox {
        VStack(alignment: .leading, spacing: T.pad) {
          HStack {
            SymbolIcon(app.gateState == .ready ? T.icon.ready : T.icon.notReady).font(T.glyph.status).foregroundStyle(app.gateState == .ready ? T.p.deviceChip : T.p.waiting)
            Text(ModelGate.defaultSentence(app.gateState)).font(T.bodyBold).foregroundStyle(T.p.text)
          }
          if let p = app.modelDownloadPercent { Text(S.t("gate.bar", ["pct": p])).font(T.moneySmall).foregroundStyle(T.p.waitWords) }
        }
      }
      if ModelGate.canOpenSettings(app.gateState) {
        Button("Open Settings") { if let u = URL(string: "App-prefs:") ?? URL(string: UIApplication.openSettingsURLString) { openURL(u) } }.buttonStyle(.sandbag)  // words-ok: no key
      }
      Button(S.t("gate.check")) {
        stillNone = false
        Task {
          await app.refreshGate()
          stillNone = app.gateState != .ready
          if stillNone { UIAccessibility.post(notification: .announcement, argument: S.t("gate.still_none")) }
        }
      }.buttonStyle(.sandbagSecond)
      if stillNone && app.gateState != .ready {
        Text(S.t("gate.still_none")).font(T.small).foregroundStyle(T.p.secondText).accessibilityIdentifier("gate.still_none")
      }
      SectionTitle(S.t("gate.try"))
      MainButton(title: S.t("gate.try"), id: "gate.try", why: app.gateState == .ready ? nil : ModelGate.defaultSentence(app.gateState),
                 busy: busy ? credentialWait.words ?? S.t("common.reading") : nil) { tryIt(cloud: false) }
      MainButton(title: S.t("gate.try_cloud"), id: "gate.try_cloud", why: cloudWhy, fix: cloudFix, held: busy, kind: .second) {
        request = app.sendRequest(feature: "F8_price", text: S.t("gate.test_prompt"))
      }
      ReadModelCard(model: app.gateState, cloudCanRead: cloudWhy == nil) {
        if let room = app.rooms.first { nav.sheet = .newItem(room.id) }
        else { nav.close(); nav.tab = .list }
      }
      if let error { ErrorLine(text: error) }
      if let result {
        CardBox(raised: true) {
          VStack(alignment: .leading, spacing: T.pad) {
            HStack {
              if let side { SourceChip(side: side) }
              if let ms { Text("\(ms) ms").font(T.moneyNote).foregroundStyle(T.p.secondText) }
              if let model { Text(model).font(T.moneyNote).foregroundStyle(T.p.secondText).accessibilityIdentifier("gate.result_model") }
            }
            Text(plainAnswer(result)).font(T.body).foregroundStyle(T.p.text).accessibilityIdentifier("gate.result")
          }
        }
      }
    }
    .task { await app.refreshGate(); app.log("model_state", ["platform": .word("ios"), "state": .word(app.gateState == .ready ? "available" : "unavailable")]) }
    .sheet(item: $request) { req in
      SendSheet(request: req, onSend: { request = nil; app.recordSend(req); tryIt(cloud: true) }, onNotNow: { request = nil }).environment(app)
    }
  }

  /// Why Try cloud is greyed: the first failed cloud check, or no signal.
  private var cloudWhy: String? { app.cloudClosedWords() ?? (app.online ? nil : AppModel.CloudBlock.offline.words) }

  /// A missing answer or a switch that is off is fixed in More; the rest cannot be fixed here.
  private var cloudFix: Fix? {
    switch app.cloudBlock(text: "") {
    case .helpOff?, .needsAge?, .needsCountry?: .open { nav.close(); nav.tab = .more }
    default: nil
    }
  }

  private func tryIt(cloud: Bool) {
    busy = true
    error = nil
    let status = CredentialWaitStatus()
    credentialWait = status
    Task {
      let r = await status.run { cloud ? await app.ai.tryCloud() : await app.ai.tryDevice() }
      busy = false
      switch r {
      case let .success(v): result = v.text; ms = v.ms; side = AppModel.side(v.source, reported: v.reported); model = v.model
      case let .failure(f): error = f.isWaitingForCloud ? app.waitingWords(feature: "F8_price") : AppModel.tryFailureWords(f, cloud: cloud)
      }
      await app.refreshLedger()
    }
  }
}
