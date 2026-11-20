import Foundation
import SwiftUI
import Testing
@testable import Highwater_List

/// R29, spec line 887 (Android MoreTest.theChoiceSaysWhatEachButtonDoesWithCountsAndDates): the in-use card shows both
/// lists with an item count and a last saved date, and says under each button what it does to this device's list.
@MainActor
struct ClashWordsTests {
  @Test func eachSideShowsItsCountAndDateOrOnlyItsCount() {
    #expect(ClashCard.side(3, "2026-11-18T14:05:00.000Z") == S.t("more.collision_row", ["n": 3, "date": Dates.medium("2026-11-18")]))
    #expect(ClashCard.side(1, nil) == S.t("more.collision_row_new", ["n": 1]))
    #expect(ClashCard.side(1, nil) != "more.collision_row_new")
  }

  @Test func theCardSaysWhatEachButtonDoesInOrder() {
    let t = ClashCard.texts(mine: 2, mineSaved: "2026-11-20T09:00:00.000Z", theirs: 5, theirSaved: nil)
    #expect(t == [S.t("more.collision"), S.t("more.this_device"), ClashCard.side(2, "2026-11-20T09:00:00.000Z"),
                  S.t("more.your_account"), ClashCard.side(5, nil), S.t("more.use_account"), S.t("more.use_account_note"),
                  S.t("more.keep_this"), S.t("more.keep_this_note")])
    #expect(!t.contains { $0.hasPrefix("more.") })
  }

  @Test func aFirestoreTimeReadsAsIsoText() {
    #expect(FirebaseGoogleLinker.savedAt("2026-11-18T14:05:00.000Z") == "2026-11-18T14:05:00.000Z")
    #expect(FirebaseGoogleLinker.savedAt("") == nil && FirebaseGoogleLinker.savedAt(nil) == nil && FirebaseGoogleLinker.savedAt(7) == nil)
    #expect(FirebaseGoogleLinker.savedAt(Date(timeIntervalSince1970: 1_795_000_000)) == "2026-11-18T11:06:40.000Z")
  }

  @Test func theCardFitsA320PointScreen() {
    let card = ClashCard(mine: 120, mineSaved: "2026-11-20T09:00:00.000Z", theirs: 4_321, theirSaved: "2026-11-18T14:05:00.000Z",
                         busy: false, use: {}, keep: {})
    // A 320 pt screen with the 16 pt gutter on each side.
    let width: CGFloat = 288
    let host = UIHostingController(rootView: card.frame(width: width))
    let size = host.sizeThatFits(in: CGSize(width: width, height: .greatestFiniteMagnitude))
    #expect(size.width <= width)
    #expect(size.height > 0 && size.height < 900)
  }
}
