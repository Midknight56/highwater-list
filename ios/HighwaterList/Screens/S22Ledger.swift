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
    ScreenFrame(title: S.t("ledger.title"), close: { nav.close() }, closeLabel: S.t("common.back")) {
      ForEach(Self.features, id: \.0) { id, name in
        let c = app.ledgerCounts[id] ?? LedgerCounts()
        CardBox {
          VStack(alignment: .leading, spacing: T.space.snug) {
            Text(name).font(T.bodyBold).foregroundStyle(T.p.text)
            HStack(alignment: .top, spacing: T.space.tight) {
              cell(c.device, S.t("ledger.device"))
              cell(c.cloud, S.t("ledger.cloud"))
              cell(c.waiting, S.t("ledger.waiting"))
              cell(c.rejected, S.t("ledger.rejected"))
            }
          }
        }
        .accessibilityElement(children: .combine)
        .accessibilityLabel("\(name): \(c.device) on this device, \(c.cloud) in the cloud, \(c.waiting) waiting, \(c.rejected) rejected by checks")  // words-ok: no key
      }
      Text("An answer with no reported source counts in none of the columns.").font(T.small).foregroundStyle(T.p.secondText)  // words-ok: no key
      SectionTitle(S.t("ledger.jobs"))
      if app.jobs.isEmpty { Text(S.t("ledger.none")).font(T.body).foregroundStyle(T.p.secondText) }
      ForEach(app.jobs) { j in job(j) }
    }
    .task { await app.refreshJobs() }
  }

  private func cell(_ n: Int, _ label: String) -> some View {
    VStack(spacing: T.space.hair) {
      Text(String(n)).font(T.moneyTotal).foregroundStyle(T.p.text)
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
          Text(Bytes.text(j.bytes)).font(T.moneyNote).foregroundStyle(T.p.secondText)
        }
        Text(app.jobState(j)).font(T.small).foregroundStyle(j.status == .failed ? T.p.error : T.p.text)
        if let e = j.lastError { Text("Last error: \(e.rawValue)").font(T.small).foregroundStyle(T.p.secondText) }  // words-ok: no key
        if j.deviceId == app.prefs.deviceId {
          HStack(spacing: T.gap) {
            if j.isLive { Button(S.t("ledger.try_now")) { Task { await app.tryNow(j.id) } }.buttonStyle(.sandbag).disabled(!app.online || j.nextTryAt > Date() && j.status == .waitingQuota) }
            if j.status == .waiting || j.status == .waitingQuota { Button(S.t("common.cancel")) { app.cancelJob(j.id) }.buttonStyle(.sandbagSecond) }
            if j.status == .failed { Button(S.t("ledger.retry")) { Task { await app.retryJob(j) } }.buttonStyle(.sandbag) }
          }
        }
      }
    }
  }
}

/// S23 About: plain notes. What the app does not do, where data lives, the licence, the sources, the version.
/// The words and the pages the offer check cites come from the shared files, as on the web.
struct AboutScreen: View {
  @Environment(AppModel.self) private var app
  @Environment(Nav.self) private var nav

  private var version: String {
    let info = Bundle.main.infoDictionary
    return "\(info?["CFBundleShortVersionString"] as? String ?? "0.1"), build \(info?["CFBundleVersion"] as? String ?? "1")"
  }

  var body: some View {
    ScreenFrame(title: S.t("about.title"), close: { nav.close() }, closeLabel: S.t("common.back")) {
      note("What it does not do", S.t("about.not"))  // words-ok: no key
      note("Where your data lives", S.t("about.data"))  // words-ok: no key
      note("The cloud", S.t("about.appcheck"))  // words-ok: no key
      VStack(alignment: .leading, spacing: T.space.tight) {
        Text(S.t("about.sources")).font(T.bodyBold).foregroundStyle(T.p.text)
        ForEach(app.offerSources.sources, id: \.id) { source in
          if let url = URL(string: source.url) { Link(source.title, destination: url).font(T.body).foregroundStyle(T.p.main) }
        }
      }
      note(nil, "\(S.t("about.licence")) Fonts: Atkinson Hyperlegible Next and JetBrains Mono, SIL Open Font License 1.1.")
      note(nil, S.t("about.version", ["v": version]))
    }
  }

  private func note(_ title: String?, _ body: String) -> some View {
    VStack(alignment: .leading, spacing: T.space.tight) {
      if let title { Text(title).font(T.bodyBold).foregroundStyle(T.p.text) }
      Text(body).font(T.body).foregroundStyle(T.p.secondText)
    }
  }
}
