import XCTest

@MainActor
final class BookletQuotaTests: XCTestCase {
  func testThePolicyShowsWhenTheBookletWillRetry() throws {
    continueAfterFailure = false
    let app = XCUIApplication()
    app.launchArguments = ["-fresh", "-seed", "-fakeCloud", "-fakeModel", "-demoBookletQuota", "-screen", "S11"]
    app.launch()

    let add = app.buttons["Add the policy booklet (PDF)"]
    XCTAssertTrue(add.waitForExistence(timeout: 20))
    add.tap()
    let walkthrough = app.buttons["Use the walkthrough booklet"]
    XCTAssertTrue(walkthrough.waitForExistence(timeout: 10))
    walkthrough.tap()

    let build = app.buttons["Make the send file"]
    XCTAssertTrue(build.waitForExistence(timeout: 10))
    if !build.isHittable { app.swipeUp() }
    build.tap()
    let send = app.buttons["up.send"]
    XCTAssertTrue(send.waitForExistence(timeout: 10))
    if !send.isHittable { app.swipeUp() }
    send.tap()
    let saved = app.staticTexts.containing(NSPredicate(format: "label BEGINSWITH %@", "Saved. It will be read")).firstMatch
    XCTAssertTrue(saved.waitForExistence(timeout: 10))
    app.buttons["Done"].tap()

    let quota = app.staticTexts.containing(NSPredicate(format: "label BEGINSWITH %@", "Waiting for the cloud. Saved. Next try ")).firstMatch
    let waiting = app.staticTexts["Waiting"]
    let waitLine = XCTNSPredicateExpectation(predicate: NSPredicate { _, _ in quota.exists || waiting.exists }, object: nil)
    XCTAssertEqual(XCTWaiter.wait(for: [waitLine], timeout: 10), .completed)
    try attachWindowScreenshot("Policy after booklet quota response", of: app, to: self)
    XCTAssertTrue(quota.exists, "Expected the saved booklet's next try time")
    XCTAssertTrue(quota.label.contains("Thu "), "Expected the next try line to include Thursday: \(quota.label)")
  }
}
