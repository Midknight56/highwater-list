import HighwaterLogic
import SwiftUI

/// S2 Claim setup: the four facts the rest needs. It scrolls, and "Start my list" stays reachable.
struct SetupScreen: View {
  @Environment(AppModel.self) private var app
  var started: () -> Void

  @State private var year = Calendar.current.component(.year, from: Date())
  @State private var month = Calendar.current.component(.month, from: Date())
  @State private var day = Calendar.current.component(.day, from: Date())
  @State private var cause: String? = "hurricane"
  @State private var currency: String = Setup.defaultCurrency()
  @State private var otherCode = ""
  @State private var otherPlaces = 2
  @State private var home: String? = "house"
  @State private var errors: FieldErrors = [:]

  var body: some View {
    ScreenFrame(title: S.t("setup.title")) {
      FieldBox(label: S.t("setup.date"), error: errors["date"]) { dateRow }
      ChoiceRow(label: S.t("setup.cause"), options: [("hurricane", "Hurricane"), ("flood", "Flood"), ("wind", "Wind"), ("fire", "Fire"), ("other", "Other")], selection: $cause)
      moneyField
      ChoiceRow(label: S.t("setup.home"), options: [("house", "House"), ("apartment", "Apartment"), ("other", "Other")], selection: $home)
      Button(S.t("setup.start"), action: start).buttonStyle(.sandbag).padding(.top, T.gap)
      Button(S.t("more.walkthrough")) { if app.loadWalkthrough() { started() } }.buttonStyle(.sandbagSecond)
    }
    .onAppear {
      let d = DueDates.today(now: Date()).split(separator: "-").compactMap { Int($0) }
      year = d[0]; month = d[1]; day = d[2]
    }
  }

  private var iso: String { String(format: "%04d-%02d-%02d", year, month, day) }

  private var dateRow: some View {
    HStack(spacing: T.pad) {
      Menu {
        ForEach(1...31, id: \.self) { d in Button(String(d)) { day = d } }
      } label: { menuLabel(String(day)) }
      Menu {
        ForEach(1...12, id: \.self) { m in Button(Calendar.current.monthSymbols[m - 1]) { month = m } }
      } label: { menuLabel(Calendar.current.shortMonthSymbols[month - 1]) }
      Menu {
        let now = Calendar.current.component(.year, from: Date())
        ForEach((now - 5...now).reversed(), id: \.self) { y in Button(String(y)) { year = y } }
      } label: { menuLabel(String(year)) }
    }
    .accessibilityElement(children: .contain)
  }

  private func menuLabel(_ s: String) -> some View {
    HStack(spacing: T.space.tight) {
      Text(s).font(T.bodyBold).foregroundStyle(T.p.text)
      Image(systemName: T.icon.chevronDown).font(T.glyph.dropdown).foregroundStyle(T.p.main)
    }
    .padding(.horizontal, T.space.menu).frame(minHeight: T.size.touch)
    .background(RoundedRectangle(cornerRadius: T.radius.control).fill(T.p.raised))
  }

  private var moneyField: some View {
    VStack(alignment: .leading, spacing: T.gap) {
      FieldBox(label: S.t("setup.money"), error: errors["currency"]) {
        Menu {
          ForEach(Setup.listed, id: \.self) { c in Button(c) { currency = c } }
          Button("Other") { currency = "OTHER" }
        } label: {
          HStack {
            Text(currency == "OTHER" ? "Other" : currency).font(T.bodyBold).foregroundStyle(T.p.text)
            Spacer()
            Image(systemName: T.icon.chevronDown).font(T.glyph.dropdown).foregroundStyle(T.p.main)
          }
          .frame(minHeight: T.size.touch)
        }
      }
      if currency == "OTHER" {
        HintField(label: S.t("setup.other_code"), hint: "JPY", text: $otherCode, capitalization: .characters)
        VStack(alignment: .leading, spacing: T.space.snug) {
          ChoiceRow(label: S.t("setup.places"), options: [(0, "0"), (1, "1"), (2, "2"), (3, "3")], selection: Binding(get: { otherPlaces }, set: { otherPlaces = $0 ?? 2 }))
          Text(S.t("setup.example", ["amount": Money.format(123456, currency: otherCode.count == 3 ? otherCode.uppercased() : "USD", places: otherPlaces, locale: Locale(identifier: "en_US"))]))
            .font(T.moneySmall).foregroundStyle(T.p.secondText)
        }
      }
    }
  }

  private var chosenCurrency: (String, Int) {
    if currency == "OTHER" { return (otherCode.uppercased(), otherPlaces) }
    return (currency, Setup.places[currency] ?? 2)
  }

  private func start() {
    let (code, places) = chosenCurrency
    errors = app.claimErrors(lossDate: iso, currency: code, places: places)
    guard errors.isEmpty else { return }
    if app.startClaim(lossDate: iso, cause: cause ?? "hurricane", currency: code, places: places, home: home ?? "house") { started() }
  }
}

/// The currency list of S2 (`shared/tables/currencies.json`), the device's currency first.
enum Setup {
  nonisolated(unsafe) private static let table: [String: Any] = {
    guard let url = Bundle.main.url(forResource: "shared", withExtension: nil)?.appending(path: "tables/currencies.json"),
          let data = try? Data(contentsOf: url), let any = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any] else { return [:] }
    return any
  }()

  static var listed: [String] { (table["listed"] as? [String]) ?? ["CAD", "USD"] }
  static var places: [String: Int] { (table["places"] as? [String: Int]) ?? [:] }

  static func defaultCurrency() -> String {
    let code = Locale.current.currency?.identifier ?? "USD"
    return listed.contains(code) ? code : "USD"
  }
}
