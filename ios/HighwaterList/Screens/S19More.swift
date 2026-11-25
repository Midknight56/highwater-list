import AuthenticationServices
import HighwaterLogic
import HybridKit
import SwiftUI

/// A switch in the palette: a pill with a knob and the words On or Off, so colour is never the only sign.
struct PalSwitch: View {
  var title: String
  var line: String?
  @Binding var on: Bool

  var body: some View {
    Button { on.toggle() } label: {
      HStack(spacing: T.gap) {
        VStack(alignment: .leading, spacing: T.space.hair) {
          Text(title).font(T.bodyBold).foregroundStyle(T.p.text)
          if let line { Text(line).font(T.small).foregroundStyle(T.p.secondText).multilineTextAlignment(.leading) }
        }
        Spacer(minLength: T.pad)
        ZStack(alignment: on ? .trailing : .leading) {
          Capsule().fill(on ? T.p.deviceChip : T.p.raised).frame(width: T.size.toggleWidth, height: T.size.toggleHeight)
          Circle().fill(on ? T.p.deviceChipText : T.p.text).frame(width: T.size.toggleKnob, height: T.size.toggleKnob).padding(T.space.tight)
        }
        Text(on ? "On" : "Off").font(T.smallBold).foregroundStyle(T.p.text).frame(width: T.size.toggleLabel)
      }
      .frame(minHeight: T.size.toggleRow)
    }
    .buttonStyle(.plain)
    .accessibilityElement(children: .ignore)
    .accessibilityLabel(title)
    .accessibilityValue(on ? "On" : "Off")
    .accessibilityAddTraits(.isButton)
  }
}

/// S19 More: models, cloud help, sync, the ledger, claim details, account, a copy, the walkthrough, delete, about.
struct MoreScreen: View {
  @Environment(AppModel.self) private var app
  @Environment(Nav.self) private var nav
  @Environment(\.openURL) private var openURL
  @Environment(\.dynamicTypeSize) private var textSize
  @State private var askEligibility = false
  @State private var askSync = false
  @State private var confirmDelete = false
  @State private var confirmDeleteAgain = false
  @State private var deleteStopped = false

