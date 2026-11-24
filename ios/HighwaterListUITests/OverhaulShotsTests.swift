import XCTest

/// Pictures of the five screens on the design board (List, Room, Item, Prices, Export), each opened straight to its
/// screen on the same seeded list, so every picture shows the same records. Skips itself unless SHOTS=1.
/// WIDTH (points) and TEXT_SIZE (a UIContentSizeCategory name) come from the test runner's environment; light or
/// dark is the simulator's own setting.
@MainActor final class OverhaulShotsTests: XCTestCase {
  static let screens = [("S3", "S03 List"), ("S4", "S04 Room"), ("S7", "S07 Item"), ("S10", "S10 Prices"), ("S17", "S17 Export")]

  func testBoardScreens() throws {
    let env = ProcessInfo.processInfo.environment
    try XCTSkipIf(env["SHOTS"] != "1", "SHOTS is not set")
    continueAfterFailure = false
    for (flag, name) in Self.screens {
      let app = XCUIApplication()
      app.launchArguments = ["-fresh", "-seed", "-fakeModel", "-offline", "-screen", flag]
      if let size = env["TEXT_SIZE"] { app.launchArguments += ["-UIPreferredContentSizeCategoryName", size] }
      if let width = env["WIDTH"] { app.launchArguments += ["-width", width] }
      app.launch()
      sleep(3)
      let shot = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
      shot.name = name
      shot.lifetime = .keepAlways
      add(shot)
      app.terminate()
    }
  }
}
