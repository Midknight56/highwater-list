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
        VStack(alignment: .leading, spacing: 2) {
          Text(title).font(T.bodyBold).foregroundStyle(T.p.text)
          if let line { Text(line).font(T.small).foregroundStyle(T.p.secondText).multilineTextAlignment(.leading) }
        }
        Spacer(minLength: T.pad)
        ZStack(alignment: on ? .trailing : .leading) {
          Capsule().fill(on ? T.p.deviceChip : T.p.raised).frame(width: 52, height: 32)
          Circle().fill(on ? T.p.deviceChipText : T.p.text).frame(width: 24, height: 24).padding(4)
        }
        Text(on ? "On" : "Off").font(T.smallBold).foregroundStyle(T.p.text).frame(width: 28)
      }
      .frame(minHeight: 52)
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
        Text("More").font(T.title).foregroundStyle(T.p.text)
        link("On device model", app.gateState == .ready ? "Ready" : "Not ready", icon: "cpu") { nav.sheet = .gate }
        CardBox {
          VStack(alignment: .leading, spacing: T.pad) {
            PalSwitch(title: "Cloud help", line: app.cloudReason ?? (app.consent.cloudHelpOn ? nil : "Off. No model call leaves this device."),
                      on: Binding(get: { app.consent.cloudHelpOn }, set: { cloud($0) }))
            if app.consent.cloudHelpOn || app.consent.cloudHelpOn == false {
              Text("Models: \((app.ai.light + app.ai.heavy).joined(separator: ", "))").font(T.money(12)).foregroundStyle(T.p.secondText)
              Text("Your list still syncs. Turn off Sync my list to keep it here.").font(T.small).foregroundStyle(T.p.secondText)
            }
            Button("What goes up") { nav.sheet = .preview }.buttonStyle(.sandbagSecond)
            if !app.consent.textFeatures.isEmpty { Button("Ask again before text sends") { app.revokeTextSkips() }.buttonStyle(.sandbagSecond) }
          }
        }
        CardBox {
          PalSwitch(title: "Sync my list", line: "Off keeps rows on this device. Nothing is written to your account.",
                    on: Binding(get: { app.consent.syncOn }, set: { if $0 { askSync = true } else { app.setSync(false) } }))
        }
        link("Ledger", "Which side answered", icon: "list.bullet.clipboard") { nav.sheet = .ledger }
        link("Claim details", app.claim.map { Dates.medium($0.lossDate) } ?? "", icon: "house") { nav.sheet = .claimDetails }
        link("Account", app.syncWords, icon: "person.crop.circle") { nav.sheet = .account }
        link("Save a copy", "A file you keep", icon: "externaldrive") { nav.sheet = .saveCopy }
        VStack(alignment: .leading, spacing: 4) {
          Button("Walkthrough claim") { app.loadWalkthrough() }.buttonStyle(.sandbagSecond).disabled(app.claim != nil)
          if app.claim != nil { Text("The walkthrough loads only into an empty list.").font(T.small).foregroundStyle(T.p.secondText) }
        }
        Button("Delete my data") { confirmDelete = true }.buttonStyle(.sandbagDanger)
        link("About", "Version \(Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "0.1")", icon: "info.circle") { nav.sheet = .about }
      }
      .padding(.horizontal, T.edge)
      .padding(.bottom, T.edge)
    }
    .background(T.p.background)
    .sheet(isPresented: $askEligibility) { EligibilitySheet { askEligibility = false }.environment(app) }
    .sheet(isPresented: $askSync) { SyncSheet { askSync = false }.environment(app) }
    .alert("Delete my data?", isPresented: $confirmDelete) {
      Button("Go on", role: .destructive) { confirmDeleteAgain = true }
      Button("Cancel", role: .cancel) {}
    } message: { Text("This removes your list, photos, personal page and settings from this iPhone. It cannot be undone.") }
    .alert("Delete everything?", isPresented: $confirmDeleteAgain) {
      Button("Delete everything", role: .destructive) { app.deleteAllData(); nav.tab = .list }
      Button("Keep my data", role: .cancel) {}
    } message: { Text("This is the last step.") }
  }

  private func cloud(_ on: Bool) {
    if on, app.consent.adult != "yes" || app.consent.currentCountry == nil { askEligibility = true } else { app.setCloudHelp(on) }
  }

  private func link(_ title: String, _ sub: String, icon: String, _ action: @escaping () -> Void) -> some View {
    Button(action: action) {
      HStack(spacing: T.gap) {
        Image(systemName: icon).font(.system(size: 20)).foregroundStyle(T.p.main).frame(width: 28)
        VStack(alignment: .leading, spacing: 2) {
          Text(title).font(T.bodyBold).foregroundStyle(T.p.text)
          Text(sub).font(T.small).foregroundStyle(T.p.secondText)
        }
        Spacer()
        Image(systemName: "chevron.right").foregroundStyle(T.p.main)
      }
      .padding(T.gap).frame(minHeight: 56)
      .background(RoundedRectangle(cornerRadius: T.corner).fill(T.p.surface))
      .overlay(RoundedRectangle(cornerRadius: T.corner).stroke(T.p.line))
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
    ScreenFrame(title: "Cloud help", close: done, closeLabel: "Cancel") {
      Text("Two questions first. Your answers stay on this device.").font(T.body).foregroundStyle(T.p.text)
      ChoiceRow(label: "Are you 18 or older?", options: [(true, "Yes"), (false, "No")], selection: $adult)
      CountryMenu(country: $country)
      if adult == false { ErrorLine(text: "Cloud help is for people 18 or older. Everything on this device still works.") }
      if let c = country, !app.cloudCountries.contains(c) { ErrorLine(text: "Not offered in \(AppModel.countryName(c)). Everything on this device still works.") }
      Button("Turn on cloud help") {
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
    ScreenFrame(title: "Sync my list", close: done, closeLabel: "Cancel") {
      Text("These rows are stored in your account. Photos and your personal policy page are not included.").font(T.body).foregroundStyle(T.p.text)
      SectionTitle("What would be sent")
      CardBox {
        VStack(alignment: .leading, spacing: 4) {
          Text("The claim, \(counted(app.rooms.count, "room")), \(counted(app.items.count, "item")), \(counted(app.cards.count, "rule card")), job status").font(T.small).foregroundStyle(T.p.text)
          ForEach(app.items.prefix(3)) { i in Text("\(i.name), x\(i.qty)").font(T.money(13)).foregroundStyle(T.p.secondText) }
        }
      }
      Button("Enable sync") { app.setSync(true); done() }.buttonStyle(.sandbag)
      Button("Keep local") { done() }.buttonStyle(.sandbagSecond)
    }
  }
}

/// Status of the top bar at narrow widths: the signal and the sync, with a way into the ledger.
struct StatusSheet: View {
  @Environment(AppModel.self) private var app
  @Environment(Nav.self) private var nav

  var body: some View {
    ScreenFrame(title: "Status", close: { nav.close() }) {
      HStack(spacing: T.gap) {
        ChipView(text: app.signalWords, kind: app.online ? .plain : .waiting, icon: app.online ? "wifi" : "wifi.slash")
        ChipView(text: app.syncWords, kind: .plain, icon: "arrow.triangle.2.circlepath")
      }
      Text(app.online ? "You have signal." : "No signal. Everything on this device keeps working.").font(T.body).foregroundStyle(T.p.text)
      Button("Open the ledger") { nav.sheet = .ledger }.buttonStyle(.sandbag)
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
    ScreenFrame(title: "Claim details", close: { nav.close() }, closeLabel: "Back") {
      HintField(label: "Date of loss (YYYY-MM-DD)", hint: "2026-10-28", text: $date, error: error)
      ChoiceRow(label: "What happened", options: [("hurricane", "Hurricane"), ("flood", "Flood"), ("wind", "Wind"), ("fire", "Fire"), ("other", "Other")], selection: $cause)
      ChoiceRow(label: "Home", options: [("house", "House"), ("apartment", "Apartment"), ("other", "Other")], selection: $home)
      if let c = app.claim { Text("Money: \(c.currency), \(c.currencyPlaces) decimal places").font(T.small).foregroundStyle(T.p.secondText) }
      Button("Save") { save() }.buttonStyle(.sandbag)
    }
    .onAppear { date = app.claim?.lossDate ?? ""; cause = app.claim?.cause; home = app.claim?.homeKind }
    .alert("Change the date of loss?", isPresented: $confirm) {
      Button("Change it") { apply() }
      Button("Cancel", role: .cancel) {}
    } message: {
      Text(app.dueChange(newLossDate: date).map { "\($0.title): \($0.before) to \($0.after)" }.joined(separator: "\n"))
    }
  }

  private func save() {
    guard app.claimErrors(lossDate: date, currency: app.currency, places: app.places).isEmpty else { error = "Pick a date that is today or earlier"; return }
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
    ScreenFrame(title: "Account", close: { nav.close() }, closeLabel: "Back") {
      CardBox {
        VStack(alignment: .leading, spacing: 6) {
          row("Sign in", app.signedIn ? "Signed in" : "Not signed in")
          row("Sync", app.consent.syncOn ? "On" : "Off")
          row("Status", app.syncWords)
          row("Waiting on this iPhone", String(app.pendingSync + app.jobs.filter(\.isLive).count))
        }
      }
      Text("Link Google and Sign in with Apple are added when the cloud account is set up. Until then your list is saved on this iPhone.").font(T.small).foregroundStyle(T.p.secondText)
      Button("Link Google") {}.buttonStyle(.sandboxDisabled)
      Button("Sign in with Apple") {}.buttonStyle(.sandboxDisabled)
      Button("Sign out") { app.signedIn = false; app.log("sign_out_end", ["ok": .word("1")]) }.buttonStyle(.sandbagSecond).disabled(!app.signedIn)
      Text("Deletion: none in progress").font(T.small).foregroundStyle(T.p.secondText)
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
    ScreenFrame(title: "Save a copy", close: { nav.close() }, closeLabel: "Back") {
      Text("The copy holds your list and also private data:").font(T.body).foregroundStyle(T.p.text)
      CardBox {
        VStack(alignment: .leading, spacing: 4) {
          Text("Your personal policy page: \(app.page == nil ? "none" : "included")").font(T.small).foregroundStyle(T.p.text)
          Text("Your letter: \(app.letter == nil ? "none" : "included")").font(T.small).foregroundStyle(T.p.text)
          Text("Original photos: \(app.photos.count), \(app.bytesKeptText)").font(T.small).foregroundStyle(T.p.text)
        }
      }
      if failed { ErrorLine(text: "Could not make the copy.") }
      if let url {
        Label("File ready", systemImage: "checkmark.circle.fill").font(T.bodyBold).foregroundStyle(T.p.deviceChip)
        ShareLink(item: url) { Label(url.lastPathComponent, systemImage: "square.and.arrow.up").lineLimit(1) }.buttonStyle(.sandbagSecond)
        Text("This file leaves the device when you share it.").font(T.small).foregroundStyle(T.p.secondText)
      } else {
        Button("Make the copy") {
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
    ScreenFrame(title: kind == "deadline" ? "Add a date" : "Add a limit", close: { nav.close() }, closeLabel: "Cancel") {
      HintField(label: "Name", hint: kind == "deadline" ? "Proof of loss" : "Jewelry limit", text: $title)
      if kind == "deadline" {
        ChoiceRow(label: "What is due", options: [("proof_of_loss", "Proof of loss"), ("inventory", "Inventory"), ("repair", "Repair"), ("other", "Other")], selection: $task)
        HintField(label: "Due date (YYYY-MM-DD)", hint: "2027-01-14", text: $date, error: error)
      } else {
        HintField(label: "Amount", hint: "1500.00", text: $amount, error: error, keyboard: .decimalPad)
      }
      Button("Add") { add() }.buttonStyle(.sandbag).disabled(title.trimmingCharacters(in: .whitespaces).isEmpty)
    }
  }

  private func add() {
    error = nil
    if kind == "deadline" {
      guard DueDates.isRealDate(date) else { error = "Type a real date"; return }
      if let c = app.addTypedCard(kind: "deadline", title: title, task: task, exactDate: date) { nav.close(); nav.tab = .policy; nav.policyPath = [c.id] }
    } else {
      guard let m = Money.parseOrNil(amount, places: app.places, max: Money.claimMax) else { error = "Price is more than 0"; return }
      if let c = app.addTypedCard(kind: "sub_limit", title: title, amountMinor: m) { nav.close(); nav.tab = .policy; nav.policyPath = [c.id] }
    }
  }
}
