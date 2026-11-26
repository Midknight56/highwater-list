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
}
