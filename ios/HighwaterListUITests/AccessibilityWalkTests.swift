import XCTest

/// Every tab at the largest accessibility text size in dark mode (run on the iPhone SE size simulator): no text cut off
/// or over other text, no button under 44 points, no control without a name, and no button below the screen that a
/// swipe cannot bring up.
@MainActor
final class AccessibilityWalkTests: XCTestCase {
  let app = XCUIApplication()
  /// No signal (`-offline` below), so a run of many launches makes no new account.
  static let launch = ["-fresh", "-seed", "-fakeModel"]

  func testEveryTabAtTheLargestTextInDarkMode() throws {
    XCUIDevice.shared.appearance = .dark
    defer { XCUIDevice.shared.appearance = .light }
    app.launchArguments = Self.launch + ["-offline", "-UIPreferredContentSizeCategoryName", "UICTContentSizeCategoryAccessibilityXXXL"]
    app.launch()
    let tabs = tabNames()
    XCTAssertGreaterThan(tabs.count, 1, app.debugDescription)
    var faults: [String] = []
    for tab in tabs {
      let button = tabButton(tab)
      XCTAssertTrue(button.waitForExistence(timeout: 8), tab)
      button.tap()
      sleep(1)
      faults += check(tab)
    }
    XCTAssertEqual(faults, [])
  }

  /// Words the audit calls clipped though the pictures show every letter whole inside the frame, by screen
  /// (docs/receipts/ui-overhaul/a11y-*-xxxl.png), and values the app shows as they are (a price, a model name) that the
  /// audit calls not human readable.
  static let seenWhole = ["S5": "Take photo", "S10": "Suggest prices", "S12": "This page never leaves this device."]
  static let shownAsIs = ["S18": "US$450.00", "S21send": "gemini-3.5-flash-lite"]

  /// The buttons below the screen on the plain list (see `check`).
  nonisolated(unsafe) static var listBelow: Set<String> = []

  /// Screens one tap under a tab, each opened straight from its `-screen` launch flag (debug builds read it).
  static let screens: [String] = ["S3", "S3add", "Srule", "S4", "S5", "S6", "S7", "S8", "S9", "S10", "S12", "S13", "S14", "S16", "S17", "S18", "S20", "S21", "S21send", "S22", "S23", "S24", "status", "claim", "account", "restore", "older"]

  func testScreensUnderTheTabsAtTheLargestTextInDarkMode() throws {
    XCUIDevice.shared.appearance = .dark
    defer { XCUIDevice.shared.appearance = .light }
    var faults: [String] = []
    // WALK_SCREENS (TEST_RUNNER_WALK_SCREENS on xcodebuild), a comma list, walks only those screens, for a quick recheck.
    let only = ProcessInfo.processInfo.environment["WALK_SCREENS"].map { Set($0.split(separator: ",").map(String.init)) }
    for screen in Self.screens where only?.contains(screen) ?? true {
      app.launchArguments = Self.launch + ["-offline", "-screen", screen,
                                           "-UIPreferredContentSizeCategoryName", "UICTContentSizeCategoryAccessibilityXXXL"]
      app.launch()
      sleep(3)
      faults += check(screen)
      app.terminate()
    }
    XCTAssertEqual(faults, [])
  }

