import HighwaterLogic
import SwiftUI

/// S12 Your page: the personal facts, kept on the device. On iPhone the page is typed (no image input on the device
/// model). Every value that a model filled would carry a "check me" mark; this screen has none to clear, so it keeps
/// the line "This page never leaves this device." fixed at the top.
struct PageScreen: View {
  @Environment(AppModel.self) private var app
  @Environment(Nav.self) private var nav
  @State private var draft = PersonalPage(updatedAt: Dates.stamp())
  @FocusState private var nameFocused: Bool
  @State private var limitText = ""
  @State private var deductibleText = ""
  @State private var startText = ""
  @State private var endText = ""
  @State private var errors: FieldErrors = [:]
  @State private var confirmBack = false
  @State private var original = PersonalPage(updatedAt: "")

  private var dirty: Bool { draft != original || limitText != money(original.contentsLimitMinor) || deductibleText != money(original.deductibleMinor) || startText != (original.periodStart ?? "") || endText != (original.periodEnd ?? "") }
  private func money(_ m: Int?) -> String { m.map { Money.plainAmount($0, places: app.places) } ?? "" }

  var body: some View {
    ScreenFrame(title: S.t("page.title"), close: { if dirty { confirmBack = true } else { nav.close() } }, closeLabel: S.t("common.back")) {
      Label { Text(S.t("page.never")) } icon: { SymbolIcon(T.icon.lockFilled) }.font(T.smallBold).foregroundStyle(T.p.ok)
      Text(S.t("page.type_it")).font(T.bodyBold).foregroundStyle(T.p.text)
      ReadModelCard(model: app.gateState, cloudCanRead: false) { nameFocused = true }
      FieldBox(label: S.t("page.name"), error: nil) {
        TextField("", text: $draft.insuredName, prompt: Text(S.t("page.name_hint")).foregroundStyle(T.p.secondText))
          .textInputAutocapitalization(.sentences)
          .focused($nameFocused)
      }
      HintField(label: S.t("page.address"), hint: "Street, town", text: $draft.address)
      HintField(label: S.t("page.policy_number"), hint: S.t("page.policy_number_hint"), text: $draft.policyNumber, error: nil, capitalization: .characters)
      HintField(label: S.t("page.claim_number"), hint: S.t("page.claim_number_hint"), text: $draft.claimNumber, capitalization: .characters)
      HintField(label: S.t("page.contents_limit"), hint: "50000.00", text: $limitText, error: errors["limit"], keyboard: .decimalPad)
      HintField(label: S.t("page.deductible"), hint: "1000.00", text: $deductibleText, error: errors["deductible"], keyboard: .decimalPad)
      HintField(label: S.t("page.start"), hint: Dates.example(daysFromToday: -180), text: $startText, error: errors["start"])
      HintField(label: S.t("page.end"), hint: Dates.example(daysFromToday: 185), text: $endText, error: errors["end"])
      Button(S.t("common.save")) { save() }.buttonStyle(.sandbag)
    }
    .onAppear {
      if let p = app.page { draft = p; original = p }
      limitText = money(draft.contentsLimitMinor)
      deductibleText = money(draft.deductibleMinor)
      startText = draft.periodStart ?? ""
      endText = draft.periodEnd ?? ""
      if app.page == nil { original = draft }
    }
    .alert(S.t("item.unsaved"), isPresented: $confirmBack) {
      Button(S.t("common.save")) { save() }
      Button(S.t("common.discard"), role: .destructive) { nav.close() }
      Button(S.t("common.keep_editing"), role: .cancel) {}
    }
  }

  private func save() {
    var e: FieldErrors = [:]
    var d = draft
    func parse(_ t: String, key: String, allowZero: Bool) -> Int? {
      let s = t.trimmingCharacters(in: .whitespaces)
      if s.isEmpty { return nil }
      if allowZero, s.allSatisfy({ "0.,".contains($0) }) { return 0 }
      if let v = Money.parseOrNil(s, places: app.places, max: Money.claimMax) { return v }
      e[key] = S.t("page.places_error", ["n": app.places])
      return nil
    }
    d.contentsLimitMinor = parse(limitText, key: "limit", allowZero: false)
    d.deductibleMinor = parse(deductibleText, key: "deductible", allowZero: true)
    d.periodStart = startText.isEmpty ? nil : startText
    d.periodEnd = endText.isEmpty ? nil : endText
    if let s = d.periodStart, !DueDates.isRealDate(s) { e["start"] = S.t("common.real_date") }
    if let s = d.periodEnd, !DueDates.isRealDate(s) { e["end"] = S.t("common.real_date") }
    if let s = d.periodStart, let t = d.periodEnd, DueDates.isRealDate(s), DueDates.isRealDate(t), s >= t { e["end"] = S.t("setup.date_error") }
    for (k, v) in [("insured_name", d.insuredName), ("address", d.address)] where v.count > (k == "address" ? 240 : 120) { e[k] = S.t("common.too_long") }
    errors = e
    guard e.isEmpty else { return }
    if app.savePage(d) { nav.close() }
  }
}