  var body: some View {
    ScrollView {
      VStack(alignment: .leading, spacing: T.gap) {
        Text(S.t("tab.more")).font(T.title).foregroundStyle(T.p.text)
        link(S.t("more.model"), S.t(app.gateState == .ready ? "more.model_ready" : "more.model_not_ready"), icon: T.icon.model) { nav.sheet = .gate }
        CardBox {
          VStack(alignment: .leading, spacing: T.pad) {
            PalSwitch(title: S.t("more.cloud"), line: app.cloudReason ?? (app.consent.cloudHelpOn ? nil : S.t("more.cloud_line_off")),
                      on: Binding(get: { app.consent.cloudHelpOn }, set: { cloud($0) }))
            if app.consent.cloudHelpOn || app.consent.cloudHelpOn == false {
              Text(S.t("more.models", ["list": app.ai.modelNames.joined(separator: ", ")])).font(T.moneyFine).foregroundStyle(T.p.secondText)
              Text(S.t("more.cloud_off")).font(T.small).foregroundStyle(T.p.secondText)
            }
            Button(S.t("up.title")) { nav.sheet = .preview }.buttonStyle(.sandbagSecond)
            if !app.consent.textFeatures.isEmpty { Button(S.t("more.ask_again")) { app.revokeTextSkips() }.buttonStyle(.sandbagSecond) }
          }
        }
        CardBox {
          PalSwitch(title: S.t("more.sync"), line: S.t("more.sync_line"),
                    on: Binding(get: { app.consent.syncOn }, set: { if $0 { askSync = true } else { app.setSync(false) } }))
        }
        link(S.t("more.ledger"), S.t("more.ledger_line"), icon: T.icon.ledger) { nav.sheet = .ledger }
        link(S.t("more.claim"), app.claim.map { Dates.medium($0.lossDate) } ?? "", icon: T.icon.claim) { nav.sheet = .claimDetails }
        link(S.t("more.account"), app.syncWords, icon: T.icon.account) { nav.sheet = .account }
        link(S.t("more.copy"), S.t("more.copy_line"), icon: T.icon.saveCopy) { nav.sheet = .saveCopy }
        link(S.t("more.restore"), "", icon: T.icon.openCopy) { nav.sheet = .restore }
        link(S.t("more.older"), "", icon: T.icon.older) { nav.sheet = .older }
        VStack(alignment: .leading, spacing: T.space.tight) {
          Button(S.t("more.walkthrough")) { app.loadWalkthrough() }.buttonStyle(.sandbagSecond).disabled(app.claim != nil)
          if app.claim != nil { Text(S.t("more.walkthrough_full")).font(T.small).foregroundStyle(T.p.secondText) }
        }
        Button(S.t("more.delete")) { confirmDelete = true }.buttonStyle(.sandbagDanger)
        // The policy page, opened in the browser (shared/tables/app.json privacy_url, as Android and web).
        link(S.t("more.privacy"), "", icon: T.icon.privacy) { if let u = AppInfo.privacyURL { openURL(u) } }
        link(S.t("more.about"), S.t("about.version", ["v": Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "0.1"]), icon: T.icon.about) { nav.sheet = .about }
      }
      .padding(.horizontal, T.edge)
      .padding(.bottom, T.edge)
    }
    .accessibilityIdentifier("more.scroll")
    .background(T.p.background)
    .sheet(isPresented: $askEligibility) { EligibilitySheet { askEligibility = false }.environment(app) }
    .sheet(isPresented: $askSync) { SyncSheet { askSync = false }.environment(app) }
    .alert(S.t("delete.step1"), isPresented: $confirmDelete) {
      Button(S.t("common.next"), role: .destructive) { confirmDeleteAgain = true }
      Button(S.t("common.cancel"), role: .cancel) {}
    } message: { Text(app.deleteScopeWords()) }
    // With a synced list and no signal, only the local copy can go (3.4).
    .alert(S.t("delete.step1"), isPresented: $confirmDeleteAgain) {
      if app.deleteNeedsSignal {
        Button(S.t("delete.local_only"), role: .destructive) { deleteNow(withCloud: false) }
      } else {
        Button(S.t("delete.go"), role: .destructive) { deleteNow() }
      }
      Button(S.t("common.keep"), role: .cancel) {}
    } message: { Text(app.deleteNeedsSignal ? S.t("delete.needs_signal") : S.t("delete.last_step")) }
    // The account part stopped (no signal or a failed step): the list and the sign in stay; Try again runs it again.
    .alert(S.t("delete.step1"), isPresented: $deleteStopped) {
      Button(S.t("common.retry"), role: .destructive) { deleteNow() }
      Button(S.t("common.cancel"), role: .cancel) {}
    } message: { Text(app.lastError ?? S.t("delete.failed")) }
  }

  private func deleteNow(withCloud: Bool = true) {
    Task {
      if await app.deleteMyData(withCloud: withCloud) { nav.tab = .list } else { deleteStopped = true }
    }
  }

  private func cloud(_ on: Bool) {
    if on, app.consent.adult != "yes" || app.consent.currentCountry == nil { askEligibility = true } else { app.setCloudHelp(on) }
  }

