import XCTest

/// With the keyboard up, each button between the top of the screen and the keyboard takes its own tap: it is the
/// element under its hit point, and the tap does not move the tab bar to another tab. Web phones lost 29 of 30 such
/// taps to the tab bar; this is the iPhone proof.
@MainActor
final class KeyboardTapTests: XCTestCase {
  /// The tab buttons go by their words.
  private let tabNames = ["List", "Policy", "Send", "More"]
  private var tabQuery: NSPredicate { NSPredicate(format: "label IN %@", tabNames) }

  func testEveryButtonAboveTheKeyboardTakesItsTapOnAPolicyCard() {
    XCTAssertEqual(missedTaps(screen: "S14"), [])
  }

  func testEveryButtonAboveTheKeyboardTakesItsTapOnAddRoom() {
    XCTAssertEqual(missedTaps(screen: "S3add"), [])
  }

  /// Opens the screen once to list its buttons, then opens it fresh for each button, focuses the field and taps it.
  private func missedTaps(screen: String, field: String? = nil, first opener: String? = nil) -> [String] {
    continueAfterFailure = false
    let first = focused(screen: screen, field: field, opener: opener)
    let names = visibleButtons(first).map(\.name)
    XCTAssertFalse(names.isEmpty, "no button above the keyboard")
    var missed = underTheTabBar(first)
    for name in names {
      let app = focused(screen: screen, field: field, opener: opener)
      let tab = selectedTab(app)
      // By name, not place: one button more or less above the keyboard must not shift the rest.
      guard let button = visibleButtons(app).first(where: { $0.name == name }) else {
        // The screen scrolls the field into view a point or two differently each launch, so a button can cross the
        // keyboard's top edge this time. It must still be reachable: a short drag brings it clear, and then it takes
        // its tap like the rest.
        let again = app.windows.firstMatch.buttons.matching(NSPredicate(format: "identifier == %@ OR label == %@", name, name)).firstMatch
        let keyboardTop = app.keyboards.firstMatch.frame.minY
        guard again.exists, again.frame.minY < keyboardTop, again.frame.maxY > keyboardTop else {
          missed.append("\(name): not found the second time (\(again.exists ? "at \(again.frame), keyboard top \(keyboardTop)" : "gone"))")
          continue
        }
        let window = app.windows.firstMatch
        let from = window.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0)).withOffset(CGVector(dx: 0, dy: keyboardTop - 40))
        from.press(forDuration: 0.1, thenDragTo: from.withOffset(CGVector(dx: 0, dy: -(again.frame.maxY - keyboardTop) - 60)))
        Thread.sleep(forTimeInterval: 1)
        guard let reached = visibleButtons(app).first(where: { $0.name == name }) else {
          missed.append("\(name): crosses the keyboard and a drag does not bring it clear (at \(again.frame), keyboard top \(app.keyboards.firstMatch.frame.minY))")
          continue
        }
        print("KEYBOARD EDGE \(name): brought clear with a drag, then tapped")
        reached.element.tap()
        if let now = selectedTab(app), now != tab { missed.append("\(name): went to the tab bar") }
        continue
      }
      button.element.tap()
      if let now = selectedTab(app), now != tab { missed.append("\(name): went to the tab bar") }
    }
    return missed
  }

  private func focused(screen: String, field: String?, opener: String?) -> XCUIApplication {
    let app = XCUIApplication()
    app.launchArguments = ["-fresh", "-offline", "-seed", "-fakeModel", "-screen", screen]
    app.launch()
    if let opener {
      XCTAssertTrue(app.buttons[opener].waitForExistence(timeout: 10))
      app.buttons[opener].tap()
    }
    // The first field on the screen when it has no name.
    let input = field.map { app.textFields[$0].exists ? app.textFields[$0] : app.textViews[$0] } ?? app.textFields.firstMatch
    XCTAssertTrue(input.waitForExistence(timeout: 10))
    input.tap()
    XCTAssertTrue(app.keyboards.firstMatch.waitForExistence(timeout: 5), "the keyboard did not open")
    // Read the buttons only when the keyboard has stopped moving, so a button at its edge counts the same each time.
    var top = app.keyboards.firstMatch.frame.minY
    for _ in 0..<20 {
      Thread.sleep(forTimeInterval: 0.25)
      let now = app.keyboards.firstMatch.frame.minY
      if now == top { break }
      top = now
    }
    // Then wait for the screen to finish scrolling the field into view, so the buttons are read where they stay.
    // The tab bar counts too: it moves with the keyboard. A scroll can pause for one read, so it must hold for three.
    let layoutNow = { (self.buttonsAboveTheKeyboard(app) + app.buttons.matching(self.tabQuery).allElementsBoundByIndex).map { "\($0.label)@\($0.frame)" } }
    var layout = layoutNow()
    var still = 0
    for _ in 0..<40 where still < 3 {
      Thread.sleep(forTimeInterval: 0.25)
      let now = layoutNow()
      still = now == layout ? still + 1 : 0
      layout = now
    }
    return app
  }

  private func selectedTab(_ app: XCUIApplication) -> String? {
    let tab = app.buttons.matching(NSPredicate(format: "label IN %@ AND selected == true", tabNames)).firstMatch
    return tab.exists ? tab.label : nil
  }

  /// The app's own buttons (the keyboard is in its own window) that lie whole between the screen top and the keyboard.
  private func buttonsAboveTheKeyboard(_ app: XCUIApplication) -> [XCUIElement] {
    let window = app.windows.firstMatch.frame
    let keyboardTop = app.keyboards.firstMatch.frame.minY
    return app.windows.firstMatch.buttons.allElementsBoundByIndex.filter { button in
      let frame = button.frame
      return !tabNames.contains(button.label) && !frame.isEmpty && frame.minY >= window.minY && frame.maxY <= keyboardTop
    }
  }

  /// The buttons a person can tap now: a button under a full screen sheet is not on this screen.
  private func visibleButtons(_ app: XCUIApplication) -> [(name: String, element: XCUIElement)] {
    buttonsAboveTheKeyboard(app).filter(\.isHittable).map { button in
      (button.identifier.isEmpty ? button.label : button.identifier, button)
    }
  }

  /// A button that lies wholly above the tab bar yet cannot be hit: something is drawn over it. The tab bar sits under
  /// the content, so a button cut at the scroll area's edge is only scrolled partly out, and is not counted.
  private func underTheTabBar(_ app: XCUIApplication) -> [String] {
    let tabs = app.buttons.matching(tabQuery).allElementsBoundByIndex
      .filter(\.isHittable).map(\.frame)
    guard let barTop = tabs.map(\.minY).min() else { return [] }
    return buttonsAboveTheKeyboard(app).filter { button in
      !button.isHittable && button.frame.maxY <= barTop
    }.map { "\($0.identifier.isEmpty ? $0.label : $0.identifier): covered by the tab bar" }
  }
}
