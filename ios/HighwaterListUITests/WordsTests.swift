import XCTest

/// No unfilled word form, like "{n|item|items}" or "{name}", reaches any main screen.
@MainActor
final class UnfilledWordsTests: XCTestCase {
  override func setUp() { continueAfterFailure = true }

  /// The launch flags of every main screen, the same ones the picture script uses.
  static let screens: [(id: String, flags: [String])] = [
    ("S3", []), ("S4", []), ("S5", ["-demo"]), ("S6", ["-demo"]), ("S7", []), ("S8", []), ("S9", []), ("S10", []),
    ("S11", []), ("S12", []), ("S13", ["-demo"]), ("S14", []), ("S15", []), ("S16", []), ("S17", []), ("S18", []),
    ("S19", []), ("S20", []), ("S21send", []), ("S21", []), ("S22", []), ("S23", []), ("S24", []),
  ]

  func testNoUnfilledWordsOnAnyMainScreen() {
    var found: [String] = []
    for (id, flags) in Self.screens {
      let app = XCUIApplication()
      app.launchArguments = ["-seed", "-fakeCloud", "-fakeModel"] + flags + ["-screen", id]
      app.launch()
      XCTAssertTrue(app.windows.firstMatch.waitForExistence(timeout: 15), "\(id): no window")
      sleep(4)
      let raw = app.descendants(matching: .any).allElementsBoundByIndex.map(\.label).filter { $0.contains("{") }
      if !raw.isEmpty { found.append("\(id): \(raw)") }
      checkNoSlots(app, id)
      app.terminate()
    }
    XCTAssertEqual(found, [], "unfilled words on screen")
  }
}
