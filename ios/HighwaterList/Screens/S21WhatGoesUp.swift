import HybridKit
import HighwaterLogic
import SwiftUI

/// The free service line (S21, E04).
let freeServiceLine = S.t("up.free_line")

/// S21 before a send: the exact payload and its size, the free service line, and "Send" or "Not now". "Not now" makes
/// nothing that can send later. Photos and PDFs ask every time; text asks the first time per feature.
struct SendSheet: View {
  @Environment(AppModel.self) private var app
  let request: AppModel.SendRequest
  var onSend: () -> Void
  var onNotNow: () -> Void
  @State private var checked = false
  @State private var skipAsking = false
  @State private var adult: Bool?
  @State private var country: String?

  private var needsAnswers: Bool { app.consent.adult != "yes" || app.consent.currentCountry == nil }
  private var photoTick: Bool { request.kind == .photo }
  /// What is missing before Send, and the place to fix it: the two questions, then the picture tick.
  private var sendBlock: (words: String, target: String)? {
    if needsAnswers {
      if adult == nil { return (S.t("up.adult"), "up.adult") }
      if adult == false { return (S.t("more.cloud_reason_age"), "up.adult") }
      if country == nil { return (S.t("up.pick_country"), "up.country") }
    }
    if photoTick, !checked { return (S.t("up.image_tick"), "up.tick") }
    return nil
  }

  var body: some View {
    ScreenFrame(title: S.t("up.title"), close: { app.log("consent_end", consentParams.merging(["result": .word("not_now")]) { $1 }); onNotNow() }, closeLabel: S.t("up.not_now")) {
      Text(request.title).font(T.bodyBold).foregroundStyle(T.p.text)
      HStack(spacing: T.gap) {
        ChipView(text: request.modelName, kind: .cloud, icon: T.icon.cloud)
        ChipView(text: Bytes.text(request.payload.bytes), kind: .plain)
      }
      if needsAnswers { eligibility }
      if !request.payload.text.isEmpty {
        SectionTitle(S.t("up.text_exact"))
        payloadText(request.payload.text)
      }
      if let followUp = request.followUpText {
        SectionTitle(S.lineFollowUp)
        ChipView(text: Bytes.text(followUp.utf8.count), kind: .plain)
        payloadText(followUp)
      }
      ForEach(request.payload.attachments, id: \.name) { a in
        attachment(a)
      }
      Text(freeServiceLine).font(T.small).foregroundStyle(T.p.waitWords)
      if request.kind == .pdf { Text(S.t("booklet.check_every")).font(T.smallBold).foregroundStyle(T.p.text) }
      if photoTick {
        Button { checked.toggle() } label: {
          HStack(alignment: .top, spacing: T.gap) {
            SymbolIcon(checked ? T.icon.checkboxOn : T.icon.checkboxOff).font(T.glyph.checkbox).foregroundStyle(T.p.link)
            Text(S.t("up.image_tick")).font(T.body).foregroundStyle(T.p.text).multilineTextAlignment(.leading)
          }
          .frame(minHeight: T.size.touch)
        }
        .buttonStyle(.plain).accessibilityAddTraits(checked ? .isSelected : [])
        .pointTarget("up.tick")
      }
      if request.canRemember {
        Button { skipAsking.toggle() } label: {
          HStack(spacing: T.gap) {
            SymbolIcon(skipAsking ? T.icon.checkboxOn : T.icon.checkboxOff).font(T.glyph.checkbox).foregroundStyle(T.p.link)
            Text(S.t("up.dont_ask")).font(T.small).foregroundStyle(T.p.text)
          }
          .frame(minHeight: T.size.touch)
        }
        .buttonStyle(.plain)
      }
    } bar: {
      // Send, its reason and Not now stay in view on the smallest phone.
      VStack(alignment: .leading, spacing: T.gap) {
        MainButton(title: S.t("up.send"), id: "up.send", why: sendBlock?.words, fix: sendBlock.map { .point($0.target) }) { send() }
        Button(S.t("up.not_now")) { app.notNow(request); onNotNow() }.buttonStyle(.sandbagSecond)
      }
      .padding(.horizontal, T.edge).padding(.vertical, T.pad)
      .frame(maxWidth: .infinity)
      .background(T.p.background)
    }
    .onAppear { app.log("consent_start", consentParams) }
    .interactiveDismissDisabled()
  }

  private func payloadText(_ text: String) -> some View {
    Text(text).font(T.moneySmall).foregroundStyle(T.p.text).textSelection(.enabled)
      .padding(T.gap).frame(maxWidth: .infinity, alignment: .leading)
      .background(RoundedRectangle(cornerRadius: T.radius.card).fill(T.p.surface))
      .overlay(RoundedRectangle(cornerRadius: T.radius.card).stroke(T.p.line))
  }

  private func attachment(_ a: CloudPayload.Attachment) -> some View {
    VStack(alignment: .leading, spacing: T.space.cozy) {
      SectionTitle(S.t(a.kind == "image" ? "up.exact_picture" : "up.exact_file"))
      HStack(spacing: T.gap) {
        SymbolIcon(a.kind == "image" ? T.icon.photo : T.icon.document).font(T.glyph.headline).foregroundStyle(T.p.link)
        VStack(alignment: .leading) {
          Text(a.name).font(T.bodyBold).foregroundStyle(T.p.text)
          Text(Bytes.text(a.bytes)).font(T.moneySmall).foregroundStyle(T.p.secondText)
        }
      }
      .padding(T.gap).frame(maxWidth: .infinity, alignment: .leading)
      .background(RoundedRectangle(cornerRadius: T.radius.card).fill(T.p.surface))
      .overlay(RoundedRectangle(cornerRadius: T.radius.card).stroke(T.p.line))
    }
  }

