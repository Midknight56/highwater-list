import HybridKit
import SwiftUI

/// S20 On device model: say plainly whether this device has a model, and get it if it can. "Try it" runs a full sentence
/// through the router as ONLY_ON_DEVICE and never falls back to the cloud. "Try cloud" goes through S21 first.
struct GateScreen: View {
  @Environment(AppModel.self) private var app
  @Environment(Nav.self) private var nav
  @State private var result: String?
  @State private var ms: Int?
  @State private var side: SourceChip.Side?
  @State private var busy = false
  @State private var request: AppModel.SendRequest?
  @State private var error: String?
  @Environment(\.openURL) private var openURL

  var body: some View {
    ScreenFrame(title: "On device model", close: { nav.close() }, closeLabel: "Back") {
      CardBox {
        VStack(alignment: .leading, spacing: T.pad) {
          HStack {
            Image(systemName: app.gateState == .ready ? "checkmark.circle.fill" : "exclamationmark.circle").font(.system(size: 24)).foregroundStyle(app.gateState == .ready ? T.p.deviceChip : T.p.waiting)
            Text(ModelGate.defaultSentence(app.gateState)).font(T.bodyBold).foregroundStyle(T.p.text)
          }
          Text("Model: Apple Foundation Models").font(T.small).foregroundStyle(T.p.secondText)
          if let p = app.modelDownloadPercent { Text("Getting the on device model \(p)%").font(T.money(14)).foregroundStyle(T.p.waiting) }
        }
      }
      if ModelGate.canOpenSettings(app.gateState) {
        Button("Open Settings") { if let u = URL(string: "App-prefs:") ?? URL(string: UIApplication.openSettingsURLString) { openURL(u) } }.buttonStyle(.sandbag)
      }
      Button("Check again") { app.refreshGate() }.buttonStyle(.sandbagSecond)
      SectionTitle("Try it")
      if busy { ReadingMark() }
      Button("Try it") { tryIt(cloud: false) }.buttonStyle(.sandbag).disabled(busy || app.gateState != .ready)
      Button("Try cloud") { request = app.sendRequest(feature: "F8_price", title: "Try the cloud", text: "Name three things people keep in a kitchen.") }
        .buttonStyle(.sandbagSecond).disabled(busy || app.cloudBlock(text: "") != nil || !app.online)
      if let e = app.cloudBlock(text: "") , e != .offline { Text(e.words).font(T.small).foregroundStyle(T.p.secondText) }
      if let error { ErrorLine(text: error) }
      if let result {
        CardBox(raised: true) {
          VStack(alignment: .leading, spacing: T.pad) {
            HStack {
              if let side { SourceChip(side: side) }
              if let ms { Text("\(ms) ms").font(T.money(13)).foregroundStyle(T.p.secondOnRaised) }
            }
            Text(result).font(T.body).foregroundStyle(T.p.text)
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
      case let .success(v): result = v.text; ms = v.ms; side = cloud ? .cloud : .device
      case let .failure(f): error = f.isWaitingForCloud ? app.waitingWords(feature: "F8_price") : "The model did not answer."
      }
      await app.refreshLedger()
    }
  }
}
