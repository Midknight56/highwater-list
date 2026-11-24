import XCTest

/// The 24 Nov 2026 redesign's frame: row 1 holds the leave control and the status chips (once), the large title is row
/// 2, the room has no app name bar, the Export button is pinned at the bottom and the tabs have icon names to find them.
@MainActor
final class RedesignLayoutTests: XCTestCase {
  private func launch(_ screen: String) -> XCUIApplication {
    let app = XCUIApplication()
    app.launchArguments = ["-fresh", "-seed", "-fakeModel", "-offline", "-screen", screen]
    app.launch()
    return app
  }

  func testExportHasTheLeadAboveTheTitleAndAPinnedMainButton() {
    let app = launch("S17")
    let title = app.staticTexts["Export"]
    XCTAssertTrue(title.waitForExistence(timeout: 10))
    let back = app.buttons["Back"]
    XCTAssertTrue(back.exists)
    XCTAssertLessThan(back.frame.maxY, title.frame.minY + 1, "Back is above the title")
    // One chip in the first row; the list under the full screen cover has its own, which no one can see.
    let saved = app.staticTexts.matching(NSPredicate(format: "label == 'Saved here'")).allElementsBoundByIndex
      .filter { $0.frame.minY < title.frame.minY }.map(\.frame)
    // The chip and the words inside it both answer to the label: count only the outer frames.
    let chips = saved.filter { inner in !saved.contains { $0 != inner && $0.contains(inner) } }
    XCTAssertEqual(chips.count, 1, "the sync chip shows once, in row 1: \(saved)")
    let make = app.buttons["export.make"]
    XCTAssertTrue(make.exists)
    XCTAssertGreaterThan(make.frame.minY, app.windows.firstMatch.frame.height * 0.75, "Make files is pinned at the bottom")
  }

  func testTheRoomHasItsOwnFirstRowAndNoAppNameBar() {
    let app = launch("S4")
    XCTAssertTrue(app.buttons["Photo"].waitForExistence(timeout: 10))
    XCTAssertFalse(app.staticTexts["Highwater List"].exists, "the app name bar steps aside in a room")
    let back = app.buttons["Back"]
    XCTAssertTrue(back.exists)
    let title = app.buttons.matching(NSPredicate(format: "label BEGINSWITH 'Room' OR label CONTAINS 'menu'")).firstMatch
    if title.exists { XCTAssertLessThan(back.frame.maxY, title.frame.minY + 1, "Back is above the room name") }
    let window = app.windows.firstMatch.frame
    for name in ["Photo", "Type", "What else?", "By hand"] {
      XCTAssertGreaterThan(app.buttons[name].frame.minY, window.height * 0.6, "\(name) sits in the bottom bar")
    }
  }

  func testTheTabsCanBeFoundByName() {
    let app = launch("S3")
    let list = app.buttons["tab.list"]
    XCTAssertTrue(list.waitForExistence(timeout: 10))
    XCTAssertTrue(list.isSelected)
    for id in ["tab.policy", "tab.send", "tab.more"] { XCTAssertTrue(app.buttons[id].exists, id) }
  }

  /// At the accessibility text sizes on a 320 point phone the chrome (header, tabs) is tall. The add tiles then scroll
  /// with the list, so the list keeps at least a third of the screen.
  func testTheRoomListKeepsAThirdOfTheScreenAtTheLargestTextOn320() {
    let app = XCUIApplication()
    app.launchArguments = ["-fresh", "-seed", "-fakeModel", "-offline", "-screen", "S4", "-width", "320",
                           "-UIPreferredContentSizeCategoryName", "UICTContentSizeCategoryAccessibilityL"]
    app.launch()
    let list = app.collectionViews.firstMatch
    XCTAssertTrue(list.waitForExistence(timeout: 10))
    let window = app.windows.firstMatch.frame
    XCTAssertGreaterThanOrEqual(list.frame.height, window.height / 3, "the list area is \(list.frame.height) of \(window.height) points")
    // The add tiles are still there, a scroll away.
    let photo = app.buttons["Photo"]
    for _ in 0..<8 where !photo.isHittable { list.swipeUp() }
    XCTAssertTrue(photo.isHittable, "Photo can be reached by scrolling")
  }
}
