import XCTest

@MainActor
final class LetterOpeningTests: XCTestCase {
  func testTheCheckedOpeningAppearsAboveTheStandardLetter() {
    let app = XCUIApplication()
    app.launchArguments = ["-fresh", "-seed", "-noLetter", "-fakeModel", "-screen", "S16"]
    app.launch()

    let write = app.buttons["Write it"]
    XCTAssertTrue(write.waitForExistence(timeout: 15))
    write.tap()

    let opening = app.staticTexts.matching(NSPredicate(format: "label BEGINSWITH %@", "Please help me with my claim after the ")).firstMatch
    let body = app.staticTexts.matching(NSPredicate(format: "label BEGINSWITH %@", "I am writing about the loss at my home on ")).firstMatch
    XCTAssertTrue(opening.waitForExistence(timeout: 15))
    XCTAssertTrue(body.exists)
    XCTAssertLessThan(opening.frame.minY, body.frame.minY)
    XCTAssertTrue(app.staticTexts["On this device"].exists)
  }
}
