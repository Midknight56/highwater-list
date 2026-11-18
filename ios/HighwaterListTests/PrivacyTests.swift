import Foundation
import Testing
@testable import Highwater_List

/// The Privacy row opens the policy page the web build makes from PRIVACY.md (shared/tables/app.json privacy_url, as
/// Android ScreensMore.kt and web S19More.tsx), and PRIVACY.md names every event the app may send.
struct PrivacyTests {
  static let repo = URL(fileURLWithPath: #filePath).deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent()

  @Test func thePolicyAddressComesFromAppJson() {
    #expect(AppInfo.privacyURL == URL(string: "https://highwater-list.web.app/privacy"))
  }

  @Test func theMoreScreenHasThePrivacyRowOpeningThatAddress() throws {
    let more = try String(contentsOf: Self.repo.appending(path: "ios/HighwaterList/Screens/S19More.swift"), encoding: .utf8)
    #expect(more.contains(#"S.t("more.privacy")"#))
    #expect(more.contains("AppInfo.privacyURL"))
  }

  @Test func privacyMdNamesEveryEventInTheTable() throws {
    let policy = try String(contentsOf: Self.repo.appending(path: "PRIVACY.md"), encoding: .utf8)
    let table = try JSONSerialization.jsonObject(with: Data(contentsOf: Self.repo.appending(path: "shared/tables/events.json"))) as! [String: Any]
    let missing = table.keys.filter { !$0.hasPrefix("$") && !policy.contains($0) }.sorted()
    #expect(missing.isEmpty, "\(missing)")
  }
}
