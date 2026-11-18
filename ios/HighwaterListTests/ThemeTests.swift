import Foundation
import SwiftUI
import Testing
@testable import Highwater_List

/// The one palette is the web's: `web/src/ui/tokens.css` names the same values.
@MainActor
struct ThemeTests {
  static let tokens: String = {
    let root = URL(fileURLWithPath: #filePath).deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent()
    return (try? String(contentsOf: root.appending(path: "web/src/ui/tokens.css"), encoding: .utf8)) ?? ""
  }()

  static func web(_ name: String) -> UInt32? {
    guard let r = tokens.range(of: "--\(name): #", options: .literal) else { return nil }
    return UInt32(tokens[r.upperBound...].prefix(6), radix: 16)
  }

  static func hex(_ c: Color) -> UInt32 {
    var r: CGFloat = 0, g: CGFloat = 0, b: CGFloat = 0, a: CGFloat = 0
    UIColor(c).getRed(&r, green: &g, blue: &b, alpha: &a)
    return (UInt32((r * 255).rounded()) << 16) | (UInt32((g * 255).rounded()) << 8) | UInt32((b * 255).rounded())
  }

  @Test func paletteMatchesTheWebTokens() throws {
    #expect(!Self.tokens.isEmpty, "tokens.css not found")
    let p = T.p
    let pairs: [(String, Color)] = [
      ("bg", p.background), ("surface", p.surface), ("raised", p.raised), ("text", p.text), ("text2", p.secondText),
      ("line", p.line), ("main", p.main), ("main-text", p.mainText), ("device", p.deviceChip), ("device-text", p.deviceChipText),
      ("cloud", p.cloudChip), ("cloud-text", p.cloudChipText), ("wait", p.waiting), ("wait-text", p.waitingText),
      ("error", p.error), ("hero-fill", p.heroFill),
    ]
    for (name, color) in pairs {
      let web = try #require(Self.web(name), "--\(name) missing in tokens.css")
      #expect(Self.hex(color) == web, "--\(name): app \(String(Self.hex(color), radix: 16)), web \(String(web, radix: 16))")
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
