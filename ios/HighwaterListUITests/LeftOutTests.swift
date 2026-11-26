import XCTest

/// A row or rule the content checks leave out is shown, never dropped unseen: the line opens a sheet with its words and reason.
@MainActor
final class LeftOutTests: XCTestCase {
  override func setUp() { continueAfterFailure = true }

  private func launch(_ flags: [String]) -> XCUIApplication {
    let app = XCUIApplication()
    app.launchArguments = ["-seed", "-fakeCloud", "-fakeModel"] + flags
    app.launch()
    return app
  }

  func testTheTypedLineShowsTheLeftOutRowAndItsReason() {
    let app = launch(["-demo", "-demoLeftOut", "-screen", "S6"])
    let line = app.buttons["line.left_out"]
    XCTAssertTrue(line.waitForExistence(timeout: 20), "no left out line")
    XCTAssertTrue(line.label.contains("1 item left out. It was not in your words."), line.label)
    line.tap()
    XCTAssertTrue(app.staticTexts["Left out"].waitForExistence(timeout: 10), "no sheet")
    XCTAssertTrue(app.staticTexts["diamond ring"].exists, "the row's words are missing")
    XCTAssertTrue(app.staticTexts["This name is not in your words."].exists, "the reason is missing")
    checkNoSlots(app, "S6 left out sheet")
  }

  func testAnUnmatchedSizeShowsTheRowCountAndMeasurementReason() {
    let app = launch(["-fresh", "-screen", "S6"])
    let field = app.textFields.firstMatch
    XCTAssertTrue(field.waitForExistence(timeout: 15))
    field.tap()
    field.typeText("55 inch, lamp")
    app.buttons["line.add"].tap()

    let line = app.buttons["line.left_out"]
    XCTAssertTrue(line.waitForExistence(timeout: 15))
    XCTAssertEqual(line.label, "1 row left out.")
    line.tap()
    XCTAssertTrue(app.staticTexts["55 inch"].waitForExistence(timeout: 10))
    XCTAssertTrue(app.staticTexts["This size could not be matched to an item."].exists)
  }

  func testTheBookletResultOpensTheRulesLeftOut() {
    let app = launch(["-demoLeftRules", "-screen", "S11"])
    let line = app.buttons["booklet.left_out"]
    XCTAssertTrue(line.waitForExistence(timeout: 20), "no result button")
    XCTAssertTrue(line.label.contains("2 rules found, 2 dropped."), line.label)
    line.tap()
    XCTAssertTrue(app.staticTexts["Rules left out"].waitForExistence(timeout: 10))
    XCTAssertTrue(app.staticTexts["Jewelry limit"].exists)
    XCTAssertTrue(app.staticTexts["Its amount is not in its quoted words."].exists)
    XCTAssertTrue(app.staticTexts["Its quoted words are not in your PDF."].exists)
    checkNoSlots(app, "S11 rules left out sheet")
  }

  /// The undo line of a merge sits inside the doubles sheet, not only on the list behind it.
  func testTheMergeUndoLineShowsInsideTheDoublesSheet() {
    let app = launch(["-fresh", "-demoMerge", "-screen", "S8"])
    // A button behind a sheet is in the tree but cannot be tapped: one of them must be tappable.
    XCTAssertTrue(app.buttons["Undo"].waitForExistence(timeout: 20), "no undo button")
    var tappable = false
    for _ in 0..<20 where !tappable {
      tappable = app.buttons.matching(identifier: "Undo").allElementsBoundByIndex.contains { $0.isHittable }
      if !tappable { Thread.sleep(forTimeInterval: 0.5) }
    }
    XCTAssertTrue(tappable, "the undo line is hidden behind the sheet")
    XCTAssertTrue(app.staticTexts["Check doubles"].exists, "the sheet is not the front screen")
    checkNoSlots(app, "S8 doubles sheet")
  }
}