  private func link(_ title: String, _ sub: String, icon: String, _ action: @escaping () -> Void) -> some View {
    Button(action: action) {
      let mark = SymbolIcon(icon).font(T.glyph.rowIcon).foregroundStyle(T.p.link)
      let arrow = SymbolIcon(T.icon.chevronRight).foregroundStyle(T.p.link)
      // Allow one line per word so a long word can shrink enough to stay whole.
      let words = VStack(alignment: .leading, spacing: T.space.hair) {
        Text(title).font(T.bodyBold).foregroundStyle(T.p.text)
          .lineLimit(title.split(whereSeparator: \.isWhitespace).count).minimumScaleFactor(T.wholeWordScale)
        if !sub.isEmpty {
          Text(sub).font(T.small).foregroundStyle(T.p.secondText)
            .lineLimit(sub.split(whereSeparator: \.isWhitespace).count).minimumScaleFactor(T.wholeWordScale)
        }
      }
      Group {
        if textSize.isAccessibilitySize {
          VStack(alignment: .leading, spacing: T.space.hair) {
            HStack {
              mark
              Spacer()
              arrow
            }
            words.frame(maxWidth: .infinity, alignment: .leading)
          }
        } else {
          HStack(spacing: T.gap) {
            mark.frame(width: T.size.iconColumn)
            words
            Spacer()
            arrow
          }
        }
      }
      .padding(T.gap).frame(minHeight: T.size.listRow)
      .background(RoundedRectangle(cornerRadius: T.radius.card).fill(T.p.surface))
      .overlay(RoundedRectangle(cornerRadius: T.radius.card).stroke(T.p.line))
    }
    .buttonStyle(.plain)
    .accessibilityIdentifier("more.link.\(icon)")
  }
}

/// Two questions before cloud help turns on: "Are you 18 or older?" and "Where do you live?". They stay on the device.
struct EligibilitySheet: View {
  @Environment(AppModel.self) private var app
  var done: () -> Void
  @State private var adult: Bool?
  @State private var country: String?

  var body: some View {
    ScreenFrame(title: S.t("more.cloud"), close: done, closeLabel: S.t("common.cancel")) {
      Text(S.t("up.questions")).font(T.body).foregroundStyle(T.p.text)
      ChoiceRow(label: S.t("up.adult"), options: [(true, S.t("common.yes")), (false, S.t("common.no"))], selection: $adult).pointTarget("elig.adult")
      CountryMenu(country: $country).pointTarget("elig.country")
      if adult == false { ErrorLine(text: S.t("more.cloud_reason_age")) }
      if let c = country, !app.cloudCountries.contains(c) { ErrorLine(text: S.t("more.cloud_reason_country")) }
      MainButton(title: S.t("up.continue"), id: "elig.continue", why: adult == nil ? S.t("up.adult") : (country == nil ? S.t("up.pick_country") : nil),
                 fix: .point(adult == nil ? "elig.adult" : "elig.country")) {
        app.answerEligibility(adult: adult == true, country: country)
        if adult == true, let c = country, app.cloudCountries.contains(c) { app.setCloudHelp(true) }
        done()
      }
    }
    .onAppear { country = app.consent.currentCountry; adult = app.consent.adult == "yes" ? true : (app.consent.adult == "no" ? false : nil) }
  }
}

/// The first time sync is enabled: the categories and a few of the person's own rows.
struct SyncSheet: View {
  @Environment(AppModel.self) private var app
  var done: () -> Void

  var body: some View {
    ScreenFrame(title: S.t("more.sync"), close: done, closeLabel: S.t("common.cancel")) {
      Text(S.t("more.sync_on_line")).font(T.body).foregroundStyle(T.p.text)
      SectionTitle(S.t("up.title"))
      CardBox {
        VStack(alignment: .leading, spacing: T.space.tight) {
          Text(S.t("up.sync_what", ["rooms": app.rooms.count, "items": app.items.count, "cards": app.cards.count])).font(T.small).foregroundStyle(T.p.text)
          ForEach(app.items.prefix(3)) { i in Text("\(i.name), x\(i.qty)").font(T.moneyNote).foregroundStyle(T.p.secondText) }
        }
      }
      Button(S.t("more.enable_sync")) { app.setSync(true); done() }.buttonStyle(.sandbag)
      Button(S.t("more.keep_local")) { done() }.buttonStyle(.sandbagSecond)
    }
  }
}

/// Status of the top bar at narrow widths: the signal and the sync, with a way into the ledger.
struct StatusSheet: View {
  @Environment(AppModel.self) private var app
  @Environment(Nav.self) private var nav

