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
      ForEach(Self.features, id: \.0) { id, name in
        let c = app.ledgerCounts[id] ?? LedgerCounts()
        CardBox {
          VStack(alignment: .leading, spacing: 6) {
            Text(name).font(T.bodyBold).foregroundStyle(T.p.text)
            HStack(alignment: .top, spacing: 4) {
              cell(c.device, "On this device")
              cell(c.cloud, "In the cloud")
              cell(c.waiting, "Waiting")
              cell(c.rejected, "Rejected by checks")
            }
          }
        }
        .accessibilityElement(children: .combine)
        .accessibilityLabel("\(name): \(c.device) on this device, \(c.cloud) in the cloud, \(c.waiting) waiting, \(c.rejected) rejected by checks")
      }
      Text("An answer with no reported source counts in none of the columns.").font(T.small).foregroundStyle(T.p.secondText)
      SectionTitle("Jobs")
      if app.jobs.isEmpty { Text("No jobs.").font(T.body).foregroundStyle(T.p.secondText) }
      ForEach(app.jobs) { j in job(j) }
    }
    .task { await app.refreshJobs() }
  }

  private func cell(_ n: Int, _ label: String) -> some View {
    VStack(spacing: 2) {
      Text(String(n)).font(T.money(20, .semibold)).foregroundStyle(T.p.text)
      Text(label).font(T.small).foregroundStyle(T.p.secondText).multilineTextAlignment(.center).minimumScaleFactor(0.8)
    }
    .frame(maxWidth: .infinity)
  }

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
