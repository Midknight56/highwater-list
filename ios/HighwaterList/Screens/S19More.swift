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
  @State private var askEligibility = false
  @State private var askSync = false
  @State private var confirmDelete = false
  @State private var confirmDeleteAgain = false

  var body: some View {
    ScrollView {
      VStack(alignment: .leading, spacing: T.gap) {
        Text(S.t("tab.more")).font(T.title).foregroundStyle(T.p.text)
        link(S.t("more.model"), app.gateState == .ready ? "Ready" : "Not ready", icon: T.icon.model) { nav.sheet = .gate }  // words-ok: no key
        CardBox {
          VStack(alignment: .leading, spacing: T.pad) {
            PalSwitch(title: S.t("more.cloud"), line: app.cloudReason ?? (app.consent.cloudHelpOn ? nil : "Off. No model call leaves this device."),  // words-ok: no key
                      on: Binding(get: { app.consent.cloudHelpOn }, set: { cloud($0) }))
            if app.consent.cloudHelpOn || app.consent.cloudHelpOn == false {
              Text("Models: \((app.ai.light + app.ai.heavy).joined(separator: ", "))").font(T.moneyFine).foregroundStyle(T.p.secondText)  // words-ok: no key
              Text(S.t("more.cloud_off")).font(T.small).foregroundStyle(T.p.secondText)
            }
            Button(S.t("up.title")) { nav.sheet = .preview }.buttonStyle(.sandbagSecond)
            if !app.consent.textFeatures.isEmpty { Button(S.t("more.ask_again")) { app.revokeTextSkips() }.buttonStyle(.sandbagSecond) }
          }
        }
        CardBox {
          PalSwitch(title: S.t("more.sync"), line: "Off keeps rows on this device. Nothing is written to your account.",  // words-ok: no key
                    on: Binding(get: { app.consent.syncOn }, set: { if $0 { askSync = true } else { app.setSync(false) } }))
        }
        link(S.t("more.ledger"), "Which side answered", icon: T.icon.ledger) { nav.sheet = .ledger }  // words-ok: no key
        link(S.t("more.claim"), app.claim.map { Dates.medium($0.lossDate) } ?? "", icon: T.icon.claim) { nav.sheet = .claimDetails }
        link(S.t("more.account"), app.syncWords, icon: T.icon.account) { nav.sheet = .account }
        link(S.t("more.copy"), S.t("more.copy_line"), icon: T.icon.saveCopy) { nav.sheet = .saveCopy }
        VStack(alignment: .leading, spacing: T.space.tight) {
          Button(S.t("more.walkthrough")) { app.loadWalkthrough() }.buttonStyle(.sandbagSecond).disabled(app.claim != nil)
          if app.claim != nil { Text("The walkthrough loads only into an empty list.").font(T.small).foregroundStyle(T.p.secondText) }  // words-ok: no key
        }
        Button(S.t("more.delete")) { confirmDelete = true }.buttonStyle(.sandbagDanger)
        link(S.t("more.about"), S.t("about.version", ["v": Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "0.1"]), icon: T.icon.about) { nav.sheet = .about }
      }
      .padding(.horizontal, T.edge)
      .padding(.bottom, T.edge)
    }
    .background(T.p.background)
    .sheet(isPresented: $askEligibility) { EligibilitySheet { askEligibility = false }.environment(app) }
    .sheet(isPresented: $askSync) { SyncSheet { askSync = false }.environment(app) }
    .alert(S.t("delete.step1"), isPresented: $confirmDelete) {
      Button(S.t("common.next"), role: .destructive) { confirmDeleteAgain = true }
      Button(S.t("common.cancel"), role: .cancel) {}
    } message: { Text(S.t("delete.scope_local", ["items": app.items.count, "photos": app.photos.count])) }
    .alert(S.t("delete.step1"), isPresented: $confirmDeleteAgain) {
      Button(S.t("delete.go"), role: .destructive) { app.deleteAllData(); nav.tab = .list }
      Button(S.t("common.keep"), role: .cancel) {}
    } message: { Text("This is the last step.") }  // words-ok: no key
  }

  private func cloud(_ on: Bool) {
    if on, app.consent.adult != "yes" || app.consent.currentCountry == nil { askEligibility = true } else { app.setCloudHelp(on) }
  }

  private func link(_ title: String, _ sub: String, icon: String, _ action: @escaping () -> Void) -> some View {
    Button(action: action) {
      HStack(spacing: T.gap) {
        Image(systemName: icon).font(T.glyph.rowIcon).foregroundStyle(T.p.main).frame(width: T.size.iconColumn)
        VStack(alignment: .leading, spacing: T.space.hair) {
          Text(title).font(T.bodyBold).foregroundStyle(T.p.text)
          Text(sub).font(T.small).foregroundStyle(T.p.secondText)
        }
        Spacer()
        Image(systemName: T.icon.chevronRight).foregroundStyle(T.p.main)
      }
      .padding(T.gap).frame(minHeight: T.size.listRow)
      .background(RoundedRectangle(cornerRadius: T.radius.card).fill(T.p.surface))
      .overlay(RoundedRectangle(cornerRadius: T.radius.card).stroke(T.p.line))
    }
    .buttonStyle(.plain)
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
      Text("Two questions first. Your answers stay on this device.").font(T.body).foregroundStyle(T.p.text)  // words-ok: no key
      ChoiceRow(label: S.t("up.adult"), options: [(true, S.t("common.yes")), (false, S.t("common.no"))], selection: $adult)
      CountryMenu(country: $country)
      if adult == false { ErrorLine(text: S.t("more.cloud_reason_age")) }
      if let c = country, !app.cloudCountries.contains(c) { ErrorLine(text: S.t("more.cloud_reason_country")) }
      Button(S.t("up.continue")) {
        app.answerEligibility(adult: adult == true, country: country)
        if adult == true, let c = country, app.cloudCountries.contains(c) { app.setCloudHelp(true) }
        done()
      }
      .buttonStyle(.sandbag).disabled(adult == nil || country == nil)
    }
    .onAppear { country = app.consent.currentCountry; adult = app.consent.adult == "yes" ? true : (app.consent.adult == "no" ? false : nil) }
  }
}