  private var eligibility: some View {
    CardBox(raised: true) {
      VStack(alignment: .leading, spacing: T.gap) {
        Text(S.t("up.before_first")).font(T.bodyBold).foregroundStyle(T.p.text)
        ChoiceRow(label: S.t("up.adult"), options: [(true, S.t("common.yes")), (false, S.t("common.no"))], selection: $adult).pointTarget("up.adult")
        CountryMenu(country: $country).pointTarget("up.country")
        if adult == false { ErrorLine(text: S.t("more.cloud_reason_age")) }
      }
    }
  }

  private var consentParams: [String: TelemetryValue] {
    var params: [String: TelemetryValue] = ["kind": .word(request.kind == .text ? "text" : (request.kind == .photo ? "photo" : "pdf"))]
    if request.feature != AIService.modelTestFeature { params["feature"] = .word(request.feature.prefix(2).lowercased()) }
    return params
  }

  private func send() {
    if needsAnswers { app.answerEligibility(adult: adult == true, country: country) }
    if skipAsking, request.canRemember { app.grantText(request.feature) }
    app.log("consent_end", consentParams.merging(["result": .word("send")]) { $1 })
    onSend()
  }
}

/// "Where do you live?" The countries the cloud serves come first.
struct CountryMenu: View {
  @Environment(AppModel.self) private var app
  @Binding var country: String?

  var body: some View {
    FieldBox(label: S.t("up.country")) {
      Menu {
        ForEach(app.cloudCountries, id: \.self) { c in Button(AppModel.countryName(c)) { country = c } }
        Divider()
        ForEach(Locale.Region.isoRegions.map(\.identifier).filter { $0.count == 2 && !app.cloudCountries.contains($0) }.sorted { AppModel.countryName($0) < AppModel.countryName($1) }, id: \.self) { c in
          Button(AppModel.countryName(c)) { country = c }
        }
      } label: {
        HStack {
          Text(country.map(AppModel.countryName) ?? S.t("up.pick_country")).font(T.bodyBold).foregroundStyle(country == nil ? T.p.secondText : T.p.text)
          Spacer()
          SymbolIcon(T.icon.chevronDown).font(T.glyph.dropdown).foregroundStyle(T.p.link)
        }
        .frame(minHeight: T.size.touch)
      }
    }
  }
}

/// S21 read only (from S3 or S19): two tabs. "Model": the last 50 payloads and the two byte totals. "Sync": what list
/// sync sends, as record kinds and counts, never photos or the policy page.
struct PreviewScreen: View {
  @Environment(AppModel.self) private var app
  @Environment(Nav.self) private var nav
  @State private var tab = 0

  var body: some View {
    ScreenFrame(title: S.t("up.title"), close: { nav.close() }) {
      Picker("Tab", selection: $tab) {
        Text(S.t("up.model")).tag(0)
        Text(S.t("up.tab_sync")).tag(1)
      }
      .pickerStyle(.segmented)
      .accessibilityLabel(S.t("up.title"))
      if tab == 0 { model } else { sync }
    }
    .task { await app.refreshLedger() }
  }

  private var model: some View {
    VStack(alignment: .leading, spacing: T.gap) {
      CardBox {
        VStack(alignment: .leading, spacing: T.space.tight) {
          Text(S.t("up.sent_total", ["n": app.bytesSentText])).font(T.moneyTotal).foregroundStyle(T.p.text)
          Text(S.t("up.kept_total", ["n": app.bytesKeptText])).font(T.moneySmall).foregroundStyle(T.p.text)
          Text(S.t("up.content_size")).font(T.small).foregroundStyle(T.p.secondText)
        }
      }
      SectionTitle(S.t("up.last_sends", ["n": AppModel.payloadLimit]))
      if app.payloads.isEmpty {
        Text(S.t("up.nothing")).font(T.body).foregroundStyle(T.p.secondText)
      }
      ForEach(app.payloads.prefix(AppModel.payloadLimit)) { p in
        CardBox {
          VStack(alignment: .leading, spacing: T.space.tight) {
            HStack {
              Text(p.featureTitle).font(T.smallBold).foregroundStyle(T.p.text)
              Spacer()
              Text(Bytes.text(p.contentBytes)).font(T.moneyNote).foregroundStyle(T.p.secondText)
            }
            Text(p.at).font(T.moneyFine).foregroundStyle(T.p.secondText)
            if !p.displayText.isEmpty { Text(p.displayText).font(T.small).foregroundStyle(T.p.text).lineLimit(3) }
          }
        }
      }
    }
  }

  private var sync: some View {
    VStack(alignment: .leading, spacing: T.gap) {
      Text(S.t(app.consent.syncOn ? "up.sync_on" : "up.sync_off")).font(T.body).foregroundStyle(T.p.text)
      CardBox {
        VStack(alignment: .leading, spacing: T.space.snug) {
          syncRow("Claim", app.claim == nil ? 0 : 1)
          syncRow("Rooms", app.rooms.count)
          syncRow("Items", app.items.count)
          syncRow(S.t("up.rule_cards"), app.cards.count)
        }
      }
      Text(S.t("up.sync_line")).font(T.small).foregroundStyle(T.p.secondText)
    }
  }

  private func syncRow(_ title: String, _ n: Int) -> some View {
    HStack {
      Text(title).font(T.body).foregroundStyle(T.p.text)
      Spacer()
      Text(String(n)).font(T.moneyRow).foregroundStyle(T.p.text)
    }
  }
}

extension AppModel {
  static let payloadLimit = 50
}
