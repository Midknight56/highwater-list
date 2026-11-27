import HighwaterLogic
import HybridKit
import SwiftUI

/// S22 Ledger: prove the hybrid split with counts. One row for each feature, then the jobs.
struct LedgerScreen: View {
  @Environment(AppModel.self) private var app
  @Environment(Nav.self) private var nav

  private static let features = [
    "F1_photo", "F2_line", "F3_note", "F4_booklet", "F5_page", "F6_letter", "F7_room", "F8_price",
  ]

  var body: some View {
    ScreenFrame(title: S.t("ledger.title"), close: { nav.close() }, closeLabel: S.t("common.back")) {
      ForEach(Self.features + (app.ledgerCounts[AIService.modelTestFeature] == nil ? [] : [AIService.modelTestFeature]), id: \.self) { id in
        let name = S.featureTitle(id)
        let c = app.ledgerCounts[id] ?? LedgerCounts()
        CardBox {
          VStack(alignment: .leading, spacing: T.space.snug) {
            Text(name).font(T.bodyBold).foregroundStyle(T.p.text)
            // Four counts in a row; two by two, or one under another, when the words would break inside a word.
            ViewThatFits(in: .horizontal) {
              HStack(alignment: .top, spacing: T.space.tight) {
                cell(c.device, S.t("ledger.device")); cell(c.cloud, S.t("ledger.cloud"))
                cell(c.waiting, S.t("ledger.waiting")); cell(c.rejected, S.t("ledger.rejected"))
              }
              VStack(alignment: .leading, spacing: T.gap) {
                HStack(alignment: .top, spacing: T.gap) { cell(c.device, S.t("ledger.device")); cell(c.cloud, S.t("ledger.cloud")) }
                HStack(alignment: .top, spacing: T.gap) { cell(c.waiting, S.t("ledger.waiting")); cell(c.rejected, S.t("ledger.rejected")) }
              }
              VStack(alignment: .leading, spacing: T.gap) {
                cell(c.device, S.t("ledger.device")); cell(c.cloud, S.t("ledger.cloud"))
                cell(c.waiting, S.t("ledger.waiting")); cell(c.rejected, S.t("ledger.rejected"))
              }
            }
          }
        }
        .accessibilityElement(children: .combine)
        .accessibilityLabel(S.t("ledger.row_label", ["name": name, "device": c.device, "cloud": c.cloud, "waiting": c.waiting, "rejected": c.rejected]))
      }
      Text(S.t("ledger.unreported")).font(T.small).foregroundStyle(T.p.secondText)
      SectionTitle(S.t("ledger.jobs"))
      if app.jobs.isEmpty { Text(S.t("ledger.none")).font(T.body).foregroundStyle(T.p.secondText) }
      ForEach(app.jobs) { j in job(j) }
    }
    .task { await app.refreshJobs() }
  }

  private func cell(_ n: Int, _ label: String) -> some View {
    VStack(spacing: T.space.hair) {
      Text(String(n)).font(T.moneyTotal).foregroundStyle(T.p.text)
      Text(label).font(T.small).foregroundStyle(T.p.secondText).multilineTextAlignment(.center).fixedSize(horizontal: true, vertical: false)
    }
    .frame(maxWidth: .infinity)
  }

  /// Why Try now is greyed: no signal, or the cloud asked for a wait that is not over.
  private func tryNowWhy(_ j: CloudJob) -> String? {
    if !app.online { return AppModel.CloudBlock.offline.words }
    if j.nextTryAt > Date(), j.status == .waitingQuota { return S.t("ledger.next_try", ["time": Dates.nextTry(j.nextTryAt)]) }
    return nil
  }

  private func job(_ j: CloudJob) -> some View {
    CardBox {
      VStack(alignment: .leading, spacing: T.pad) {
        HStack {
          Text(app.jobTitle(j.kind)).font(T.bodyBold).foregroundStyle(T.p.text)
          Spacer()
          Text(Bytes.text(j.bytes)).font(T.moneyNote).foregroundStyle(T.p.secondText)
        }
        Text(app.jobState(j)).font(T.small).foregroundStyle(j.status == .failed || j.status == .blocked ? T.p.error : T.p.text)
        if let note = app.jobNote(j) { Text(note).font(T.small).foregroundStyle(T.p.error).accessibilityIdentifier("job.uncertain.\(j.id)") }
        if let e = j.lastError { Text(S.t("ledger.last_error", ["error": AppModel.jobErrorWords(e)])).font(T.small).foregroundStyle(T.p.secondText) }
        if j.deviceId == app.prefs.deviceId {
          if app.canTryNow(j) {
            MainButton(title: S.t("ledger.try_now"), id: "ledger.try_now.\(j.id)", why: tryNowWhy(j)) { Task { await app.tryNow(j.id) } }
          }
          HStack(spacing: T.gap) {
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
      note(S.t("about.not_title"), S.t("about.not"))
      note(S.t("about.data_title"), S.t("about.data"))
      note(S.t("about.appcheck_title"), S.t("about.appcheck"))
      VStack(alignment: .leading, spacing: T.space.tight) {
        Text(S.t("about.sources")).font(T.bodyBold).foregroundStyle(T.p.text)
        ForEach(app.offerSources.sources, id: \.id) { source in
          if let url = URL(string: source.url) { Link(source.title, destination: url).font(T.body).foregroundStyle(T.p.link) }
        }
      }
      note(nil, "\(S.t("about.licence")) Fonts: Atkinson Hyperlegible Next and Atkinson Hyperlegible Mono, SIL Open Font License 1.1.")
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