/// The first time sync is enabled: the categories and a sample of the person's own rows.
struct SyncSheet: View {
  @Environment(AppModel.self) private var app
  var done: () -> Void

  var body: some View {
    ScreenFrame(title: S.t("more.sync"), close: done, closeLabel: S.t("common.cancel")) {
      Text(S.t("more.sync_on_line")).font(T.body).foregroundStyle(T.p.text)
      SectionTitle(S.t("up.title"))
      CardBox {
        VStack(alignment: .leading, spacing: T.space.tight) {
          Text("The claim, \(counted(app.rooms.count, "room")), \(counted(app.items.count, "item")), \(counted(app.cards.count, "rule card")), job status").font(T.small).foregroundStyle(T.p.text)  // words-ok: no key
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
        ChipView(text: app.signalWords, kind: app.online ? .plain : .waiting, icon: app.online ? "wifi" : "wifi.slash")
        ChipView(text: app.syncWords, kind: .plain, icon: T.icon.sync)
      }
      Text(app.online ? "You have signal." : "No signal. Everything on this device keeps working.").font(T.body).foregroundStyle(T.p.text)  // words-ok: no key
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
      HintField(label: S.t("setup.date"), hint: "2026-10-28", text: $date, error: error)
      ChoiceRow(label: S.t("setup.cause"), options: [("hurricane", "Hurricane"), ("flood", "Flood"), ("wind", "Wind"), ("fire", "Fire"), ("other", "Other")], selection: $cause)
      ChoiceRow(label: S.t("setup.home"), options: [("house", "House"), ("apartment", "Apartment"), ("other", "Other")], selection: $home)
      if let c = app.claim { Text("Money: \(c.currency), \(c.currencyPlaces) decimal places").font(T.small).foregroundStyle(T.p.secondText) }  // words-ok: no key
      Button(S.t("common.save")) { save() }.buttonStyle(.sandbag)
    }
    .onAppear { date = app.claim?.lossDate ?? ""; cause = app.claim?.cause; home = app.claim?.homeKind }
    .alert(S.t("setup.date"), isPresented: $confirm) {
      Button(S.t("more.confirm")) { apply() }
      Button(S.t("common.cancel"), role: .cancel) {}
    } message: {
      Text(app.dueChange(newLossDate: date).map { "\($0.title): \($0.before) to \($0.after)" }.joined(separator: "\n"))
    }
  }

  private func save() {
    guard app.claimErrors(lossDate: date, currency: app.currency, places: app.places).isEmpty else { error = S.t("setup.date_error"); return }
    error = nil
    if date != app.claim?.lossDate, !app.dueChange(newLossDate: date).isEmpty { confirm = true } else { apply() }
  }

  private func apply() { if app.updateClaim(lossDate: date, cause: cause ?? "other", homeKind: home ?? "other") { nav.close() } }
}

/// Account: provider, sync state, pending local work. Sign in with Google and Apple come with the Firebase setup.
struct AccountScreen: View {
  @Environment(AppModel.self) private var app
  @Environment(Nav.self) private var nav

