import Foundation
import HighwaterLogic

/// The words of the app, read from `shared/tables/strings.en.json` as the web app reads them.
/// `S.t("list.items", ["n": 2])` gives "2 items". A key that is not in the file shows as the key.
nonisolated enum S {
  nonisolated(unsafe) static var table = WordTable(
    url: Bundle.main.url(forResource: "shared", withExtension: nil)?.appending(path: "tables/strings.en.json") ?? URL(fileURLWithPath: "/dev/null"))

  static func t(_ key: String, _ vars: [String: Any] = [:]) -> String {
    table.text(key, vars.mapValues { "\($0)" })
  }
}

/// "1 item", "2 items".
func counted(_ n: Int, _ word: String, plural: String? = nil) -> String {
  n == 1 ? "1 \(word)" : "\(n) \(plural ?? word + "s")"
}
