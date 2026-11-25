import HighwaterLogic
import HybridKit
import SwiftUI

/// S8 Check doubles: one pair per card, "Same item" or "Two items". When the two rows hold different prices or notes
/// the card shows both and the person picks one. More than 12 photos: the person picks 12.
struct DoublesScreen: View {
  @Environment(AppModel.self) private var app
  @Environment(Nav.self) private var nav
  @State private var startPairs = -1
  @State private var merged = 0
  @State private var priceFrom: String?
  @State private var noteFrom: String?
  @State private var picked: Set<String> = []

  var body: some View {
    ScreenFrame(title: S.t("list.check_doubles"), close: { finish() }, closeLabel: S.t("common.done")) {
      let pairs = app.pairs
      MergeUndoLine()
      if pairs.isEmpty {
        EmptyStateView(picture: { RoomScene() }, line: S.t("doubles.empty"), button: S.t("common.done")) { finish() }
      } else if let (a, b) = pairs.first {
        Text(S.t("doubles.pairs", ["n": pairs.count])).font(T.bodyBold).foregroundStyle(T.p.text)
        card(a, b)
      }
    }
    .onAppear {
      if startPairs < 0 { startPairs = app.pairs.count; app.log("doubles_start", ["pairs": .number(startPairs), "merged": .number(0)]) } // theme-ok: a log count, not a design value
      #if DEBUG
      if Launch.demoMerge, merged == 0, let (a, b) = app.pairs.first {
        same(a, b, priceDiffers: false, noteDiffers: false, union: [])
        app.lastMerge?.expires = Date().addingTimeInterval(Launch.demoUndoSeconds)  // the demo keeps the line up long enough to photograph
      }
      #endif
    }
  }

  private func finish() {
    app.log("doubles_end", ["pairs": .number(max(startPairs, 0)), "merged": .number(merged)])
    nav.close()
  }

  private func card(_ a: Item, _ b: Item) -> some View {
    let priceDiffers = a.priceState == .confirmed && b.priceState == .confirmed && a.unitPriceMinor != b.unitPriceMinor
    let noteDiffers = !a.damageNote.isEmpty && !b.damageNote.isEmpty && a.damageNote != b.damageNote
    let photoUnion = Array(NSOrderedSet(array: a.photoIds + b.photoIds)) as? [String] ?? []
    return VStack(alignment: .leading, spacing: T.gap) {
      ItemRow(item: a)
      ItemRow(item: b)
      if priceDiffers {
        ChoiceRow(label: S.t("doubles.pick_price"), options: [(a.id, app.priceWords(a)), (b.id, app.priceWords(b))], selection: Binding(get: { priceFrom }, set: { priceFrom = $0 })).pointTarget("doubles.price")
      }
      if noteDiffers {
        ChoiceRow(label: S.t("doubles.pick_note"), options: [(a.id, plainAnswer(a.damageNote)), (b.id, plainAnswer(b.damageNote))], selection: Binding(get: { noteFrom }, set: { noteFrom = $0 })).pointTarget("doubles.note")
      }
      if photoUnion.count > 12 { photoPicker(photoUnion).pointTarget("doubles.photos") }
      let missing: (words: String, target: String)? = priceDiffers && priceFrom == nil ? (S.t("doubles.pick_price"), "doubles.price")
        : (noteDiffers && noteFrom == nil ? (S.t("doubles.pick_note"), "doubles.note")
        : (photoUnion.count > 12 && picked.count != 12 ? (S.t("doubles.pick_photos"), "doubles.photos") : nil))
      MainButton(title: S.t("doubles.same"), id: "doubles.same", why: missing?.words, fix: missing.map { .point($0.target) }) {
        same(a, b, priceDiffers: priceDiffers, noteDiffers: noteDiffers, union: photoUnion)
      }
      Button(S.t("doubles.two")) { app.keepBoth(a, b); reset() }.buttonStyle(.sandbagSecond)
    }
  }

  private func photoPicker(_ ids: [String]) -> some View {
    VStack(alignment: .leading, spacing: T.space.snug) {
      Text("\(S.t("doubles.pick_photos")) (\(picked.count))").font(T.small).foregroundStyle(T.p.text)
      FlowLayout(spacing: T.space.cozy) {
        ForEach(ids, id: \.self) { id in
          Button { if picked.contains(id) { picked.remove(id) } else if picked.count < 12 { picked.insert(id) } } label: {
            ZStack(alignment: .topTrailing) {
              Group { if let i = app.thumbnail(id) { Image(uiImage: i).resizable().scaledToFill() } else { T.p.raised } }
                .frame(width: T.size.pickTile, height: T.size.pickTile).clipShape(RoundedRectangle(cornerRadius: T.radius.tile))
              if picked.contains(id) { SymbolIcon(T.icon.ready).foregroundStyle(T.p.link) }
            }
            .frame(width: T.size.pickTile, height: T.size.pickTile)
          }
          .buttonStyle(.plain)
        }
      }
    }
  }

  private func same(_ a: Item, _ b: Item, priceDiffers: Bool, noteDiffers: Bool, union: [String]) {
    var x = a
    var y = b
    if let from = priceFrom, priceDiffers {
      let src = from == a.id ? a : b
      for k in [\Item.unitPriceMinor] as [WritableKeyPath<Item, Int?>] { x[keyPath: k] = src[keyPath: k]; y[keyPath: k] = src[keyPath: k] }
      x.priceOrigin = src.priceOrigin; y.priceOrigin = src.priceOrigin
      x.priceChecked = src.priceChecked; y.priceChecked = src.priceChecked
    }
    if let from = noteFrom, noteDiffers {
      let src = from == a.id ? a : b
      x.damageNote = src.damageNote; y.damageNote = src.damageNote
    }
    if union.count > 12 {
      let keep = union.filter { picked.contains($0) }
      x.photoIds = keep; y.photoIds = []
    }
    app.commit([("item", x.id, x), ("item", y.id, y)])
    if let nx = app.item(x.id), let ny = app.item(y.id) { app.merge(nx, ny) }
    merged += 1
    reset()
  }

  private func reset() { priceFrom = nil; noteFrom = nil; picked = [] }
}
