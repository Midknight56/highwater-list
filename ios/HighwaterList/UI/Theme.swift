import CoreText
import SwiftUI

/// The one palette, High Water: no grey anywhere. It matches `web/src/ui/tokens.css`. A redesign is a swap of the
/// values in this file; no view holds a colour, a size, a radius, a spacing value or an icon name.
struct Palette {
  var dark: Bool
  var background: Color
  var surface: Color
  var raised: Color
  var text: Color
  var secondText: Color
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
  var heroFill: Color
  /// The dark foot of a pressed or resting main button.
  var buttonShadow: Color

  static let highWater = Palette(
    dark: true,
    background: Color(hex: 0x0B2233), surface: Color(hex: 0x12384C), raised: Color(hex: 0x1A4A62),
    text: Color(hex: 0xF3FAFF), secondText: Color(hex: 0xB8D3E0),
    line: Color(hex: 0x2C6480), main: Color(hex: 0xFFB020), mainText: Color(hex: 0x0B2233),
    deviceChip: Color(hex: 0x5FE0C0), deviceChipText: Color(hex: 0x0B2233),
    cloudChip: Color(hex: 0x7CC4FF), cloudChipText: Color(hex: 0x0B2233),
    waiting: Color(hex: 0xF2D9A0), waitingText: Color(hex: 0x0B2233),
    error: Color(hex: 0xFF9A8F), heroFill: Color(hex: 0x2C6480),
    buttonShadow: Color.black.opacity(0.35))
}

/// Type, shape and spacing. Atkinson Hyperlegible Next for words, JetBrains Mono for money, byte counts and dates.
enum T {
  static let p = Palette.highWater

  static let edge: CGFloat = 16
  static let gap: CGFloat = 12
  static let pad: CGFloat = 8
  static let buttonHeight: CGFloat = 52
  static let corner: CGFloat = 14
  static let chipHeight: CGFloat = 28

  static let words = "Atkinson Hyperlegible Next"  // words-ok: font name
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

/// Ink on the exported PDF pages (white paper, so these are dark on light, unlike the app).
extension T {
  enum paper {
    static let ink = UIColor(red: 0.05, green: 0.15, blue: 0.2, alpha: 1)
    static let soft = UIColor(red: 0.25, green: 0.4, blue: 0.45, alpha: 1)
    static let rule = UIColor(red: 0.8, green: 0.85, blue: 0.88, alpha: 1)
    /// The plain letter text.
    static let letter = UIColor.black
    /// Page sizes in points: US Letter and A4.
    static let letterPage = CGSize(width: 612, height: 792)
    static let a4Page = CGSize(width: 595, height: 842)
    /// The area of one rule card page: inset 36 and 54 points on a Letter page.
    static let cardArea = CGRect(x: 36, y: 54, width: 540, height: 700)
    /// Room for one block of text when measuring it; far taller than any block.
    static let measureHeight: CGFloat = 2000
    /// The hairline under the table header.
    static let hairline: CGFloat = 0.5
    /// The height of the table header row.
    static let headerRow: CGFloat = 12
  }
}

/// Spacing and padding, named for the gap they make.
extension T {
  enum space {
    static let none: CGFloat = 0
    /// A title over its detail line.
    static let hair: CGFloat = 2
    static let tight: CGFloat = 4
    /// A label over its field, a stack of small rows.
    static let snug: CGFloat = 6
    static let cozy: CGFloat = 8
    /// Side padding of a dropdown button.
    static let menu: CGFloat = 10
    /// Side padding of a chip.
    static let chip: CGFloat = 12
    /// Side padding of a choice pill.
    static let choice: CGFloat = 14
    /// Extra padding inside the hero card.
    static let hero: CGFloat = 16
  }

  /// Corner radii.
  enum radius {
    static let card: CGFloat = T.corner
    static let field: CGFloat = 10
    static let control: CGFloat = 8
    static let tile: CGFloat = 6
    static let accent: CGFloat = 2
  }

  /// Line widths.
  enum stroke {
    static let hairline: CGFloat = 1
    static let edge: CGFloat = 2
    static let dash: [CGFloat] = [5, 4]
  }

  /// Fixed frame sizes of controls and rows.
  enum size {
    static let touch: CGFloat = 44
    static let field: CGFloat = 48
    static let titleRow: CGFloat = 52
    static let toggleRow: CGFloat = 52
    static let listRow: CGFloat = 56
    static let itemRow: CGFloat = 60
    static let pickTile: CGFloat = 52
    static let photoTile: CGFloat = 64
    static let iconColumn: CGFloat = 28
    static let toggleWidth: CGFloat = 52
    static let toggleHeight: CGFloat = 32
    static let toggleKnob: CGFloat = 24
    static let toggleLabel: CGFloat = 28
    static let qtyLabel: CGFloat = 36
    static let setButton: CGFloat = 90
    static let editorMin: CGFloat = 200
    static let photoPreview: CGFloat = 200
    static let emptyPicture: CGFloat = 120
    static let tourPicture: CGFloat = 140
    static let heroMin: CGFloat = 150
    static let tabWaveWidth: CGFloat = 24
    static let tabWaveHeight: CGFloat = 6
    static let waveHeight: CGFloat = 8
    static let accentBar: CGFloat = 4
    static let hairline: CGFloat = 1
    /// The app mark in the top bar, and the wave line under it.
    static let markBar: CGFloat = 26
    static let waveReading: CGFloat = 48
    static let tourDot: CGFloat = 10
    static let tourDotCurrent: CGFloat = 24
    static let heroWaveExtra: CGFloat = 6
    /// The darker foot under a sandbag button.
    static let buttonFoot: CGFloat = 2
  }

  /// How long a field a greyed button points to keeps its outline, in seconds.
  static let pointSeconds: Double = 6

  /// Opacity of pressed, off and soft states.
  enum fade {
    static let pressed: Double = 0.85
    static let quietPressed: Double = 0.7
    static let off: Double = 0.45
    static let mainEdge: Double = 0.55
    static let dangerEdge: Double = 0.7
  }

  /// Fonts of icons, by where the icon sits.
  enum glyph {
    static let checkbox = Font.system(size: 22)
    static let rowIcon = Font.system(size: 20)
    static let headline = Font.system(size: 28)
    static let status = Font.system(size: 24)
    static let back = Font.system(size: 17, weight: .bold)
    static let disclosure = Font.system(size: 13, weight: .bold)
    static let dropdown = Font.system(size: 11, weight: .bold)
    static let chip = Font.system(size: 12, weight: .bold)
    static let sync = Font.system(size: 16, weight: .bold)
    static func tab(selected: Bool) -> Font { .system(size: 20, weight: selected ? .bold : .regular) }
  }

  // Money, byte counts and dates, by role.
  static let moneyFine = money(12)
  static let moneyNote = money(13)
  static let moneySmall = money(14)
  static let moneyRow = money(15)
  static let moneyBody = money(17, .semibold)
  static let moneyTotal = money(20, .semibold)
}

extension Color {
  init(hex: UInt32) {
    self.init(red: Double((hex >> 16) & 0xFF) / 255, green: Double((hex >> 8) & 0xFF) / 255, blue: Double(hex & 0xFF) / 255)
  }
}