  var body: some View {
    ScreenFrame(title: S.t("chip.status"), close: { nav.close() }) {
      HStack(spacing: T.gap) {
        ChipView(text: app.signalWords, kind: app.online ? .plain : .waiting, icon: app.online ? T.icon.online : T.icon.offline)
        ChipView(text: app.syncWords, kind: .plain, icon: T.icon.sync)
      }
      Text(S.t(app.online ? "more.signal_on" : "more.signal_off")).font(T.body).foregroundStyle(T.p.text)
      Button(S.t("more.ledger")) { nav.sheet = .ledger }.buttonStyle(.sandbag)
    }
  }
}

/// Claim details: loss date, cause and home kind. A changed loss date shows the before and after due dates first.
struct ClaimDetailsScreen: View {
  @Environment(AppModel.self) private var app
  @Environment(Nav.self) private var nav
  @State private var date = ""
  @State private var cause: String?
  @State private var home: String?
  @State private var confirm = false
  @State private var error: String?

  var body: some View {
    ScreenFrame(title: S.t("more.claim"), close: { nav.close() }, closeLabel: S.t("common.back")) {
      HintField(label: S.t("setup.date"), hint: Dates.example(daysFromToday: -7), text: $date, error: error)
      ChoiceRow(label: S.t("setup.cause"), options: [("hurricane", "Hurricane"), ("flood", "Flood"), ("wind", "Wind"), ("fire", "Fire"), ("other", "Other")], selection: $cause)
      ChoiceRow(label: S.t("setup.home"), options: [("house", "House"), ("apartment", "Apartment"), ("other", "Other")], selection: $home)
      if let c = app.claim { Text(S.t("more.money_line", ["currency": c.currency, "n": c.currencyPlaces])).font(T.small).foregroundStyle(T.p.secondText) }
      Button(S.t("common.save")) { save() }.buttonStyle(.sandbag)
    }
    .onAppear { date = app.claim?.lossDate ?? ""; cause = app.claim?.cause; home = app.claim?.homeKind }
    .alert(S.t("setup.date"), isPresented: $confirm) {
      Button(S.t("more.confirm")) { apply() }
      Button(S.t("common.cancel"), role: .cancel) {}
    } message: {
      Text(app.lossChangeWords(newLossDate: date) ?? app.dueChange(newLossDate: date).map { "\($0.title): \($0.before) to \($0.after)" }.joined(separator: "\n"))
    }
  }

  private func save() {
    guard app.claimErrors(lossDate: date, currency: app.currency, places: app.places).isEmpty else { error = S.t("setup.date_error"); return }
    error = nil
    if date != app.claim?.lossDate, !app.dueChange(newLossDate: date).isEmpty { confirm = true } else { apply() }
  }

  private func apply() { if app.updateClaim(lossDate: date, cause: cause ?? "other", homeKind: home ?? "other") { nav.close() } }
}

/// Account: provider, sync state, pending local work, and Link Google (HW-IOS-GAPS 2.4, Android ScreensMore account card).
struct AccountScreen: View {
  @Environment(AppModel.self) private var app
  @Environment(Nav.self) private var nav
  @Environment(\.colorScheme) private var scheme
  @State private var link: LinkView?
  @State private var busy = false
  @State private var outAsk = false
  @State private var appleNonce = ""

  /// The Apple sheet's result: a token with the nonce it was asked with, or why there is none.
  static func appleAnswer(_ result: Result<ASAuthorization, any Error>, nonce: String) -> AppleAnswer {
    switch result {
    case let .success(auth):
      guard let c = auth.credential as? ASAuthorizationAppleIDCredential, let data = c.identityToken,
            let token = String(data: data, encoding: .utf8), !nonce.isEmpty else { return .failed }
      return .token(AppleToken(idToken: token, rawNonce: nonce, fullName: c.fullName))
    case let .failure(error):
      return (error as? ASAuthorizationError)?.code == .canceled ? .cancelled : .failed
    }
  }

