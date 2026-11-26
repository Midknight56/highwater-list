import XCTest

@MainActor
final class LedgerNamesTests: XCTestCase {
  func testLedgerNamesItsFeaturesWithoutCodes() throws {
    let app = XCUIApplication()
    app.launchArguments = ["-fresh", "-seed", "-fakeModel", "-offline", "-screen", "S22"]
    app.launch()

    let window = app.windows.firstMatch
    let featureRows = window.descendants(matching: .any).matching(NSPredicate(format: "label ENDSWITH %@", " rejected by checks"))
    XCTAssertTrue(featureRows.firstMatch.waitForExistence(timeout: 5), "No Ledger feature rows appeared.")
    try attachWindowScreenshot("Ledger feature names", of: app, to: self)

    let names = featureRows.allElementsBoundByIndex.map { String($0.label.prefix(while: { $0 != ":" })) }
    let codedNames = names.filter { $0.range(of: #"^F[0-9]"#, options: .regularExpression) != nil }
    XCTAssertEqual(codedNames, [], "Ledger feature names start with feature codes.")
    XCTAssertEqual(names, ["Photo", "Typed line", "Damage note", "Booklet", "Your page", "Letter", "What else", "Prices"])
  }
}
