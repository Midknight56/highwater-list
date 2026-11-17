import HybridKit
import HighwaterLogic
import SwiftUI

/// The free service line (S21, E04).
let freeServiceLine = "Free cloud service. Google may use what is sent to improve its products. Do not send personal or confidential content."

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
  private var canSend: Bool { (!photoTick || checked) && !(needsAnswers && !(adult == true && country != nil)) }

  var body: some View {
    ScreenFrame(title: "What goes up", close: { onNotNow() }, closeLabel: "Not now") {
      Text(request.title).font(T.bodyBold).foregroundStyle(T.p.text)
      HStack(spacing: T.gap) {
        ChipView(text: request.modelName, kind: .cloud, icon: "cloud")
        ChipView(text: Bytes.text(request.payload.bytes), kind: .plain)
      }
      if needsAnswers { eligibility }
      if !request.payload.text.isEmpty {
        SectionTitle("The text, exactly as sent")
        Text(request.payload.text).font(T.money(14)).foregroundStyle(T.p.text).textSelection(.enabled)
          .padding(T.gap).frame(maxWidth: .infinity, alignment: .leading)
          .background(RoundedRectangle(cornerRadius: T.corner).fill(T.p.surface))
          .overlay(RoundedRectangle(cornerRadius: T.corner).stroke(T.p.line))
      }
      ForEach(request.payload.attachments, id: \.name) { a in
        attachment(a)
      }
      Text(freeServiceLine).font(T.small).foregroundStyle(T.p.waiting)
      if request.kind == .pdf { Text("Do not send personal or confidential content. Check every page before sending.").font(T.smallBold).foregroundStyle(T.p.text) }
      if photoTick {
        Button { checked.toggle() } label: {
          HStack(alignment: .top, spacing: T.gap) {
            Image(systemName: checked ? "checkmark.square.fill" : "square").font(.system(size: 22)).foregroundStyle(T.p.main)
            Text("I checked this image. It has no personal or confidential content.").font(T.body).foregroundStyle(T.p.text).multilineTextAlignment(.leading)
          }
          .frame(minHeight: 44)
        }
        .buttonStyle(.plain).accessibilityAddTraits(checked ? .isSelected : [])
      }
      if request.kind == .text {
        Button { skipAsking.toggle() } label: {
          HStack(spacing: T.gap) {
            Image(systemName: skipAsking ? "checkmark.square.fill" : "square").font(.system(size: 22)).foregroundStyle(T.p.main)
            Text("Do not ask again for this kind of text").font(T.small).foregroundStyle(T.p.text)
          }
          .frame(minHeight: 44)
        }
        .buttonStyle(.plain)
      }
      Button("Send") { send() }.buttonStyle(.sandbag).disabled(!canSend)
      Button("Not now") { app.notNow(request); onNotNow() }.buttonStyle(.sandbagSecond)
    }
    .interactiveDismissDisabled()
  }

  private func attachment(_ a: CloudPayload.Attachment) -> some View {
    VStack(alignment: .leading, spacing: 8) {
      SectionTitle(a.kind == "image" ? "The exact picture" : "The exact file")
      HStack(spacing: T.gap) {
        Image(systemName: a.kind == "image" ? "photo" : "doc.text").font(.system(size: 28)).foregroundStyle(T.p.main)
        VStack(alignment: .leading) {
          Text(a.name).font(T.bodyBold).foregroundStyle(T.p.text)
          Text(Bytes.text(a.bytes)).font(T.money(14)).foregroundStyle(T.p.secondText)
        }
      }
      .padding(T.gap).frame(maxWidth: .infinity, alignment: .leading)
      .background(RoundedRectangle(cornerRadius: T.corner).fill(T.p.surface))
      .overlay(RoundedRectangle(cornerRadius: T.corner).stroke(T.p.line))
    }
  }

  private var eligibility: some View {
    CardBox(raised: true) {
      VStack(alignment: .leading, spacing: T.gap) {
        Text("Before the first send").font(T.bodyBold).foregroundStyle(T.p.text)
        ChoiceRow(label: "Are you 18 or older?", options: [(true, "Yes"), (false, "No")], selection: $adult)
        CountryMenu(country: $country)
        if adult == false { ErrorLine(text: "Cloud help is for people 18 or older. This device keeps working.") }
      }
    }
  }

  private func send() {
    if needsAnswers { app.answerEligibility(adult: adult == true, country: country) }
    if skipAsking, request.kind == .text { app.grantText(request.feature) }
    app.log("consent_end", ["feature": .word(request.feature.prefix(2).lowercased()), "kind": .word(request.kind == .text ? "text" : (request.kind == .photo ? "photo" : "pdf")), "result": .word("send")])
    onSend()
  }
}