  var body: some View {
    ScreenFrame(title: S.t("more.account"), close: { nav.close() }, closeLabel: S.t("common.back")) {
      CardBox {
        VStack(alignment: .leading, spacing: T.space.snug) {
          row(S.t("more.sign_in"), app.accountKind == "google" ? S.t("more.google") : app.accountKind == "apple" ? S.t("more.apple") : app.accountKind == "anonymous" ? S.t("more.anonymous") : S.t("more.not_signed"))
          row(S.t("up.tab_sync"), app.consent.syncOn ? "On" : "Off")
          row(S.t("chip.status"), app.syncWords)
          row(S.t("ledger.on_phone"), String(app.pendingSync + app.jobs.filter(\.isLive).count))
        }
      }
      if app.accountKind != "google" {
        Button(S.t("more.link_google")) {
          busy = true
          Task { link = await app.linkGoogle(); busy = false }
        }
        .buttonStyle(.sandbag).disabled(busy || !app.online || app.linker == nil).accessibilityIdentifier("more.link_google")
      }
      switch link {
      case let .clash(theirs, saved)?:
        ClashCard(mine: app.items.count, mineSaved: app.claim?.updatedAt, theirs: theirs, theirSaved: saved, busy: busy,
                  use: { Task { link = await app.useAccountList() ? nil : .failed } },
                  keep: { app.keepThisList(); link = nil })
      case let view? where view.lineKey != nil:
        Text(S.t(view.lineKey!)).font(T.small).foregroundStyle(T.p.error).accessibilityIdentifier(view.lineKey!)
      default:
        EmptyView()
      }
      if app.accountKind != "apple" && app.accountKind != "google" {
        // Spec A line 2902: iPhone offers Sign in with Apple beside Link Google. Apple's own button, with its own words.
        SignInWithAppleButton(.signIn) { request in
          let nonce = AppleNonce.make()
          appleNonce = nonce
          request.requestedScopes = []
          request.nonce = AppleNonce.sha256(nonce)
        } onCompletion: { result in
          let answer = Self.appleAnswer(result, nonce: appleNonce)
          busy = true
          Task { link = await app.linkApple(answer); busy = false }
        }
        .signInWithAppleButtonStyle(scheme == .dark ? .white : .black)
        .frame(height: 48)
        .disabled(busy || !app.online || app.linker == nil)
        .accessibilityIdentifier("more.link_apple")
      }
      if !outAsk {
        Button(S.t("more.sign_out")) { outAsk = true }.buttonStyle(.sandbagSecond).disabled(!app.signedIn).accessibilityIdentifier("more.sign_out")
      } else {
        // Web S19More: the number of changes not sent yet, then Sign out or Cancel.
        CardBox {
          VStack(alignment: .leading, spacing: T.space.snug) {
            if let warn = app.signOutWarning { Text(warn).font(T.body).foregroundStyle(T.p.text).accessibilityIdentifier("more.sign_out_warn") }
            HStack(spacing: T.space.snug) {
              Button(S.t("more.sign_out")) { Task { await app.signOutAccount(); outAsk = false } }
                .buttonStyle(.sandbagSecond).accessibilityIdentifier("more.sign_out_yes")
              Button(S.t("common.cancel")) { outAsk = false }.buttonStyle(.sandbag)
            }
          }
        }
      }
      Text(S.t("delete.none")).font(T.small).foregroundStyle(T.p.secondText)
    }
  }

  private func row(_ a: String, _ b: String) -> some View {
    HStack { Text(a).font(T.body).foregroundStyle(T.p.text); Spacer(); Text(b).font(T.bodyBold).foregroundStyle(T.p.text) }
  }
}

/// "Save a copy": a file with the validated records, private fields and photos. The private data is listed first.
struct SaveCopyScreen: View {
  @Environment(AppModel.self) private var app
  @Environment(Nav.self) private var nav
  @State private var url: URL?
  @State private var failed = false