  private func check(_ screen: String) -> [String] {
    var faults: [String] = []
    let window = app.windows.firstMatch.frame
    let tabs = tabNames()
    let barTop = tabs.map { tabButton($0).frame.minY }.min() ?? window.maxY
    let buttons = app.buttons.allElementsBoundByIndex.filter(\.exists)
    // A bar pinned over the bottom of a list (the app names it `pinned-bar`) hides what scrolls under it, as the tab
    // bar does: text under it is not over the bar's words, and the audit does not judge it.
    let pins = app.descendants(matching: .any).matching(identifier: "pinned-bar").allElementsBoundByIndex.filter(\.exists).map(\.frame)
    let underPin = { (f: CGRect) in pins.contains { $0.intersects(f) && !$0.contains(f) } }
    // A top bar button keeps the system's size; Apple's hit region audit below checks it can be tapped.
    let bar = app.navigationBars.firstMatch.exists ? app.navigationBars.firstMatch.frame : .null
    // A segment of a system picker keeps the system's height; the hit region audit checks it too.
    let segments = app.segmentedControls.allElementsBoundByIndex.filter(\.exists).map(\.frame)
    // The keys of the system keyboard are Apple's, not the app's: everything from the keyboard's top down.
    let keyboard = app.keyboards.firstMatch.exists ? app.keyboards.firstMatch.frame : .null
    let onKeyboard = { (f: CGRect) in !keyboard.isNull && f.midY >= keyboard.minY }
    for b in buttons where hit(b) {
      let f = b.frame
      let middle = CGPoint(x: f.midX, y: f.midY)
      let inBar = bar.contains(middle)
      let inPicker = segments.contains { $0.contains(middle) }
      if b.label.isEmpty { faults.append("\(screen): button \(b.identifier) has no name") }
      if !inBar, !inPicker, !onKeyboard(f), f.width < 43.5 || f.height < 43.5 {
        faults.append("\(screen): '\(b.label.isEmpty ? b.identifier : b.label)' is \(Int(f.width)) by \(Int(f.height)) points")
      }
    }
    for kind in [app.textFields, app.switches, app.sliders, app.steppers, app.segmentedControls] {
      for c in kind.allElementsBoundByIndex where c.exists && hit(c) && c.label.isEmpty && (c.placeholderValue ?? "").isEmpty {
        faults.append("\(screen): \(c.elementType) \(c.identifier) has no name")
      }
    }
    // One device pixel in points (1 / display scale), for `inside` below.
    let pixel = app.frame.width / CGFloat(XCUIScreen.main.screenshot().image.cgImage?.width ?? Int(app.frame.width))
    // Words a person can see, above the tab bar: text that scrolls under the bar is not over it.
    let texts = app.staticTexts.allElementsBoundByIndex.filter { $0.exists && !$0.label.isEmpty && hit($0) }
      .map { ($0.label, $0.frame) }.filter { $0.1.maxY <= barTop + 1 && !underPin($0.1) }
    for i in texts.indices {
      for j in texts.indices where j > i {
        let (a, fa) = texts[i], (b, fb) = texts[j]
        let cross = fa.intersection(fb)
        guard !cross.isNull, cross.width > 2, cross.height > 2,
              !Self.inside(fb, fa, pixel: pixel), !Self.inside(fa, fb, pixel: pixel) else { continue }
        faults.append("\(screen): '\(a.prefix(30))' is over '\(b.prefix(30))'")
      }
    }
    // A word broken across lines ("Poli" over "cy") is not clipped, so the audit misses it. Its box gives it away: one
    // word is wider than it is tall on one line, and a few words in a box twice as tall as wide break inside words.
    for e in app.staticTexts.allElementsBoundByIndex + buttons where e.exists && hit(e) && !onKeyboard(e.frame) {
      let words = e.label.split(separator: " ")
      guard let longest = words.map(\.count).max(), longest >= 4, words.count <= 3 else { continue }
      // A square icon button is a word as far as its label goes; a tenth of tolerance keeps rounding from calling it tall.
      if e.frame.height > e.frame.width * (words.count == 1 ? 1.1 : 2) {
        faults.append("\(screen): '\(e.label.prefix(30))' breaks a word across lines")
      }
    }
    do {
      try app.performAccessibilityAudit(for: [.dynamicType, .textClipped, .sufficientElementDescription, .hitRegion]) { issue in
        // An issue with no element, or on one under a sheet or the tab bar, is the system's view of scrolled text.
        guard let element = issue.element, element.exists, self.hit(element), element.frame.maxY <= barTop + 1,
              !underPin(element.frame) else { return true }
        if issue.auditType == .textClipped, Self.seenWhole[screen] == element.label { return true }
        if issue.auditType == .sufficientElementDescription, Self.shownAsIs[screen] == element.label { return true }
        // The top bar caps how far its words grow; a press and hold on a bar button shows them large.
        if issue.auditType == .dynamicType, bar.contains(CGPoint(x: element.frame.midX, y: element.frame.midY)) { return true }
        // The system cuts a long top bar title to fit; the screen shows the same words in full under it.
        if issue.auditType == .textClipped, element.elementType == .staticText, bar.contains(element.frame),
           element.label == self.app.navigationBars.firstMatch.identifier { return true }
        faults.append("\(screen): \(issue.compactDescription) on '\(element.label.prefix(40))'")
        return true
      }
    } catch {
      faults.append("\(screen): the audit did not run: \(error)")
    }
    // When a button below the screen does not move on a swipe, it can never be reached.
    var below = buttons.filter { !hit($0) && $0.frame.minY >= window.maxY - 1 && !tabs.contains($0.label) }
    // The list stays in the tree behind a sheet or a pushed screen: its rows are not this screen's, so the buttons the
    // plain list (S3) holds below the screen are left out of every other screen's probe.
    if screen == "S3" { Self.listBelow = Set(below.map(\.label)) } else { below.removeAll { Self.listBelow.contains($0.label) } }
    if let probe = below.first {
      let name = below.prefix(4).map { $0.identifier.isEmpty ? $0.label : $0.identifier }.filter { !$0.isEmpty }
      let before = probe.frame.minY
      // A finger drags the part that scrolls, above a pinned bar, the tab bar and the keyboard. A quick swipe that
      // starts on a button in a list does not scroll it in a test, though a finger does.
      let floor = ([barTop] + pins.map(\.minY) + (keyboard.isNull ? [] : [keyboard.minY])).min() ?? window.maxY
      let origin = app.coordinate(withNormalizedOffset: .zero)
      // The drag runs down the left margin, where no field, menu or button takes the press.
      let low = origin.withOffset(CGVector(dx: window.minX + 8, dy: max(floor - 30, window.minY + 120)))
      let high = origin.withOffset(CGVector(dx: window.minX + 8, dy: window.minY + 80))
      low.press(forDuration: 0.1, thenDragTo: high)
      sleep(1)
      // A list lets go of a row it scrolled far enough, so a row that is gone moved too.
      if probe.exists, probe.frame.minY == before { faults.append("\(screen): no swipe reaches \(name.joined(separator: "; "))") }
      high.press(forDuration: 0.1, thenDragTo: low)
    }
    return faults
  }


