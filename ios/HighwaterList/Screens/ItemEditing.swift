import HighwaterLogic
import SwiftUI

/// A category menu with the shared words ("Clothing and shoes").
struct CategoryMenu: View {
  @Environment(AppModel.self) private var app
  @Binding var category: String

  var body: some View {
    Menu {
      ForEach(Categories.all, id: \.self) { c in Button(app.labels.category[c] ?? c) { category = c } }
    } label: {
      HStack(spacing: T.space.snug) {
        Image(systemName: T.icon.category[category] ?? T.icon.fallbackItem).foregroundStyle(T.p.main)
        Text(app.labels.category[category] ?? category).font(T.smallBold).foregroundStyle(T.p.text)
        Image(systemName: T.icon.chevronDown).font(T.glyph.dropdown).foregroundStyle(T.p.main)
      }
      .padding(.horizontal, T.space.menu).frame(minHeight: T.size.touch)
      .background(RoundedRectangle(cornerRadius: T.radius.control).fill(T.p.raised))
    }
    .accessibilityLabel("\(S.t("item.category")): \(app.labels.category[category] ?? category)")
  }
}

/// A count with minus and plus buttons, each 44 points.
struct QtyStepper: View {
  @Binding var qty: Int
  var range = 1...999

  var body: some View {
    HStack(spacing: T.space.tight) {
      Button { qty = max(range.lowerBound, qty - 1) } label: { Image(systemName: T.icon.minus).frame(width: T.size.touch, height: T.size.touch) }
        .accessibilityLabel("Fewer")
      Text("\(qty)").font(T.moneyBody).foregroundStyle(T.p.text).frame(minWidth: T.size.qtyLabel)
      Button { qty = min(range.upperBound, qty + 1) } label: { Image(systemName: T.icon.plus).frame(width: T.size.touch, height: T.size.touch) }
        .accessibilityLabel(S.t("tab.more"))
    }
    .foregroundStyle(T.p.main)
    .background(RoundedRectangle(cornerRadius: T.radius.control).fill(T.p.raised))
  }
}

/// The review form of S5 step 3 and S6: each proposed row has a name, a quantity, a category, and Keep or Drop.
/// "Keep all" and "Drop all" are at the bottom. The first Keep asks what happened (Damaged, Destroyed, Missing).
struct ProposalReview: View {
  @Environment(AppModel.self) private var app
  var ids: [String]
  var showAge = false
  var done: () -> Void
  @State private var asking: [String]?

  private var rows: [Item] { ids.compactMap(app.item).filter { !$0.confirmed } }

  var body: some View {
    VStack(alignment: .leading, spacing: T.gap) {
      if rows.isEmpty {
        Text("All rows are settled.").font(T.small).foregroundStyle(T.p.secondText)  // words-ok: no key
      }
      ForEach(rows) { r in rowView(r) }
      if rows.count > 1 {
        HStack(spacing: T.gap) {
          Button(S.t("photo.keep_all")) { asking = rows.map(\.id) }.buttonStyle(.sandbag)
          Button(S.t("photo.drop_all")) { app.drop(rows.map(\.id)) }.buttonStyle(.sandbagDanger)
        }
      }
      Button(S.t("common.done"), action: done).buttonStyle(.sandbagSecond)
    }
    .sheet(item: Binding(get: { asking.map { Asking(ids: $0) } }, set: { if $0 == nil { asking = nil } })) { a in
      DamageChoiceSheet { state in
        app.keep(a.ids, damage: state)
        asking = nil
      }
    }
  }

  private struct Asking: Identifiable {
    var ids: [String]
    var id: String { ids.joined() }
  }

  private func rowView(_ r: Item) -> some View {
    CardBox {
      VStack(alignment: .leading, spacing: T.pad) {
        HStack {
          TextField("", text: Binding(get: { app.item(r.id)?.name ?? "" }, set: { var x = app.item(r.id) ?? r; x.name = $0; save(x) }),
                    prompt: Text(S.t("item.name")).foregroundStyle(T.p.secondText))
            .font(T.bodyBold).foregroundStyle(T.p.text)
          if let side = AppModel.chip(for: r.source) { SourceChip(side: side) }
        }
        HStack(spacing: T.gap) {
          QtyStepper(qty: Binding(get: { app.item(r.id)?.qty ?? 1 }, set: { var x = app.item(r.id) ?? r; x.qty = $0; save(x) }))
          CategoryMenu(category: Binding(get: { app.item(r.id)?.category ?? "other" }, set: { var x = app.item(r.id) ?? r; x.category = $0; save(x) }))
        }
        if showAge {
          FieldBox(label: S.t("line.age")) {
            TextField("", text: Binding(get: { app.item(r.id)?.ageYears.map(String.init) ?? "" },
                                        set: { var x = app.item(r.id) ?? r; x.ageYears = Int($0.filter(\.isNumber).prefix(2)); save(x) }),
                      prompt: Text("0 to 99").foregroundStyle(T.p.secondText)).keyboardType(.numberPad)
          }
        }
        if !r.originalWords.isEmpty {
          Text("\(S.t("line.original")): \(r.originalWords)").font(T.small).foregroundStyle(T.p.secondText)
        }
        HStack(spacing: T.gap) {
          Button(S.t("common.keep")) { asking = [r.id] }.buttonStyle(.sandbag)
          Button(S.t("common.drop")) { app.drop([r.id]) }.buttonStyle(.sandbagSecond)
        }
      }
    }
  }

  private func save(_ x: Item) {
    var y = x
    y.name = String(y.name.prefix(80))
    if y.name.trimmingCharacters(in: .whitespaces).isEmpty { y.name = " " }
    app.commit([("item", y.id, y)])
  }
}
