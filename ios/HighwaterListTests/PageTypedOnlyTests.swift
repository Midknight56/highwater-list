import Foundation
import Testing

/// The personal page is typed on iPhone (spec A line 438: "No; typed"; line 1220: F5 "Not offered (typed)"). The screen
/// offers no photo, and no F5 page read code is left behind.
struct PageTypedOnlyTests {
  static let ios = URL(fileURLWithPath: #filePath).deletingLastPathComponent().deletingLastPathComponent()

  func text(_ path: String) throws -> String { try String(contentsOf: Self.ios.appending(path: path), encoding: .utf8) }

  @Test func thePageScreenOffersTypingOnly() throws {
    let page = try text("HighwaterList/Screens/S12Page.swift")
    for word in ["PhotosPicker", "Camera", "camera", "photo", "page_read"] { #expect(!page.contains(word), "S12Page has \(word)") }
  }

  @Test func noF5PageReadCodeIsLeft() throws {
    let checks = try text("HighwaterLogic/Sources/HighwaterLogic/AIChecks.swift")
    for word in ["checkF5", "PageAnswer", "PageForm"] { #expect(!checks.contains(word), "AIChecks has \(word)") }
  }
}
