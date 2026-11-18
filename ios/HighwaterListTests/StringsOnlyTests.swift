import Foundation
import Testing
@testable import Highwater_List

/// Every user facing line comes from `shared/tables/strings.en.json`, the one source the web, Android and iPhone apps read.
/// Fails on a sentence written straight into a string literal in the screens, the UI parts or the data layer. Text only the
/// model reads lives in `AI/` and is not scanned. A line that has no key in the file ends with `// words-ok: no key` and is
/// listed in the log; a log or event name is not a sentence and passes.
struct StringsOnlyTests {
  static let sourceRoot = URL(fileURLWithPath: #filePath).deletingLastPathComponent().deletingLastPathComponent().appending(path: "HighwaterList")
  static let folders = ["Screens", "UI", "Data"]
  /// The seed and demo files hold walkthrough claim data, not screen words.
  static let skipFiles: Set<String> = ["ScreenSeed.swift", "DemoScript.swift", "DemoModel.swift"]

  /// Code words that look like text but are not shown: ids, keys, paths, enum values.
  nonisolated(unsafe) static let code = /^[\w.\/:#@%+*=-]*$|^(?:[a-z][\w-]*)(?: [a-z][\w-]*)*$/
  nonisolated(unsafe) static let sentence = /^[A-Z][a-z]+(?: [A-Za-z][\w']*)+|^[A-Z][a-z]+: |\b[a-z]{3,} [a-z]{3,}|[a-z]{3,}[.!?]$|^[A-Z][a-z]{2,}$/
  /// A string right after one of these calls is a key, an id, a log or event name, or an icon name.
  nonisolated(unsafe) static let idCall = /(?:S\.t|log|logEvent|accessibilityIdentifier|systemName|named|forKey|key|Icon|T\.icon)\(\s*$/

  /// Every string literal of one line with its text, interpolations written as X. A nested literal inside an
  /// interpolation comes out as its own entry. Anything after `//` outside a literal is left off.
  static func literals(in line: String) -> [(text: String, before: String)] {
    let chars = Array(line)
    var out: [(String, String)] = []

    func string(from start: Int) -> (text: String, end: Int) {
      var i = start + 1
      var text = ""
      while i < chars.count {
        let c = chars[i]
        if c == "\\", i + 1 < chars.count {
          if chars[i + 1] == "(" {
            var depth = 1
            var j = i + 2
            while j < chars.count, depth > 0 {
              if chars[j] == "\"" {
                let inner = string(from: j)
                out.append((inner.text, String(chars[0..<j])))
                j = inner.end + 1
                continue
              }
              if chars[j] == "(" { depth += 1 } else if chars[j] == ")" { depth -= 1 }
              j += 1
            }
            text += "X"
            i = j
            continue
          }
          text.append(chars[i + 1])
          i += 2
          continue
        }
        if c == "\"" { return (text, i) }
        text.append(c)
        i += 1
      }
      return (text, chars.count)
    }

    var i = 0
    while i < chars.count {
      if chars[i] == "/", i + 1 < chars.count, chars[i + 1] == "/" { break }
      if chars[i] == "\"" {
        let at = i
        let s = string(from: i)
        out.append((s.text, String(chars[0..<at])))
        i = s.end + 1
        continue
      }
      i += 1
    }
    return out
  }

  static func faults() throws -> [String] {
    var out: [String] = []
    for folder in folders {
      let dir = sourceRoot.appending(path: folder)
      let names = try FileManager.default.contentsOfDirectory(atPath: dir.path).filter { $0.hasSuffix(".swift") && !skipFiles.contains($0) }.sorted()
      for name in names {
        let lines = try String(contentsOf: dir.appending(path: name), encoding: .utf8).components(separatedBy: "\n")
        for (n, raw) in lines.enumerated() {
          let trimmed = raw.trimmingCharacters(in: .whitespaces)
          if trimmed.hasPrefix("///") || trimmed.hasPrefix("import ") || raw.contains("words-ok") { continue }
          for (text, before) in literals(in: raw) {
            if before.firstMatch(of: idCall) != nil { continue }
            if text.firstMatch(of: code) != nil { continue }
            if text.firstMatch(of: sentence) != nil { out.append("\(folder)/\(name):\(n + 1) \(text.prefix(70))") }
          }
        }
      }
    }
    return out
  }

  @Test func noTextWrittenStraightIntoAScreen() throws {
    let found = try Self.faults()
    #expect(found.isEmpty, "\(found.count) lines written straight into Swift:\n\(found.joined(separator: "\n"))")
  }

  /// The marks left. Four lines name an Apple only thing (Sign in with Apple, Apple's on device model, the iOS Settings
  /// button, the DEBUG demo line) and stay in the code. Three are reasons under a greyed button that no key in the shared
  /// file says yet; they are listed in the log for the lead. Every other line reads a key.
  static let appleOnly = ["Sign in with Apple", "Apple Foundation Models", "Open Settings", "microwave 2 years"]
  static let noKeyYet = ["Pick what to make first.", "Every row has a price.", "Type a few words first."]

  static func marks() throws -> [String] {
    var out: [String] = []
    for folder in folders {
      let dir = sourceRoot.appending(path: folder)
      for name in try FileManager.default.contentsOfDirectory(atPath: dir.path).filter({ $0.hasSuffix(".swift") }).sorted() {
        let lines = try String(contentsOf: dir.appending(path: name), encoding: .utf8).components(separatedBy: "\n")
        for (n, raw) in lines.enumerated() where raw.contains("words-ok: no key") { out.append("\(folder)/\(name):\(n + 1) \(raw.trimmingCharacters(in: .whitespaces))") }
      }
    }
    return out
  }

  @Test func onlyIPhoneOnlyLinesKeepTheNoKeyMark() throws {
    let rest = try Self.marks().filter { line in !(Self.appleOnly + Self.noKeyYet).contains { line.contains($0) } }
    #expect(rest.isEmpty, "\(rest.count) marked lines have a key in the shared file:\n\(rest.joined(separator: "\n"))")
    let marks = try Self.marks()
    #expect(marks.count == 7, "marks left: \(marks)")  // 4 Apple only lines and 3 reasons with no key yet
  }

  @Test func theScannerSeesASentenceAndLeavesTheRest() {
    func hit(_ line: String) -> Bool {
      Self.literals(in: line).contains { text, before in
        before.firstMatch(of: Self.idCall) == nil && text.firstMatch(of: Self.code) == nil && text.firstMatch(of: Self.sentence) != nil
      }
    }
    #expect(hit(#"Text("Add your policy number.")"#))
    #expect(hit(#"Button("Delete room") { }"#))
    #expect(hit(#"let w = "Page \(p.number)""#))
    #expect(hit(#"x = flag ? "Signed in" : S.t("more.google")"#))
    #expect(hit(#"Text("Money: \(a), \(b) decimal places")"#))
    #expect(hit(#"Text("Room: \(name)")"#))
    #expect(!hit(#"Text(S.t("list.empty"))"#))
    #expect(!hit(#".accessibilityIdentifier("S3.list")"#))
    #expect(!hit(#"log("Photo was not saved")"#))
    #expect(!hit(#"let a = 1 // Not a sentence in code"#))
    #expect(!hit(#"let u = "https://example.com/a""#))
  }

  /// The barred word stays out of the iPhone code and its tests (lead, 18 Nov): the built in claim, photo and booklet are
  /// the walkthrough ones, and the booklet button reads the same key as web and Android.
  @Test func noBarredWordAndTheBookletButtonReadsTheWalkthroughKey() throws {
    let root = Self.sourceRoot.deletingLastPathComponent()
    let barred = ["s", "a", "m", "p", "l", "e"].joined()
    var found: [String] = []
    for dir in ["HighwaterList", "HighwaterListTests", "HighwaterListUITests"] {
      let base = root.appending(path: dir)
      for f in (FileManager.default.enumerator(atPath: base.path)?.allObjects as? [String] ?? []) where f.hasSuffix(".swift") {
        let text = try String(contentsOf: base.appending(path: f), encoding: .utf8)
        if text.range(of: barred, options: .caseInsensitive) != nil { found.append("\(dir)/\(f)") }
      }
    }
    #expect(found.isEmpty, "\(found)")
    let booklet = try String(contentsOf: Self.sourceRoot.appending(path: "Screens/S13Booklet.swift"), encoding: .utf8)
    #expect(booklet.contains(#"S.t("booklet.use_walkthrough")"#))
  }

  /// Every key the Swift code asks for exists, so no key shows as itself on a screen.
  @Test func everyKeyAskedForIsInTheFile() throws {
    let table = S.table.table
    var missing: [String] = []
    for folder in Self.folders + ["AI"] {
      let dir = Self.sourceRoot.appending(path: folder)
      for name in try FileManager.default.contentsOfDirectory(atPath: dir.path).filter({ $0.hasSuffix(".swift") }).sorted() {
        let text = try String(contentsOf: dir.appending(path: name), encoding: .utf8)
        for m in text.matches(of: /\bS\.t\("([\w.]+)"/) where table[String(m.1)] == nil { missing.append("\(folder)/\(name): \(m.1)") }
      }
    }
    for c in ["US", "CA", "AU", "NZ", "JM", "GB", "IE", "FR", "DE", "MX", "BS", "BB", "TT", "ZZ"] where table["country.\(c)"] == nil { missing.append("country.\(c)") }
    for f in ["F1_photo", "F2_line", "F3_note", "F4_booklet", "F5_page", "F6_letter", "F7_room", "F8_price"] where table["up.feature_\(f)"] == nil { missing.append("up.feature_\(f)") }
    #expect(missing.isEmpty, "\(missing)")
  }
}