  var body: some View {
    ScreenFrame(title: S.t("more.account"), close: { nav.close() }, closeLabel: S.t("common.back")) {
      CardBox {
        VStack(alignment: .leading, spacing: T.space.snug) {
          row("Sign in", app.signedIn ? S.t("more.anonymous") : S.t("more.not_signed"))  // words-ok: no key
          row(S.t("up.tab_sync"), app.consent.syncOn ? "On" : "Off")
          row(S.t("chip.status"), app.syncWords)
          row(S.t("ledger.on_phone"), String(app.pendingSync + app.jobs.filter(\.isLive).count))
        }
      }
      Text("Link Google and Sign in with Apple are added when the cloud account is set up. Until then your list is saved on this iPhone.").font(T.small).foregroundStyle(T.p.secondText)  // words-ok: no key
      Button(S.t("more.link_google")) {}.buttonStyle(.sandboxDisabled)
      Button("Sign in with Apple") {}.buttonStyle(.sandboxDisabled)  // words-ok: no key
      Button(S.t("more.sign_out")) { app.signedIn = false; app.log("sign_out_end", ["ok": .word("1")]) }.buttonStyle(.sandbagSecond).disabled(!app.signedIn)
      Text("Deletion: none in progress").font(T.small).foregroundStyle(T.p.secondText)  // words-ok: no key
    }
  }

  private func row(_ a: String, _ b: String) -> some View {
    HStack { Text(a).font(T.body).foregroundStyle(T.p.text); Spacer(); Text(b).font(T.bodyBold).foregroundStyle(T.p.text) }
  }
}

extension ButtonStyle where Self == SandbagButtonStyle {
  static var sandboxDisabled: SandbagButtonStyle { SandbagButtonStyle(kind: .second) }
}

/// "Save a copy": a file with the validated records, private fields and photos. The private data is listed first.
struct SaveCopyScreen: View {
  @Environment(AppModel.self) private var app
  @Environment(Nav.self) private var nav
  @State private var url: URL?
  @State private var failed = false

  var body: some View {
    ScreenFrame(title: S.t("more.copy"), close: { nav.close() }, closeLabel: S.t("common.back")) {
      Text("The copy holds your list and also private data:").font(T.body).foregroundStyle(T.p.text)  // words-ok: no key
      CardBox {
        VStack(alignment: .leading, spacing: T.space.tight) {
          Text("Your personal policy page: \(app.page == nil ? "none" : "included")").font(T.small).foregroundStyle(T.p.text)  // words-ok: no key
          Text("Your letter: \(app.letter == nil ? "none" : "included")").font(T.small).foregroundStyle(T.p.text)  // words-ok: no key
          Text("Original photos: \(app.photos.count), \(app.bytesKeptText)").font(T.small).foregroundStyle(T.p.text)  // words-ok: no key
        }
      }
      if failed { ErrorLine(text: S.t("export.failed")) }
      if let url {
        Label(S.t("export.ready"), systemImage: T.icon.ready).font(T.bodyBold).foregroundStyle(T.p.deviceChip)
        ShareLink(item: url) { Label(url.lastPathComponent, systemImage: T.icon.share).lineLimit(1) }.buttonStyle(.sandbagSecond)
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
      HintField(label: S.t("item.name"), hint: kind == "deadline" ? "Proof of loss" : "Jewelry limit", text: $title)  // words-ok: no key
      if kind == "deadline" {
        ChoiceRow(label: S.t("card.due_what"), options: [("proof_of_loss", S.t("card.task_proof_of_loss")), ("inventory", S.t("card.task_inventory")), ("repair", S.t("card.task_repair")), ("other", S.t("card.task_other"))], selection: $task)
        HintField(label: S.t("card.exact"), hint: "2027-01-14", text: $date, error: error)
      } else {
        HintField(label: S.t("card.amount"), hint: "1500.00", text: $amount, error: error, keyboard: .decimalPad)
      }
      Button(S.t("line.add")) { add() }.buttonStyle(.sandbag).disabled(title.trimmingCharacters(in: .whitespaces).isEmpty)
    }
  }

  private func add() {
    error = nil
    if kind == "deadline" {
      guard DueDates.isRealDate(date) else { error = "Type a real date"; return }  // words-ok: no key
      if let c = app.addTypedCard(kind: "deadline", title: title, task: task, exactDate: date) { nav.close(); nav.tab = .policy; nav.policyPath = [c.id] }
    } else {
      guard let m = Money.parseOrNil(amount, places: app.places, max: Money.claimMax) else { error = S.t("item.price_error"); return }
      if let c = app.addTypedCard(kind: "sub_limit", title: title, amountMinor: m) { nav.close(); nav.tab = .policy; nav.policyPath = [c.id] }
    }
  }
}
