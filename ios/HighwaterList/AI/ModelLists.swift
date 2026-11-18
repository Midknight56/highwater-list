import Foundation
import HybridKit

/// The cloud model lists. Remote Config keys `cloud_models_light` and `cloud_models_heavy` decide, through the kit's
/// allow list check. Their defaults are read from `shared/tables/model-allowlist.json`, so no model name is typed in
/// Swift. The cloud stays off until a fetch worked, so a default is never the list a call uses before a fetch.
enum ModelLists {
  nonisolated static let lightKey = "cloud_models_light"
  nonisolated static let heavyKey = "cloud_models_heavy"

  static func allow(shared: URL) -> [String] {
    (try? JSONDecoder().decode([String].self, from: Data(contentsOf: shared.appending(path: "tables/model-allowlist.json")))) ?? []
  }

  /// The in app Remote Config defaults: the app's cloud switch off, and both lists as the allow list in file order.
  static func remoteDefaults(shared: URL) -> [String: String] {
    let names = allow(shared: shared).joined(separator: ",")
    return [KitConfig.cloudEnabledKey: "false", lightKey: names, heavyKey: names]
  }
}