  var body: some View {
    ScreenFrame(title: S.t("more.copy"), close: { nav.close() }, closeLabel: S.t("common.back")) {
      Text(S.t("more.copy_holds")).font(T.body).foregroundStyle(T.p.text)
      CardBox {
        VStack(alignment: .leading, spacing: T.space.tight) {
          Text(S.t("more.copy_page", ["state": S.t(app.page == nil ? "more.copy_none" : "more.copy_included")])).font(T.small).foregroundStyle(T.p.text)
          Text(S.t("more.copy_letter", ["state": S.t(app.letter == nil ? "more.copy_none" : "more.copy_included")])).font(T.small).foregroundStyle(T.p.text)
          Text(S.t("more.copy_photos", ["n": app.photos.count, "size": app.bytesKeptText])).font(T.small).foregroundStyle(T.p.text)
        }
      }
      if failed { ErrorLine(text: S.t("export.failed")) }
      if let url {
        Label { Text(S.t("export.ready")) } icon: { SymbolIcon(T.icon.ready) }.font(T.bodyBold).foregroundStyle(T.p.ok)
        ShareLink(item: url) { Label { Text(url.lastPathComponent) } icon: { SymbolIcon(T.icon.share) }.lineLimit(1) }.buttonStyle(.sandbagSecond)
        Text(S.t("export.leaves")).font(T.small).foregroundStyle(T.p.secondText)
      } else {
        Button(S.t("export.make")) {
          app.log("save_copy_start", ["ok": .word("1")])
          url = app.makeArchive()
          failed = url == nil
          app.log("save_copy_end", ["ok": .word(url == nil ? "0" : "1")])
        }
        .buttonStyle(.sandbag)
      }
    }
  }
}

/// S19 "Open a saved copy" (16.A8): pick the file; a good copy waits as an older list until the person picks.
struct RestoreScreen: View {
  @Environment(AppModel.self) private var app
  @Environment(Nav.self) private var nav
  @State private var picking = false
  @State private var error: String?
  @State private var ready: (key: String, date: String, n: Int)?

  var body: some View {
    ScreenFrame(title: S.t("more.restore"), close: { nav.close() }, closeLabel: S.t("common.back")) {
      if let ready {
        Text(S.t("restore.ready", ["date": Dates.medium(ready.date), "n": ready.n])).font(T.body).foregroundStyle(T.p.text)
          .accessibilityIdentifier("restore.ready")
        OpenOlderButtons(key: ready.key, cancel: S.t("restore.keep"))
      } else {
        if let error { ErrorLine(text: error).accessibilityIdentifier("restore.error") }
        Button(S.t("more.restore")) { picking = true }.buttonStyle(.sandbag)
      }
    }
    .fileImporter(isPresented: $picking, allowedContentTypes: [.json]) { r in
      guard case let .success(url) = r else { return }
      let scoped = url.startAccessingSecurityScopedResource()
      defer { if scoped { url.stopAccessingSecurityScopedResource() } }
      switch app.restore(from: url) {
      case let .ready(key, madeOn, n): error = nil; ready = (key, madeOn, n)
      case .failed(.tooBig): error = S.t("restore.too_big")
      case .failed(.bad): error = S.t("restore.bad")
      }
    }
  }
}

/// S19 "Older lists": the lists kept on this device. Opening one keeps the list in use as an older list.
struct OlderListsScreen: View {
  @Environment(AppModel.self) private var app
  @Environment(Nav.self) private var nav
  @State private var rows: [AppModel.OlderList] = []
  @State private var picked: AppModel.OlderList?