  /// The kit tab bar's `tab.` buttons, the system tab bar's, or a row of buttons at the bottom with one selected.
  /// `inner` lies inside `outer`, give or take less than one device pixel on each side. The lead's pick (25 Nov): the
  /// back arrow on Account stood 0.167 pt out of its Back button (the screen landed on a half pixel), and sub-pixel
  /// rounding cannot be seen; the owner's world-object check allows a small tolerance too. One pixel or more still fails.
  static func inside(_ inner: CGRect, _ outer: CGRect, pixel: CGFloat) -> Bool {
    let slack = pixel * 0.999
    return outer.insetBy(dx: -slack, dy: -slack).contains(inner)
  }

  /// The tolerance above: half a pixel out is inside; a full point (3 pixels at 3x) and 3 points are over.
  func testABoxOutByLessThanOnePixelCountsAsInside() {
    let back = CGRect(x: 16, y: 74, width: 153, height: 62.667)
    let arrow = { (x: CGFloat) in CGRect(x: x, y: 80, width: 42, height: 50.667) }
    XCTAssertTrue(Self.inside(arrow(16 - 0.167), back, pixel: 1.0 / 3))
    XCTAssertTrue(Self.inside(arrow(16 - 0.4), back, pixel: 1.0 / 2))
    XCTAssertFalse(Self.inside(arrow(16 - 1.0 / 3), back, pixel: 1.0 / 3))
    XCTAssertFalse(Self.inside(arrow(16 - 1), back, pixel: 1.0 / 3))
    XCTAssertFalse(Self.inside(arrow(16 - 1), back, pixel: 1.0 / 2))
    XCTAssertFalse(Self.inside(arrow(16 - 3), back, pixel: 1.0 / 3))
  }

  private func tabNames() -> [String] {
    let kit = app.buttons.matching(NSPredicate(format: "identifier BEGINSWITH 'tab.'")).allElementsBoundByIndex.map(\.identifier)
    if !kit.isEmpty { return kit }
    let system = app.tabBars.buttons.allElementsBoundByIndex.map(\.label)
    if !system.isEmpty { return system }
    let row = bottomRow()
    return row.contains(where: \.isSelected) ? row.map(\.label) : []
  }

  private func bottomRow() -> [XCUIElement] {
    let window = app.windows.firstMatch.frame
    let low = app.buttons.allElementsBoundByIndex
      .filter { $0.exists && !$0.label.isEmpty && $0.frame.minY > window.maxY - 260 && $0.frame.maxY <= window.maxY + 1
        && $0.frame.width < window.width / 2 }
    // The tab row is the lowest line of buttons; rows of a list that end near the bottom sit above it. At the largest
    // text size on a tall phone the tab buttons grow to about 140 points, so the row starts well above the last 140
    // points of the screen. A tab is never half the screen wide, so a list row scrolled under the bar is left out.
    guard let line = low.map(\.frame.midY).max() else { return [] }
    return low.filter { abs($0.frame.midY - line) < 15 }
  }

  /// A person can tap it: on screen and not under something. An element half off the screen has no point to tap.
  private func hit(_ e: XCUIElement) -> Bool {
    guard e.exists else { return false }
    let f = e.frame
    return !f.isEmpty && app.windows.firstMatch.frame.contains(CGPoint(x: f.midX, y: f.midY)) && e.isHittable
  }

  private func tabButton(_ name: String) -> XCUIElement {
    if name.hasPrefix("tab.") { return app.buttons[name] }
    if app.tabBars.firstMatch.exists { return app.tabBars.buttons[name] }
    return bottomRow().first { $0.label == name } ?? app.buttons[name].firstMatch
  }
}
