import XCTest

@MainActor
final class PhotoProposalTests: XCTestCase {
  func testThePhotoProposalEditorShowsItsSourceBeforeSave() {
    let app = XCUIApplication()
    app.launchArguments = ["-fresh", "-seed", "-fakeModel", "-fakeCloud", "-screen", "S4"]
    app.launch()

    let proposal = app.buttons.matching(NSPredicate(format: "label CONTAINS %@ AND label CONTAINS %@", "Floor lamp", "In the cloud")).firstMatch
    XCTAssertTrue(proposal.waitForExistence(timeout: 15))
    proposal.tap()
    let name = app.textFields.matching(NSPredicate(format: "value == %@", "Floor lamp")).firstMatch
    XCTAssertTrue(name.waitForExistence(timeout: 10))
    XCTAssertTrue(app.staticTexts["In the cloud"].firstMatch.isHittable)
    XCTAssertTrue(app.buttons["Save"].exists)
  }

  func testTheCropReviewShowsTheSourceBeforeKeep() {
    let app = XCUIApplication()
    app.launchArguments = ["-fresh", "-seed", "-fakeModel", "-fakeCloud", "-demo", "-screen", "S5"]
    app.launch()

    let review = app.buttons["Review photo"]
    XCTAssertTrue(review.waitForExistence(timeout: 15))
    review.tap()
    app.buttons["Review crop"].tap()
    let send = app.buttons["up.send"]
    XCTAssertTrue(send.waitForExistence(timeout: 10))
    app.scrollViews.buttons["I checked this image. It has no personal or confidential content."].firstMatch.tap()
    send.tap()

    let chip = app.staticTexts["In the cloud"].firstMatch
    XCTAssertTrue(chip.waitForExistence(timeout: 20))
    let keep = app.buttons["Keep"].firstMatch
    XCTAssertTrue(keep.exists)
    XCTAssertLessThan(chip.frame.minY, keep.frame.minY)
  }
}
