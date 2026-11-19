import XCTest

/// A greyed main button never leaves the person guessing: the reason sits right under it, and a tap on the greyed button
/// or on its reason scrolls to or opens the place and outlines the field.
@MainActor
final class GreyedTests: XCTestCase {
  override func setUp() { continueAfterFailure = true }

  private func launch(_ screen: String, _ flags: [String] = []) -> XCUIApplication {
    let app = XCUIApplication()
    app.launchArguments = ["-fresh", "-seed", "-fakeModel", "-screen", screen] + flags
    app.launch()
    return app
  }

  private func any(_ app: XCUIApplication, _ id: String) -> XCUIElement { app.descendants(matching: .any).matching(identifier: id).firstMatch }

  /// The reason is on screen under the button, a tap on the greyed button outlines `target`, and so does a tap on the reason.
  private func assertPoints(_ app: XCUIApplication, button: String, reason: String, target: String, line: UInt = #line) {
    let why = app.buttons["\(button).why"]
    XCTAssertTrue(why.waitForExistence(timeout: 15), "\(button): no reason under the greyed button", line: line)
    XCTAssertTrue(why.label.contains(reason), "\(button): reason reads \"\(why.label)\"", line: line)
    checkNoSlots(app, button, line: line)
    app.buttons[button].tap()
    XCTAssertTrue(any(app, "\(target).outline").waitForExistence(timeout: 5), "\(button): a tap on the greyed button did not outline \(target)", line: line)
    let gone = expectation(for: NSPredicate(format: "exists == false"), evaluatedWith: any(app, "\(target).outline"))
    wait(for: [gone], timeout: 12)
    app.buttons["\(button).why"].tap()
    XCTAssertTrue(any(app, "\(target).outline").waitForExistence(timeout: 5), "\(button): a tap on the reason did not outline \(target)", line: line)
  }

  func testExportWithNothingTickedPointsToTheOptions() {
    let app = launch("S17")
    app.buttons["Contents list (PDF)"].firstMatch.tap()
    app.buttons["Contents list (CSV)"].firstMatch.tap()
    assertPoints(app, button: "export.make", reason: "Pick what to make first.", target: "export.options")
  }

  func testExportWithTheLetterTickedAndNotWrittenOpensTheLetter() {
    let app = launch("S17", ["-noLetter"])
    app.buttons["Letter (PDF)"].firstMatch.tap()
    let why = app.buttons["export.make.why"]
    XCTAssertTrue(why.waitForExistence(timeout: 15), "no reason")
    XCTAssertTrue(why.label.contains("Write the letter first."), why.label)
    app.buttons["export.make"].tap()
    XCTAssertTrue(app.staticTexts["Letter"].waitForExistence(timeout: 10), "a tap on the greyed button did not open the letter")
    XCTAssertFalse(app.buttons["export.make"].exists, "the export screen is still in front")
  }

  func testDoublesSameItemPointsToTheTwoPrices() {
    let app = launch("S8")
    assertPoints(app, button: "doubles.same", reason: "Which price?", target: "doubles.price")
  }

  func testPricesWithEveryRowPricedPointsToTheRows() {
    let app = launch("S10")
    let why = app.buttons["prices.suggest.why"]
    XCTAssertTrue(why.waitForExistence(timeout: 15), "no reason")
    XCTAssertTrue(why.label.contains("Every row has a price. Check each one."), why.label)
    app.buttons["prices.suggest"].tap()
    XCTAssertTrue(any(app, "prices.row.outline").exists || app.descendants(matching: .any).matching(NSPredicate(format: "identifier BEGINSWITH 'prices.row.' AND identifier ENDSWITH '.outline'")).firstMatch.waitForExistence(timeout: 5), "no row outlined")
  }

  func testNewItemWriteItForMePointsToTheNote() {
    let app = launch("S7new")
    assertPoints(app, button: "item.write_it", reason: "Type a few words first.", target: "item.note")
  }

  func testRuleCardUseThisRulePointsToTheQuoteTickThenTheBox() {
    let app = launch("S11")
    let row = app.buttons.matching(NSPredicate(format: "label CONTAINS 'Repair report'")).firstMatch
    XCTAssertTrue(row.waitForExistence(timeout: 15), "no repair report rule")
    row.tap()
    assertPoints(app, button: "card.use", reason: "Read the quote first.", target: "card.read")
  }

  func testAddRoomWithNoNamePointsToTheName() {
    let app = launch("S3add")
    assertPoints(app, button: "room.add", reason: "Add a name", target: "room.name")
  }

  func testAddALineWithNothingTypedPointsToTheField() {
    let app = launch("S6")
    assertPoints(app, button: "line.add", reason: "Type a line first", target: "line.field")
  }

  func testAddALimitByHandWithNoNamePointsToTheName() {
    let app = launch("Srule")
    assertPoints(app, button: "rule.add", reason: "Add a name", target: "rule.name")
  }

  func testSendWithTwoQuestionsOpenPointsToThem() {
    let app = launch("S21send")
    assertPoints(app, button: "up.send", reason: "Are you 18 or older?", target: "up.adult")
  }

  func testKeepWithNothingPickedPointsToTheChoice() {
    let app = launch("Sdamage")
    assertPoints(app, button: "damage.keep", reason: "Pick one to go on.", target: "damage.choice")
  }

  func testTryCloudWithCloudHelpOffOpensMore() {
    let app = launch("S20")
    let why = app.buttons["gate.try_cloud.why"]
    XCTAssertTrue(why.waitForExistence(timeout: 15), "no reason")
    app.buttons["gate.try_cloud"].tap()
    XCTAssertTrue(app.descendants(matching: .any).matching(NSPredicate(format: "label BEGINSWITH 'Cloud help'")).firstMatch.waitForExistence(timeout: 10), "a tap on the greyed button did not open More")
  }

  func testCloudHelpContinueWithNothingAnsweredPointsToTheQuestion() {
    let app = launch("S19")
    let cloud = app.buttons["Cloud help"]
    XCTAssertTrue(cloud.waitForExistence(timeout: 15), "no cloud switch")
    cloud.coordinate(withNormalizedOffset: CGVector(dx: 0.9, dy: 0.5)).tap()  // the switch itself, at the right edge of the row
    assertPoints(app, button: "elig.continue", reason: "Are you 18 or older?", target: "elig.adult")
  }

  func testBookletBuildWithNoPageKeptPointsToThePages() {
    let app = launch("S13", ["-demo"])
    let build = app.buttons["booklet.build"]
    XCTAssertTrue(build.waitForExistence(timeout: 20), "no walkthrough booklet")
    let kept = app.buttons.matching(NSPredicate(format: "label BEGINSWITH 'Page ' AND label CONTAINS 'Selected'"))
    for _ in 0..<5 where kept.firstMatch.exists { kept.firstMatch.tap(); Thread.sleep(forTimeInterval: 0.5) }
    XCTAssertFalse(kept.firstMatch.exists, "a page is still kept")
    assertPoints(app, button: "booklet.build", reason: "Keep at least one page", target: "booklet.pages")
  }
}
