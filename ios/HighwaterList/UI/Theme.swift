import CoreText
import SwiftUI

/// The three palettes of spec 11b, no grey anywhere. Palette A, High Water, is the default. A swap is this one
/// file: `T.p` reads the palette named by the `-palette A|B|C` launch flag, or A.
struct Palette {
  var name: String
  var dark: Bool
  var background: Color
  var surface: Color
  var raised: Color
  var text: Color
  var secondText: Color
  /// Second text on the raised surface (palette C needs white there for contrast).
  var secondOnRaised: Color
  var line: Color
  var main: Color
  var mainText: Color
  var deviceChip: Color
  var deviceChipText: Color
  var cloudChip: Color
  var cloudChipText: Color
  var waiting: Color
  var waitingText: Color
  var error: Color
  var errorOnRaised: Color
  var heroFill: Color

  static let highWater = Palette(
    name: "A", dark: true,
    background: Color(hex: 0x0B2233), surface: Color(hex: 0x12384C), raised: Color(hex: 0x1A4A62),
    text: Color(hex: 0xF3FAFF), secondText: Color(hex: 0xB8D3E0), secondOnRaised: Color(hex: 0xB8D3E0),
    line: Color(hex: 0x2C6480), main: Color(hex: 0xFFB020), mainText: Color(hex: 0x0B2233),
    deviceChip: Color(hex: 0x5FE0C0), deviceChipText: Color(hex: 0x0B2233),
    cloudChip: Color(hex: 0x7CC4FF), cloudChipText: Color(hex: 0x0B2233),
    waiting: Color(hex: 0xF2D9A0), waitingText: Color(hex: 0x0B2233),
    error: Color(hex: 0xFF9A8F), errorOnRaised: Color(hex: 0xFF9A8F), heroFill: Color(hex: 0x2C6480))

  static let dryLand = Palette(
    name: "B", dark: false,
    background: Color(hex: 0xFFF6E5), surface: Color(hex: 0xFFFDF7), raised: Color(hex: 0xFFEFD0),
    text: Color(hex: 0x0E3B43), secondText: Color(hex: 0x3F6A70), secondOnRaised: Color(hex: 0x3F6A70),
    line: Color(hex: 0xE9D8B8), main: Color(hex: 0xB93819), mainText: Color(hex: 0xFFFDF7),
    deviceChip: Color(hex: 0x157F73), deviceChipText: Color(hex: 0xFFFDF7),
    cloudChip: Color(hex: 0x23739A), cloudChipText: Color(hex: 0xFFFDF7),
    waiting: Color(hex: 0xB57A00), waitingText: Color(hex: 0x071F24),
    error: Color(hex: 0xB3261E), errorOnRaised: Color(hex: 0xB3261E), heroFill: Color(hex: 0xF7D9A8))

  static let blueTarp = Palette(
    name: "C", dark: true,
    background: Color(hex: 0x0A4DA6), surface: Color(hex: 0x0D5FC9), raised: Color(hex: 0x1B6FE0),
    text: Color(hex: 0xFFFFFF), secondText: Color(hex: 0xCFE3FF), secondOnRaised: Color(hex: 0xFFFFFF),
    line: Color(hex: 0x3F84E0), main: Color(hex: 0xFFE14D), mainText: Color(hex: 0x06264F),
    deviceChip: Color(hex: 0x7BF1A8), deviceChipText: Color(hex: 0x06264F),
    cloudChip: Color(hex: 0xFFFFFF), cloudChipText: Color(hex: 0x0A4DA6),
    waiting: Color(hex: 0xFFD9A0), waitingText: Color(hex: 0x06264F),
    error: Color(hex: 0xFFE3DF), errorOnRaised: Color(hex: 0xFFFFFF), heroFill: Color(hex: 0x3F84E0))

  static func named(_ name: String?) -> Palette {
    switch name?.uppercased() {
    case "B": .dryLand
    case "C": .blueTarp
    default: .highWater
    }
  }
}

/// Type, shape and spacing. Atkinson Hyperlegible Next for words, JetBrains Mono for money, byte counts and dates.
enum T {
  static var p: Palette = {
    let args = ProcessInfo.processInfo.arguments
    guard let i = args.firstIndex(of: "-palette"), i + 1 < args.count else { return .highWater }
    return .named(args[i + 1])
  }()

  static let edge: CGFloat = 16
  static let gap: CGFloat = 12
  static let pad: CGFloat = 8
  static let buttonHeight: CGFloat = 52
  static let corner: CGFloat = 14
  static let chipHeight: CGFloat = 28

  static let words = "Atkinson Hyperlegible Next"
  static let mono = "JetBrains Mono"

  /// Called once at launch: the two bundled fonts are registered for this process.
  static func registerFonts() {
    for name in ["AtkinsonHyperlegibleNext", "JetBrainsMono"] {
      if let url = Bundle.main.url(forResource: name, withExtension: "ttf") {
        CTFontManagerRegisterFontsForURL(url as CFURL, .process, nil)
      }
    }
  }

  static func font(_ size: CGFloat, _ weight: Font.Weight = .regular, relativeTo style: Font.TextStyle = .body) -> Font {
    .custom(words, size: size, relativeTo: style).weight(weight)
  }

  static func money(_ size: CGFloat = 17, _ weight: Font.Weight = .medium, relativeTo style: Font.TextStyle = .body) -> Font {
    .custom(mono, size: size, relativeTo: style).weight(weight)
  }

  /// Hero number 40 bold, screen title 22 bold, body 17, small 14 (nothing smaller), button 17 semibold.
  static let hero = font(40, .bold, relativeTo: .largeTitle)
  static let title = font(22, .bold, relativeTo: .title2)
  static let body = font(17)
  static let bodyBold = font(17, .semibold)
  static let small = font(14, .regular, relativeTo: .footnote)
  static let smallBold = font(14, .semibold, relativeTo: .footnote)
  static let button = font(17, .semibold)
}

extension Color {
  init(hex: UInt32) {
    self.init(red: Double((hex >> 16) & 0xFF) / 255, green: Double((hex >> 8) & 0xFF) / 255, blue: Double(hex & 0xFF) / 255)
  }
}

/// "1 item", "2 items".
func counted(_ n: Int, _ word: String, plural: String? = nil) -> String {
  n == 1 ? "1 \(word)" : "\(n) \(plural ?? word + "s")"
}
