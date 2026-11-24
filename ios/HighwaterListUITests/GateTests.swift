import XCTest

/// The model gate with no model: Check again checks again and then says so under the button, and VoiceOver reads it.
/// Before, the press showed nothing.
@MainActor
final class GateTests: XCTestCase {
  func testCheckAgainWithNoModelSaysItIsStillMissing() {
    let app = XCUIApplication()
    app.launchArguments = ["-fakeModel", "-offline", "-seed", "-screen", "S20", "-modelMissing"]
    app.launch()
    let check = app.buttons["Check again"]
    XCTAssertTrue(check.waitForExistence(timeout: 10))
    let line = app.staticTexts["gate.still_none"]
    XCTAssertFalse(line.exists)
    check.tap()
    XCTAssertTrue(line.waitForExistence(timeout: 5))
    XCTAssertEqual(line.label, "Checked just now: still no on device model.")
  }
}
