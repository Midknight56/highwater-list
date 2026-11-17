import HighwaterLogic
import HybridKit
import SwiftUI

/// S22 Ledger: prove the hybrid split with counts. One row for each feature, then the jobs.
struct LedgerScreen: View {
  @Environment(AppModel.self) private var app
  @Environment(Nav.self) private var nav

  private static let features: [(String, String)] = [
    ("F1_photo", "F1 Photo"), ("F2_line", "F2 Line"), ("F3_note", "F3 Note"), ("F4_booklet", "F4 Booklet"), ("F5_page", "F5 Page"),
    ("F6_letter", "F6 Letter"), ("F7_room", "F7 Room"), ("F8_price", "F8 Price"),
  ]

  var body: some View {
    ScreenFrame(title: "Ledger", close: { nav.close() }, closeLabel: "Back") {
      CardBox {
        VStack(spacing: 6) {
          header
          ForEach(Self.features, id: \.0) { id, name in
            let c = app.ledgerCounts[id] ?? LedgerCounts()
            HStack {
              Text(name).font(T.smallBold).foregroundStyle(T.p.text).frame(maxWidth: .infinity, alignment: .leading)
              cell(c.device); cell(c.cloud); cell(c.waiting); cell(c.rejected)
            }
            .accessibilityElement(children: .combine)
            .accessibilityLabel("\(name): \(c.device) on this device, \(c.cloud) in the cloud, \(c.waiting) waiting, \(c.rejected) rejected by checks")
          }
        }
      }
      Text("An answer with no reported source counts in none of the columns.").font(T.small).foregroundStyle(T.p.secondText)
      SectionTitle("Jobs")
      if app.jobs.isEmpty { Text("No jobs.").font(T.body).foregroundStyle(T.p.secondText) }
      ForEach(app.jobs) { j in job(j) }
    }
    .task { await app.refreshJobs() }
  }

  private var header: some View {
    HStack {
      Text("Feature").font(T.small).foregroundStyle(T.p.secondText).frame(maxWidth: .infinity, alignment: .leading)
      ForEach(["Device", "Cloud", "Wait", "Rejected"], id: \.self) { Text($0).font(T.small).foregroundStyle(T.p.secondText).frame(width: 52) }
    }
    .overlay(alignment: .bottom) { Rectangle().fill(T.p.line).frame(height: 1).offset(y: 4) }
    .padding(.bottom, 6)
  }

  private func cell(_ n: Int) -> some View { Text(String(n)).font(T.money(14)).foregroundStyle(T.p.text).frame(width: 52) }

  private func job(_ j: CloudJob) -> some View {
    CardBox {
      VStack(alignment: .leading, spacing: T.pad) {
        HStack {
          Text(app.jobTitle(j.kind)).font(T.bodyBold).foregroundStyle(T.p.text)
          Spacer()
          Text(Bytes.text(j.bytes)).font(T.money(13)).foregroundStyle(T.p.secondText)
        }
        Text(app.jobState(j)).font(T.small).foregroundStyle(j.status == .failed ? T.p.error : T.p.text)
        if let e = j.lastError { Text("Last error: \(e.rawValue)").font(T.small).foregroundStyle(T.p.secondText) }
        if j.deviceId == app.prefs.deviceId {
          HStack(spacing: T.gap) {
            if j.isLive { Button("Try now") { Task { await app.tryNow(j.id) } }.buttonStyle(.sandbag).disabled(!app.online || j.nextTryAt > Date() && j.status == .waitingQuota) }
            if j.status == .waiting || j.status == .waitingQuota { Button("Cancel") { app.cancelJob(j.id) }.buttonStyle(.sandbagSecond) }
            if j.status == .failed { Button("Retry") { Task { await app.retryJob(j) } }.buttonStyle(.sandbag) }
          }
        }
      }
    }
  }
}

/// S23 About: plain notes. What the app does not do, where data lives, the licence, the sources, the version.
struct AboutScreen: View {
  @Environment(Nav.self) private var nav

  var body: some View {
    ScreenFrame(title: "About", close: { nav.close() }, closeLabel: "Back") {
      note("What it does not do", "It does not file the claim. It does not set what the insurer owes. Estimates are rough guides for you to check.")
      note("Where your data lives", "Your list and photos are saved on this iPhone. Your personal policy page never leaves it. Photos leave only when you send one reviewed crop.")
      note("The cloud", "Cloud calls need App Check. Cloud help is off until you turn it on.")
      note("Rules and sources", "Every limit and date comes from your own policy. The offer check cites United Policyholders, Depreciation Basics (uphelp.org). It is general guidance, not law.")
      note("Licence", "Apache 2.0. Fonts: Atkinson Hyperlegible Next and JetBrains Mono, SIL Open Font License 1.1.")
      note("Version", "\(Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "0.1"), build \(Bundle.main.infoDictionary?["CFBundleVersion"] as? String ?? "1")")
    }
  }

  private func note(_ title: String, _ body: String) -> some View {
    VStack(alignment: .leading, spacing: 4) {
      Text(title).font(T.bodyBold).foregroundStyle(T.p.text)
      Text(body).font(T.body).foregroundStyle(T.p.secondText)
    }
  }
}
