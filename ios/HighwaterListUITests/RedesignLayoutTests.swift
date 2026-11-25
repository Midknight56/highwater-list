import XCTest

/// The 24 Nov 2026 redesign's frame: row 1 holds the leave control and the status chips (once), the large title is row
/// 2, the room has no app name bar, the Export button is pinned at the bottom and the tabs have icon names to find them.
@MainActor
final class RedesignLayoutTests: XCTestCase {
  private static let largestText = ["-UIPreferredContentSizeCategoryName", "UICTContentSizeCategoryAccessibilityXXXL"]

  private func launch(_ screen: String, _ flags: [String] = []) -> XCUIApplication {
    let app = XCUIApplication()
    app.launchArguments = ["-fresh", "-seed", "-fakeModel", "-offline", "-screen", screen] + flags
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

  func testMoreRowTitlesStayWholeAt320PointsWithTheLargestText() throws {
    continueAfterFailure = false
    let app = launch("S19", Self.largestText + ["-width", "320"])
    let scroll = app.scrollViews["more.scroll"]
    XCTAssertTrue(scroll.waitForExistence(timeout: 10))
    XCTAssertEqual(scroll.frame.width, 320, accuracy: 1)
    let rows = [
      ("memory", "On device model"), ("receipt_long", "Ledger"), ("home", "Claim details"),
      ("account_circle", "Account"), ("save", "Save a copy"), ("folder_open", "Open a saved copy"),
      ("history", "Older lists"), ("back_hand", "Privacy"), ("info", "About"),
    ]
    for (icon, title) in rows {
      let row = scroll.buttons["more.link.\(icon)"]
      XCTAssertTrue(row.exists, title)
      try assertWholeWords(title, in: row, scrolling: scroll, app: app)
    }
  }

  func testTheSendSheetChipsKeepTheirWordsAtTheLargestText() throws {
    continueAfterFailure = false
    let modelName = "Harbor Model for Detailed Room Records"
    let sizeText = "23 bytes"
    let app = launch("S21send", Self.largestText + ["-cloudConsent", "-sendModel", modelName])
    let scroll = app.scrollViews.containing(NSPredicate(format: "label == %@", modelName)).firstMatch
    XCTAssertTrue(scroll.waitForExistence(timeout: 10))
    let chips = scroll.descendants(matching: .any)
    let model = chips.matching(NSPredicate(format: "label == %@", modelName)).firstMatch
    let size = chips.matching(NSPredicate(format: "label == %@", sizeText)).firstMatch
    XCTAssertTrue(model.exists)
    XCTAssertTrue(size.exists)
    let shown = scroll.frame.intersection(app.frame)
    reveal(model, scrolling: scroll, within: shown)
    XCTAssertGreaterThanOrEqual(size.frame.minY, model.frame.maxY - 1, "The size chip flows below the model chip")
    try assertWholeWords(modelName, in: model, scrolling: scroll, app: app)
    reveal(size, scrolling: scroll, within: shown)
    try assertWholeWords(sizeText, in: size, scrolling: scroll, app: app)
  }

  func testTheClashCardFitsInOrderAt320PointsWithTheLargestText() {
    continueAfterFailure = false
    let app = launch("S19clash", Self.largestText + ["-AppleLocale", "en_US"])
    let scroll = app.scrollViews["clash.viewport"]
    XCTAssertTrue(scroll.waitForExistence(timeout: 10))
    XCTAssertEqual(scroll.frame.width, 320, accuracy: 1)
    XCTAssertEqual(scroll.frame.height, 568, accuracy: 1)
    XCTAssertTrue(app.frame.insetBy(dx: -1, dy: -1).contains(scroll.frame))
    let shown = scroll.frame.intersection(app.frame)
    let expected = [
      ("This Google account already has a list.", XCUIElement.ElementType.staticText),
      ("This device", .staticText), ("120 items, saved Nov 20, 2026", .staticText),
      ("Your account", .staticText), ("4321 items, saved Nov 18, 2026", .staticText),
      ("Use account list", .button), ("This device's list is saved in Older lists. Then the account list opens.", .staticText),
      ("Keep this list", .button), ("Nothing changes. This device keeps its own list.", .staticText),
    ]
    var previous: XCUIElement?
    for (name, type) in expected {
      let row = scroll.descendants(matching: type).matching(NSPredicate(format: "label == %@", name)).firstMatch
      XCTAssertTrue(row.exists, name)
      if let previous {
        XCTAssertGreaterThanOrEqual(row.frame.minY, previous.frame.maxY - 1, "\(name) follows \(previous.label)")
      }
      reveal(row, scrolling: scroll, within: shown)
      previous = row
    }
  }

  private func reveal(_ element: XCUIElement, scrolling scroll: XCUIElement, within shown: CGRect,
                      file: StaticString = #filePath, line: UInt = #line) {
    let bounds = shown.insetBy(dx: -1, dy: -1)
    for _ in 0..<16 {
      let frame = element.frame
      guard !frame.isEmpty, !bounds.contains(frame) else { break }
      let up = frame.maxY > bounds.maxY
      let from = scroll.coordinate(withNormalizedOffset: CGVector(dx: 0.75, dy: up ? 0.65 : 0.45))
      let to = scroll.coordinate(withNormalizedOffset: CGVector(dx: 0.75, dy: up ? 0.45 : 0.65))
      from.press(forDuration: 0.05, thenDragTo: to, withVelocity: .slow, thenHoldForDuration: 0.1)
      if element.frame == frame { break }
    }
    let frame = element.frame
    XCTAssertFalse(frame.isEmpty, element.label, file: file, line: line)
    XCTAssertTrue(bounds.contains(frame), "\(element.label) has frame \(frame) outside \(shown)", file: file, line: line)
  }

  private func assertWholeWords(_ text: String, in element: XCUIElement, scrolling scroll: XCUIElement,
                                app: XCUIApplication, file: StaticString = #filePath, line: UInt = #line) throws {
    let shown = scroll.frame.intersection(app.frame)
    XCTAssertGreaterThanOrEqual(element.frame.minX, shown.minX - 1, file: file, line: line)
    XCTAssertLessThanOrEqual(element.frame.maxX, shown.maxX + 1, file: file, line: line)
    for _ in 0..<24 where element.frame.minY > shown.midY && element.frame.maxY > shown.maxY {
      let top = element.frame.minY
      dragUp(scroll)
      if element.frame.minY == top { break }
    }
    var lines = try readLines(element, in: app, within: shown)
    for _ in 0..<16 where element.frame.maxY > shown.maxY {
      dragUp(scroll)
      lines += try readLines(element, in: app, within: shown)
    }
    let words = Set(lines.flatMap { $0.lowercased().split { !$0.isLetter && !$0.isNumber } })
    for word in text.lowercased().split(separator: " ") {
      XCTAssertTrue(words.contains(word), "\(word) is missing from \(lines)", file: file, line: line)
    }
  }

  private func dragUp(_ scroll: XCUIElement) {
    let from = scroll.coordinate(withNormalizedOffset: CGVector(dx: 0.75, dy: 0.65))
    let to = scroll.coordinate(withNormalizedOffset: CGVector(dx: 0.75, dy: 0.45))
    from.press(forDuration: 0.05, thenDragTo: to)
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
