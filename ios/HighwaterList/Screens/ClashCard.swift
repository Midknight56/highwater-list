import SwiftUI

/// S19, when the Google account already has a list (R29, spec line 887; Android ScreensMore Clash block): both lists
/// with an item count and a last saved date, then each choice with what it does to this device's list. The buttons are
/// stacked full width, each with its note under it.
struct ClashCard: View {
  let mine: Int
  let mineSaved: String?
  let theirs: Int
  let theirSaved: String?
  let busy: Bool
  let use: () -> Void
  let keep: () -> Void

  /// One side: "{n} items, saved {date}", or only the count when the side has no saved time.
  static func side(_ n: Int, _ saved: String?) -> String {
    guard let saved else { return S.t("more.collision_row_new", ["n": n]) }
    return S.t("more.collision_row", ["n": n, "date": Dates.medium(String(saved.prefix(10)))])
  }

  /// Every text the card shows, top to bottom.
  static func texts(mine: Int, mineSaved: String?, theirs: Int, theirSaved: String?) -> [String] {
    [S.t("more.collision"), S.t("more.this_device"), side(mine, mineSaved), S.t("more.your_account"), side(theirs, theirSaved),
     S.t("more.use_account"), S.t("more.use_account_note"), S.t("more.keep_this"), S.t("more.keep_this_note")]
  }

  var body: some View {
    CardBox {
      VStack(alignment: .leading, spacing: T.space.snug) {
        Text(S.t("more.collision")).font(T.body).foregroundStyle(T.p.text).fixedSize(horizontal: false, vertical: true)
        Text(S.t("more.this_device")).font(T.bodyBold).foregroundStyle(T.p.text)
        Text(Self.side(mine, mineSaved)).font(T.body).foregroundStyle(T.p.text).accessibilityIdentifier("more.side_device")
        Text(S.t("more.your_account")).font(T.bodyBold).foregroundStyle(T.p.text)
        Text(Self.side(theirs, theirSaved)).font(T.body).foregroundStyle(T.p.text).accessibilityIdentifier("more.side_account")
        Button(S.t("more.use_account"), action: use)
          .buttonStyle(.sandbagSecond).disabled(busy).accessibilityIdentifier("more.use_account")
        Text(S.t("more.use_account_note")).font(T.small).foregroundStyle(T.p.secondText).fixedSize(horizontal: false, vertical: true)
        Button(S.t("more.keep_this"), action: keep)
          .buttonStyle(.sandbag).disabled(busy).accessibilityIdentifier("more.keep_this")
        Text(S.t("more.keep_this_note")).font(T.small).foregroundStyle(T.p.secondText).fixedSize(horizontal: false, vertical: true)
      }
    }
    .accessibilityIdentifier("more.collision")
  }
}
