import UIKit
import XCTest

@MainActor
final class IPadTopScreenTests: XCTestCase {
  func testListClearsTheWindowControls() throws {
    try checkTab("List", id: "list", screen: "S3")
  }

  func testPolicyClearsTheWindowControls() throws {
    try checkTab("Policy", id: "policy", screen: "S11")
  }

  func testSendClearsTheWindowControls() throws {
    try checkTab("Send", id: "send", screen: "S15")
  }

  func testMoreClearsTheWindowControls() throws {
    try checkTab("More", id: "more", screen: "S19")
  }

  func testAddRoomSheetClearsTheWindowControls() throws {
    let app = try launch("S3add")
    try checkClearance(of: app.buttons["Cancel"], on: "Add room (S3add)", in: app)
  }

  func testDamageChoiceSheetClearsTheWindowControls() throws {
    let app = try launch("Sdamage")
    try checkClearance(of: app.staticTexts["What happened to these items?"], on: "Damage choice (Sdamage)", in: app)
  }

  private func launch(_ screen: String) throws -> XCUIApplication {
    #if targetEnvironment(simulator)
    // The app can report the phone idiom in iPad compatibility mode.
    let isPad = ProcessInfo.processInfo.environment["SIMULATOR_MODEL_IDENTIFIER"]?.hasPrefix("iPad") == true
      || UIDevice.current.userInterfaceIdiom == .pad
    #else
    let isPad = UIDevice.current.userInterfaceIdiom == .pad
    #endif
    try XCTSkipUnless(isPad, "Window controls are tested on iPad.")
    continueAfterFailure = false

    let app = XCUIApplication()
    app.launchArguments = ["-fresh", "-offline", "-seed", "-fakeModel", "-screen", screen]
    app.launch()
    return app
  }

  private func checkTab(_ name: String, id: String, screen: String) throws {
    let app = try launch(screen)
    let tab = app.buttons["tab.\(id)"]
    XCTAssertTrue(tab.waitForExistence(timeout: 5), "\(name) tab is missing.")
    XCTAssertTrue(tab.isSelected, "\(name) tab is not selected.")
    try checkClearance(of: app.staticTexts["Highwater List"], on: "\(name) (\(screen))", in: app)
  }

  private func checkClearance(of element: XCUIElement, on screen: String, in app: XCUIApplication) throws {
    XCTAssertTrue(element.waitForExistence(timeout: 5), "\(screen) header element is missing.")
    let window = app.windows.firstMatch
    XCTAssertTrue(window.exists)
    let windowFrame = window.frame
    XCTAssertFalse(windowFrame.isEmpty)
    try attachWindowScreenshot(screen, of: app, to: self)

    let headerFrame = element.frame
    XCTAssertFalse(headerFrame.isEmpty)
    XCTAssertTrue(windowFrame.contains(headerFrame), "\(screen) header frame \(headerFrame) is outside \(windowFrame).")
    let controls = CGRect(x: windowFrame.minX, y: windowFrame.minY, width: 72, height: 84)
    XCTAssertFalse(headerFrame.intersects(controls), "\(screen) header frame \(headerFrame) overlaps window controls \(controls).")
  }
}
