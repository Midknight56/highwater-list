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
  @State private var busy = false
  @State private var request: AppModel.SendRequest?
  @State private var error: String?
  @Environment(\.openURL) private var openURL

  var body: some View {
    ScreenFrame(title: S.t("more.model"), close: { nav.close() }, closeLabel: S.t("common.back")) {
      CardBox {
        VStack(alignment: .leading, spacing: T.pad) {
          HStack {
            Image(systemName: app.gateState == .ready ? T.icon.ready : T.icon.notReady).font(T.glyph.status).foregroundStyle(app.gateState == .ready ? T.p.deviceChip : T.p.waiting)
            Text(ModelGate.defaultSentence(app.gateState)).font(T.bodyBold).foregroundStyle(T.p.text)
          }
          if let p = app.modelDownloadPercent { Text(S.t("gate.bar", ["pct": p])).font(T.moneySmall).foregroundStyle(T.p.waiting) }
        }
      }
      if ModelGate.canOpenSettings(app.gateState) {
        Button("Open Settings") { if let u = URL(string: "App-prefs:") ?? URL(string: UIApplication.openSettingsURLString) { openURL(u) } }.buttonStyle(.sandbag)  // words-ok: no key
      }
      Button("Check again") { app.refreshGate() }.buttonStyle(.sandbagSecond)  // words-ok: no key
      SectionTitle(S.t("gate.try"))
      if busy { ReadingMark() }
      Button(S.t("gate.try")) { tryIt(cloud: false) }.buttonStyle(.sandbag).disabled(busy || app.gateState != .ready)
      Button(S.t("gate.try_cloud")) { request = app.sendRequest(feature: "F8_price", text: S.t("gate.test_prompt")) }
        .accessibilityIdentifier("gate.try_cloud")
        .buttonStyle(.sandbagSecond).disabled(busy || app.cloudBlock(text: "") != nil || !app.online)
      if let e = app.cloudBlock(text: "") , e != .offline { Text(e.words).font(T.small).foregroundStyle(T.p.secondText) }
      if let error { ErrorLine(text: error) }
      if let result {
        CardBox(raised: true) {
          VStack(alignment: .leading, spacing: T.pad) {
            HStack {
              if let side { SourceChip(side: side) }
              if let ms { Text("\(ms) ms").font(T.moneyNote).foregroundStyle(T.p.secondText) }
              if let model { Text(model).font(T.moneyNote).foregroundStyle(T.p.secondText).accessibilityIdentifier("gate.result_model") }
            }
            Text(result).font(T.body).foregroundStyle(T.p.text).accessibilityIdentifier("gate.result")
          }
        }
      }
    }
    .onAppear { app.refreshGate(); app.log("model_state", ["platform": .word("ios"), "state": .word(app.gateState == .ready ? "available" : "unavailable")]) }
    .sheet(item: $request) { req in
      SendSheet(request: req, onSend: { request = nil; app.recordSend(req); tryIt(cloud: true) }, onNotNow: { request = nil }).environment(app)
    }
  }

  private func tryIt(cloud: Bool) {
    busy = true
    error = nil
    Task {
      let r = cloud ? await app.ai.tryCloud() : await app.ai.tryDevice()
      busy = false
      switch r {
      case let .success(v): result = v.text; ms = v.ms; side = v.source == .inCloud ? .cloud : .device; model = v.model
      case let .failure(f): error = f.isWaitingForCloud ? app.waitingWords(feature: "F8_price") : "The model did not answer."  // words-ok: no key
      }
      await app.refreshLedger()
    }
  }
}
