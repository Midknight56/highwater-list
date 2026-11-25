import UIKit
import XCTest

/// One real call on the device model and one on a cloud model, with no scripted model. It skips itself unless the
/// App Check debug token is in its own environment. The token goes to the app by launch environment and is never
/// printed, logged or shown. Free tier only: two calls, no loops.
@MainActor
final class RealModelProofTests: XCTestCase {
  private var token = ""

  override func setUpWithError() throws {
    #if targetEnvironment(simulator)
    guard ProcessInfo.processInfo.environment["PHONE_FAKE"] == "1" else {
      throw XCTSkip("Real model proof runs require a physical device by default")
    }
    #endif
    continueAfterFailure = false
    token = ProcessInfo.processInfo.environment["FIRAAppCheckDebugToken"] ?? ""
    try XCTSkipIf(token.isEmpty, "FIRAAppCheckDebugToken is not set")
  }

  /// No `-fakeModel`, no `-fakeCloud`: the backend is the real one, in the region the cloud is offered in.
  private func launch(screen: String) -> XCUIApplication {
    let app = XCUIApplication()
    app.launchEnvironment["FIRAAppCheckDebugToken"] = token
    app.launchArguments = ["-fresh", "-seed", "-cloudConsent", "-screen", screen, "-AppleLocale", "en_CA", "-AppleLanguages", "(en)"]
    app.launch()
    return app
  }

  private func has(_ app: XCUIApplication, _ words: String) -> XCUIElement {
    app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS %@", words)).firstMatch
  }

  private func windowPNG(_ app: XCUIApplication) throws -> Data {
    let screenshot = XCUIScreen.main.screenshot()
    let image = try XCTUnwrap(screenshot.image.cgImage, "Could not read the screen screenshot")
    let scale = UIScreen.main.scale
    let frame = app.windows.firstMatch.frame
    let screen = CGRect(x: 0, y: 0, width: image.width, height: image.height)
    let crop = frame.applying(CGAffineTransform(scaleX: scale, y: scale)).integral.intersection(screen)

    if crop == screen { return screenshot.pngRepresentation }
    let window = try XCTUnwrap(image.cropping(to: crop), "Could not crop the screenshot to the app window")
    return try XCTUnwrap(UIImage(cgImage: window).pngData(), "Could not encode the proof screenshot")
  }

  private func save(_ app: XCUIApplication, _ name: String) throws {
    checkNoSlots(app, name)
    let png = try windowPNG(app)
    let attachment = XCTAttachment(data: png, uniformTypeIdentifier: "public.png")
    attachment.name = name
    attachment.lifetime = .keepAlways
    add(attachment)
    if let dir = ProcessInfo.processInfo.environment["REAL_PROOF_DIR"], !dir.isEmpty {
      try? png.write(to: URL(fileURLWithPath: dir).appending(path: "\(name).png"))
    }
  }

  func testATypedLineIsReadByTheDeviceModel() throws {
    let app = launch(screen: "S6")
    let field = app.textFields.firstMatch
    XCTAssertTrue(field.waitForExistence(timeout: 30), "no line field")
    field.tap()
    field.typeText("microwave 2 years, 2 bar stools")
    app.buttons["Add"].tap()
    let chip = has(app, "On this device")
    XCTAssertTrue(chip.waitForExistence(timeout: 120), "no row came back with the device chip")
    XCTAssertFalse(has(app, "In the cloud").exists, "a device line shows the cloud chip")
    try save(app, "real-device-line")
  }

  func testOneCloudCallAnswersWithTheCloudChip() throws {
    let app = launch(screen: "S20")
    let button = app.buttons["gate.try_cloud"]
    XCTAssertTrue(button.waitForExistence(timeout: 30), "no cloud button")
    // The button turns on only after a real Remote Config fetch says the cloud is on in this region.
    let on = NSPredicate(format: "isEnabled == true")
    expectation(for: on, evaluatedWith: button)
    waitForExpectations(timeout: 90)
    button.tap()
    let send = app.buttons["up.send"]
    XCTAssertTrue(send.waitForExistence(timeout: 20), "no send sheet")
    send.tap()
    let result = app.staticTexts["gate.result"]
    XCTAssertTrue(result.waitForExistence(timeout: 120), "no cloud answer: \(has(app, "did not answer").exists ? "the model did not answer" : "nothing on screen")")
    XCTAssertTrue(has(app, "In the cloud").exists, "the answer does not show the cloud chip")
    XCTAssertTrue(app.staticTexts["gate.result_model"].exists, "no model name from the answer")
    try save(app, "real-cloud-call")
  }
}
