import Foundation
import HighwaterLogic

/// The words of the app, read from `shared/tables/strings.en.json` as the web app reads them.
/// `S.t("list.items", ["n": 2])` gives "2 items". A key that is not in the file shows as the key.
nonisolated enum S {
  /// One table for the screens and for the logic package, which writes due dates, the letter, the CSV and byte counts.
  static var table: WordTable {
    get { LogicWords.table }
    set { LogicWords.table = newValue }
  }

  static func t(_ key: String, _ vars: [String: Any] = [:]) -> String {
    table.text(key, vars.mapValues { "\($0)" })
  }

  static func featureTitle(_ feature: String) -> String {
    if feature == AIService.modelTestFeature { return "Kitchen model test" }  // words-ok: iOS model test label
    return table.table["up.feature_\(feature)"] ?? t("up.feature")
  }

  static let lineFollowUp = "If the first read needs a second pass"  // words-ok: iOS typed line preview
  static let cloudBusy = "The cloud is busy."  // words-ok: iOS cloud failure
  static let lineCloudBusy = "The cloud is busy. Your line is saved as one row."  // words-ok: iOS typed line fallback
  static let requestTooLarge = "The request is too large."  // words-ok: iOS cloud failure
  static let requestTimedOut = "The request did not finish in time."  // words-ok: iOS cloud failure
}

/// The app's names, read from `shared/tables/app.json` as the web app reads them.
nonisolated enum AppInfo {
  private static let values: [String: String] = {
    let url = Bundle.main.url(forResource: "shared", withExtension: nil)?.appending(path: "tables/app.json")
    return url.flatMap { try? Data(contentsOf: $0) }.flatMap { try? JSONDecoder().decode([String: String].self, from: $0) } ?? [:]
  }()

  static var name: String { values["app_name"] ?? "app_name" }
  static var shortName: String { values["short_name"] ?? "short_name" }
  static var version: String { values["version"] ?? "version" }
  /// The policy page the web build makes from PRIVACY.md.
  static var privacyURL: URL? { values["privacy_url"].flatMap(URL.init(string:)) }
}

/// "1 item", "2 items".
func counted(_ n: Int, _ word: String, plural: String? = nil) -> String {
  n == 1 ? "1 \(word)" : "\(n) \(plural ?? word + "s")"
}