/// "Where do you live?" The countries the cloud serves come first.
struct CountryMenu: View {
  @Environment(AppModel.self) private var app
  @Binding var country: String?

  var body: some View {
    FieldBox(label: "Where do you live?") {
      Menu {
        ForEach(app.cloudCountries, id: \.self) { c in Button(AppModel.countryName(c)) { country = c } }
        Divider()
        ForEach(Locale.Region.isoRegions.map(\.identifier).filter { $0.count == 2 && !app.cloudCountries.contains($0) }.sorted { AppModel.countryName($0) < AppModel.countryName($1) }, id: \.self) { c in
          Button(AppModel.countryName(c)) { country = c }
        }
      } label: {
        HStack {
          Text(country.map(AppModel.countryName) ?? "Pick a country").font(T.bodyBold).foregroundStyle(country == nil ? T.p.secondText : T.p.text)
          Spacer()
          Image(systemName: "chevron.down").font(.system(size: 11, weight: .bold)).foregroundStyle(T.p.main)
        }
        .frame(minHeight: 44)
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
    ScreenFrame(title: "What goes up", close: { nav.close() }) {
      Picker("Tab", selection: $tab) {
        Text("Model").tag(0)
        Text("Sync").tag(1)
      }
      .pickerStyle(.segmented)
      if tab == 0 { model } else { sync }
    }
    .task { await app.refreshLedger() }
  }

  private var model: some View {
    VStack(alignment: .leading, spacing: T.gap) {
      CardBox {
        VStack(alignment: .leading, spacing: 4) {
          Text("\(app.bytesSentText) sent").font(T.money(20, .semibold)).foregroundStyle(T.p.text)
          Text("\(app.bytesKeptText) of photos never sent").font(T.money(14)).foregroundStyle(T.p.text)
          Text("Content size, not total network traffic.").font(T.small).foregroundStyle(T.p.secondText)
        }
      }
      SectionTitle("Last \(AppModel.payloadLimit) sends")
      if app.payloads.isEmpty {
        Text("Nothing has gone up.").font(T.body).foregroundStyle(T.p.secondText)
      }
      ForEach(app.payloads.prefix(AppModel.payloadLimit)) { p in
        CardBox {
          VStack(alignment: .leading, spacing: 4) {
            HStack {
              Text(p.feature).font(T.smallBold).foregroundStyle(T.p.text)
              Spacer()
              Text(Bytes.text(p.contentBytes)).font(T.money(13)).foregroundStyle(T.p.secondText)
            }
            Text(p.at).font(T.money(12)).foregroundStyle(T.p.secondText)
            if !p.displayText.isEmpty { Text(p.displayText).font(T.small).foregroundStyle(T.p.text).lineLimit(3) }
          }
        }
      }
    }
  }

  private var sync: some View {
    VStack(alignment: .leading, spacing: T.gap) {
      Text(app.consent.syncOn ? "Sync my list is on." : "Sync my list is off. Nothing is written to your account.").font(T.body).foregroundStyle(T.p.text)
      CardBox {
        VStack(alignment: .leading, spacing: 6) {
          syncRow("Claim", app.claim == nil ? 0 : 1)
          syncRow("Rooms", app.rooms.count)
          syncRow("Items", app.items.count)
          syncRow("Rule cards", app.cards.count)
        }
      }
      Text("Photos and your personal policy page are never included.").font(T.small).foregroundStyle(T.p.secondText)
    }
  }

  private func syncRow(_ title: String, _ n: Int) -> some View {
    HStack {
      Text(title).font(T.body).foregroundStyle(T.p.text)
      Spacer()
      Text(String(n)).font(T.money(15)).foregroundStyle(T.p.text)
    }
  }
}

extension AppModel {
  static let payloadLimit = 50
}
