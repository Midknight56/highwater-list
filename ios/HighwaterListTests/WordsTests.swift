import Foundation
import HighwaterLogic
import Testing
@testable import Highwater_List

/// The lines the web reads from `shared/tables/strings.en.json` read the same on the iPhone.
@MainActor
struct WordsTests {
  @Test func theLimitRowSaysOverAtUnderAndNothingListedWithTheWebsWords() {
    let r = Rig()
    let a = r.app
    #expect(a.limitWords(label: "Jewelry, 3 items", status: Limits.status(listed: 240000, amount: 150000, covered: 3), listed: 240000, limit: 150000) == "Jewelry, 3 items: US$2,400.00 listed, limit US$1,500.00, over by US$900.00")
    #expect(a.limitWords(label: "Jewelry, 3 items", status: Limits.status(listed: 100000, amount: 150000, covered: 3), listed: 100000, limit: 150000) == "Jewelry, 3 items: US$1,000.00 listed, limit US$1,500.00, under by US$500.00")
    #expect(a.limitWords(label: "Contents limit", status: Limits.status(listed: 150000, amount: 150000, covered: 3), listed: 150000, limit: 150000) == "Contents limit: US$1,500.00 listed, at the limit")
    #expect(a.limitWords(label: "Contents limit", status: Limits.status(listed: 0, amount: 150000, covered: 0), listed: 0, limit: 150000) == "Contents limit: nothing listed")
  }

  @Test func theOfferScreenShowsHeldBackInPlaceOfTotalAndAsk() {
    #expect(S.t("offer.held_back", ["amount": "$40.00"]).hasPrefix("Held back $40.00. You can ask for it when you replace the item"))
    let source = (try? String(contentsOf: StringsOnlyTests.sourceRoot.appending(path: "Screens/S17Export.swift"), encoding: .utf8)) ?? ""
    #expect(source.contains(#"S.t("offer.held_back""#) && !source.contains("offer.ask") && !source.contains("offer.total"))
  }

  @Test func countryNamesAndSendTitlesAndRoomNamesComeFromTheSharedFiles() {
    let r = Rig(claim: false)
    #expect(AppModel.countryName("TT") == "Trinidad and Tobago" && AppModel.countryName("ZZ") == "Other")
    #expect(r.app.sendRequest(feature: "F4_booklet", text: "").title == "Booklet")
    #expect(r.app.sendRequest(feature: "F8_price", text: "").title == "Prices")
    #expect(r.app.startClaim(lossDate: "2026-10-28", cause: "hurricane", currency: "USD", places: 2, home: "house"))
    #expect(r.app.rooms.map(\.name) == ["Living room", "Kitchen", "Bedroom", "Bathroom", "Garage", "Other"])
  }

  @Test func theJobStatesUseTheLedgerWords() {
    #expect(S.t("wait.cloud", ["time": "3:00 PM"]) == "Waiting for the cloud. Next try 3:00 PM.")
    #expect(S.t("policy.missing", ["n": 1]) == "1 item no longer on the list")
    #expect(S.t("booklet.pages_line", ["read": 4, "left": 1, "bad": 0]) == "4 pages read, 1 left out, 0 unreadable.")
  }

  /// Date hints are built from the clock, so no year is typed in the code (the wiring gate reads the sources too).
  @Test func dateHintsFollowTodayAndAreRealDates() {
    let a = Date(timeIntervalSince1970: 1_700_000_000)
    let b = Date(timeIntervalSince1970: 1_900_000_000)
    #expect(Dates.example(daysFromToday: 0, now: a) == DueDates.today(now: a))
    #expect(Dates.example(daysFromToday: 0, now: b) == DueDates.today(now: b))
    #expect(Dates.example(daysFromToday: 0, now: a) != Dates.example(daysFromToday: 0, now: b))
    #expect(DueDates.isRealDate(Dates.example(daysFromToday: 30)) && Dates.example(daysFromToday: 30) > Dates.today())
    #expect(Dates.example(daysFromToday: -7) < Dates.today())
  }

  @Test func theLogicPackageReadsTheSameWordsAsTheScreens() {
    #expect(S.table.table == LogicWords.table.table && !S.table.table.isEmpty)
    #expect(DueDates.leftWords(2) == "2 days left" && DueDates.leftWords(-1) == "1 day late")
    #expect(Csv.columns.first == "No" && Csv.columns.count == 17)
    #expect(Bytes.text(12) == "12 bytes")
  }

  @Test func theNamesAndCropWordsComeFromTheSharedFiles() {
    #expect(AppInfo.name == "Highwater List" && AppInfo.shortName == "Highwater")
    #expect(AppModel.Crop.allCases.map(\.label) == ["Whole photo", "Center", "Left half", "Right half", "Top half", "Bottom half"])
    #expect(Letter.Ask.moreTime.words == "more time to complete the list")
  }
}