  var body: some View {
    ScreenFrame(title: S.t("more.older"), close: { nav.close() }, closeLabel: S.t("common.back")) {
      if let picked {
        Text(row(picked)).font(T.bodyBold).foregroundStyle(T.p.text)
        OpenOlderButtons(key: picked.key, cancel: S.t("common.cancel")) { self.picked = nil }
      } else if rows.isEmpty {
        Text(S.t("more.copy_none")).font(T.small).foregroundStyle(T.p.secondText)
      } else {
        ForEach(rows) { r in
          Button { picked = r } label: {
            HStack { Text(row(r)).font(T.body).foregroundStyle(T.p.text); Spacer(); SymbolIcon(T.icon.chevronRight).foregroundStyle(T.p.link) }.frame(minHeight: T.size.touch)
          }
          .buttonStyle(.plain).accessibilityIdentifier("older.\(r.key)")
        }
      }
    }
    .onAppear { rows = app.olderLists() }
  }

  private func row(_ r: AppModel.OlderList) -> String { S.t("more.older_row", ["date": Dates.medium(r.date), "n": r.items]) }
}

/// "Open this copy" and the way back, under the line that says the list in use is kept as an older list.
struct OpenOlderButtons: View {
  @Environment(AppModel.self) private var app
  @Environment(Nav.self) private var nav
  let key: String
  let cancel: String
  var onCancel: (() -> Void)?
  @State private var failed = false

  var body: some View {
    Text(S.t("restore.kept")).font(T.small).foregroundStyle(T.p.secondText)
    if failed { ErrorLine(text: S.t("restore.bad")) }
    Button(S.t("restore.open")) {
      if app.openOlderList(key) { nav.close(); nav.tab = .list; nav.listPath = [] } else { failed = true }
    }
    .buttonStyle(.sandbag).accessibilityIdentifier("restore.open")
    Button(cancel) { if let onCancel { onCancel() } else { nav.close() } }.buttonStyle(.sandbagSecond)
  }
}

/// A typed rule: "Add a limit by hand" and "Add a date by hand". The card has no quote and is marked "Typed by you".
struct TypedRuleSheet: View {
  @Environment(AppModel.self) private var app
  @Environment(Nav.self) private var nav
  let kind: String
  @State private var title = ""
  @State private var amount = ""
  @State private var date = ""
  @State private var task: String? = "proof_of_loss"
  @State private var error: String?

  var body: some View {
    ScreenFrame(title: kind == "deadline" ? S.t("policy.add_date") : S.t("policy.add_limit"), close: { nav.close() }, closeLabel: S.t("common.cancel")) {
      HintField(label: S.t("item.name"), hint: S.t(kind == "deadline" ? "card.task_proof_of_loss" : "policy.limit_hint"), text: $title).pointTarget("rule.name")
      if kind == "deadline" {
        ChoiceRow(label: S.t("card.due_what"), options: [("proof_of_loss", S.t("card.task_proof_of_loss")), ("inventory", S.t("card.task_inventory")), ("repair", S.t("card.task_repair")), ("other", S.t("card.task_other"))], selection: $task)
        HintField(label: S.t("card.exact"), hint: Dates.example(daysFromToday: 30), text: $date, error: error)
      } else {
        HintField(label: S.t("card.amount"), hint: "1500.00", text: $amount, error: error, keyboard: .decimalPad)
      }
      MainButton(title: S.t("line.add"), id: "rule.add", why: title.trimmingCharacters(in: .whitespaces).isEmpty ? S.t("item.name_error") : nil, fix: .point("rule.name")) { add() }
    }
  }

  private func add() {
    error = nil
    if kind == "deadline" {
      guard DueDates.isRealDate(date) else { error = S.t("common.real_date"); return }
      if let c = app.addTypedCard(kind: "deadline", title: title, task: task, exactDate: date) { nav.close(); nav.tab = .policy; nav.policyPath = [c.id] }
    } else {
      guard let m = Money.parseOrNil(amount, places: app.places, max: Money.claimMax) else { error = S.t("item.price_error"); return }
      if let c = app.addTypedCard(kind: "sub_limit", title: title, amountMinor: m) { nav.close(); nav.tab = .policy; nav.policyPath = [c.id] }
    }
  }
}
