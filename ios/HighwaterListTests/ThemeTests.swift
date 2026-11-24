import Foundation
import SwiftUI
import Testing
@testable import Highwater_List

/// The palette is the design hand off's: `ios/HighwaterListTests/Design/highwater-list-tokens.json` holds the light and dark values of
/// each colour role.
@MainActor
struct ThemeTests {
  static let colors: [String: (light: UInt32, dark: UInt32)] = {
    let root = URL(fileURLWithPath: #filePath).deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent()
    guard let data = try? Data(contentsOf: root.appending(path: "ios/HighwaterListTests/Design/highwater-list-tokens.json")),
          let json = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
          let list = json["colors"] as? [[String: Any]] else { return [:] }
    var out: [String: (UInt32, UInt32)] = [:]
    func value(_ any: Any?) -> UInt32? { (any as? String).flatMap { UInt32($0.dropFirst(), radix: 16) } }
    for item in list {
      if let name = item["token"] as? String, let light = value(item["light"]), let dark = value(item["dark"]) {
        out[String(name.dropFirst(2))] = (light, dark)
      }
    }
    return out
  }()

  /// The colour's value in light or dark mode.
  static func hex(_ c: Color, dark: Bool = false) -> UInt32 {
    var r: CGFloat = 0, g: CGFloat = 0, b: CGFloat = 0, a: CGFloat = 0
    UIColor(c).resolvedColor(with: UITraitCollection(userInterfaceStyle: dark ? .dark : .light)).getRed(&r, green: &g, blue: &b, alpha: &a)
    return (UInt32((r * 255).rounded()) << 16) | (UInt32((g * 255).rounded()) << 8) | UInt32((b * 255).rounded())
  }

  @Test func paletteMatchesTheDesignTokensInLightAndDark() throws {
    #expect(Self.colors.count == 20, "highwater-list-tokens.json not found or incomplete")
    let p = T.p
    let pairs: [(String, Color)] = [
      ("bg", p.background), ("surface", p.surface), ("raised", p.raised), ("text", p.text), ("text2", p.secondText),
      ("line", p.line), ("hair", p.hair), ("main", p.main), ("main-text", p.mainText), ("main-edge", p.mainEdge),
      ("link", p.link), ("ok", p.ok), ("device", p.deviceChip), ("device-text", p.deviceChipText), ("cloud", p.cloudChip),
      ("cloud-text", p.cloudChipText), ("wait", p.waiting), ("wait-text", p.waitingText), ("error", p.error),
      ("hero-fill", p.heroFill),
    ]
    for (name, color) in pairs {
      let token = try #require(Self.colors[name], "--\(name) missing in the tokens file")
      #expect(Self.hex(color) == token.light, "--\(name) light: app \(String(Self.hex(color), radix: 16)), tokens \(String(token.light, radix: 16))")
      #expect(Self.hex(color, dark: true) == token.dark, "--\(name) dark: app \(String(Self.hex(color, dark: true), radix: 16)), tokens \(String(token.dark, radix: 16))")
    }
  }

  @Test func theLaunchFlagForAnotherPaletteIsGone() throws {
    let root = URL(fileURLWithPath: #filePath).deletingLastPathComponent().deletingLastPathComponent()
    let files = FileManager.default.enumerator(at: root.appending(path: "HighwaterList"), includingPropertiesForKeys: nil)!.compactMap { $0 as? URL }.filter { $0.pathExtension == "swift" }
    #expect(files.count > 40)
    for f in files {
      let text = try String(contentsOf: f, encoding: .utf8)
      #expect(!text.contains("-palette"), "\(f.lastPathComponent) still reads a palette flag")
      #expect(!text.contains("dryLand") && !text.contains("blueTarp"), "\(f.lastPathComponent) still has palette B or C")
    }
  }

  @Test func theWordsComeFromTheSharedFile() {
    #expect(S.t("common.cancel") == "Cancel")
    #expect(S.t("list.items", ["n": 0]) == "0 items")
    #expect(S.t("list.items", ["n": 1]) == "1 item")
    #expect(S.t("list.items", ["n": 2]) == "2 items")
    #expect(S.t("doubles.pairs", ["n": 1]) == "1 pair")
    #expect(S.t("send.no_age", ["n": 2]) == "2 items have no age")
    #expect(S.t("room.delete_refused", ["n": 1]) == "Move or delete its 1 item first")
    #expect(S.t("not.a.key") == "not.a.key")
  }

  @Test func theOfferCheckCitesTheSharedSources() {
    let r = Rig()
    #expect(r.app.offerSources.sources.first?.id == "UP-DB")
    #expect(r.app.offerSources.cited("flat").hasSuffix("(United Policyholders, Depreciation Basics)"))
  }
}
