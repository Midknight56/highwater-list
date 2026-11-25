import CoreText
import SwiftUI
import UIKit

/// The one palette, High Water, in light and dark (the 24 Nov 2026 redesign tokens). Each colour follows the phone's
/// light or dark setting; dark stays the default look. It matches `web/src/ui/tokens.css`. A redesign is a swap of the
/// values in this file; no view holds a colour, a size, a radius, a spacing value or an icon name.
struct Palette {
  var background: Color
  var surface: Color
  var raised: Color
  var text: Color
  var secondText: Color
  var line: Color
  /// Row dividers and card edges, 1 point.
  var hair: Color
  var main: Color
  var mainText: Color
  /// The amber button's edge and its heavier foot.
  var mainEdge: Color
  /// Text buttons and their icons (Back, Done).
  var link: Color
  /// The saved mark, and words that say something is done or stays on the phone.
  var ok: Color
  /// Sand words on the page or a card (estimates, waiting): the wait chip's colour in dark, its words in light.
  var waitWords: Color
  /// Sky words on the page or a card.
  var cloudWords: Color
  var deviceChip: Color
  var deviceChipText: Color
  var cloudChip: Color
  var cloudChipText: Color
  var waiting: Color
  var waitingText: Color
  var error: Color
  var heroFill: Color

  /// One colour that follows light and dark. SwiftUI resolves it on its render thread too, so the closure belongs to no
  /// actor and only picks between two colours made here (a main actor closure stops the app there).
  nonisolated static func dynamic(day: UIColor, night: UIColor) -> UIColor {
    UIColor { @Sendable trait in trait.userInterfaceStyle == .light ? day : night }
  }

  private static func c(_ day: UInt32, _ night: UInt32) -> Color {
    Color(uiColor: dynamic(day: uiColor(day), night: uiColor(night)))
  }

  nonisolated static func uiColor(_ hex: UInt32) -> UIColor {
    UIColor(red: CGFloat((hex >> 16) & 0xFF) / 255, green: CGFloat((hex >> 8) & 0xFF) / 255, blue: CGFloat(hex & 0xFF) / 255, alpha: 1)
  }

  /// Light, then dark. With no light or dark setting the dark colour is used.
  static let highWater = Palette(
    background: c(0xF3F7F9, 0x0B2233), surface: c(0xFFFFFF, 0x12384C), raised: c(0xE4EEF3, 0x1A4A62),
    text: c(0x0B2233, 0xF3FAFF), secondText: c(0x3B5567, 0xB8D3E0),
    line: c(0x5C7E90, 0x5E93AE), hair: c(0xC3D5DF, 0x2C6480),
    main: c(0xFFB020, 0xFFB020), mainText: c(0x0B2233, 0x0B2233), mainEdge: c(0xA86B00, 0xB37400),
    link: c(0x8A5600, 0xFFB020), ok: c(0x0B6B5A, 0x5FE0C0),
    waitWords: c(0x5A3B00, 0xF2D9A0), cloudWords: c(0x0E3F6B, 0x7CC4FF),
    deviceChip: c(0xCDEFE6, 0x5FE0C0), deviceChipText: c(0x0B4A40, 0x0B2233),
    cloudChip: c(0xD3E8FA, 0x7CC4FF), cloudChipText: c(0x0E3F6B, 0x0B2233),
    waiting: c(0xF6E3B5, 0xF2D9A0), waitingText: c(0x5A3B00, 0x0B2233),
    error: c(0xB3261E, 0xFF9A8F), heroFill: c(0xCFE3EC, 0x2C6480))

  /// The app icon keeps its dark colours.
  static let iconBackground = Color(uiColor: uiColor(0x0B2233))
  static let iconLine = Color(uiColor: uiColor(0xFFB020))
  static let iconInk = Color(uiColor: uiColor(0xF3FAFF))
}

/// Type, shape and spacing. Atkinson Hyperlegible Next for words, Atkinson Hyperlegible Mono for money, counts, byte
/// counts and dates.
enum T {
  static let p = Palette.highWater

  static let edge: CGFloat = 16
  static let gap: CGFloat = 12
  static let pad: CGFloat = 8
  static let buttonHeight: CGFloat = 52
  static let corner: CGFloat = 14
  static let chipHeight: CGFloat = 28

  static let words = "Atkinson Hyperlegible Next"  // words-ok: font name
  static let mono = "Atkinson Hyperlegible Mono"  // words-ok: font name

  /// Called once at launch: the bundled fonts (words, numbers and the two icon cuts) are registered for this process.
  static func registerFonts() {
    for name in ["AtkinsonHyperlegibleNext", "AtkinsonHyperlegibleMono", "AppSymbols", "AppSymbolsFill"] {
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

  /// Hero number 44 heavy, screen title 28 bold, body 17, list row 18 bold, small 14 (nothing smaller), button 17
  /// semibold.
  static let hero = font(44, .heavy, relativeTo: .largeTitle)
  static let title = font(28, .bold, relativeTo: .title)
  static let row = font(18, .bold)
  static let chip = font(14, .bold, relativeTo: .footnote)
  static let label = font(14, .semibold, relativeTo: .footnote)
  static func tab(selected: Bool) -> Font { font(14, selected ? .bold : .semibold, relativeTo: .footnote) }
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
    /// Side padding of a chip, and at the left of a chip that starts with an icon.
    static let chip: CGFloat = 12
    static let chipLead: CGFloat = 8
    /// Between a chip's icon and its words.
    static let chipGap: CGFloat = 6
    /// Side padding of a choice pill.
    static let choice: CGFloat = 14
    /// Extra padding inside the hero card.
    static let hero: CGFloat = 16
  }

  /// Corner radii.
  enum radius {
    static let card: CGFloat = T.corner
    static let field: CGFloat = 10
    /// A text box and a dropdown (the board's 12).
    static let input: CGFloat = 12
    static let control: CGFloat = 8
    static let tile: CGFloat = 6
    /// A tab's fill, a grouped list and the hero card (the board's 12, 18 and 20).
    static let tab: CGFloat = 12
    static let list: CGFloat = 18
    static let hero: CGFloat = 20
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
    /// A tab is at least 52 high in a column at least 60 wide; both grow with the text size.
    static let tab: CGFloat = 52
    static let tabColumn: CGFloat = 60
    /// A grouped list's row, plain and with a detail line; the space around a pinned bar's buttons.
    static let cardRow: CGFloat = 56
    static let cardRowTall: CGFloat = 64
    static let pinnedPad: CGFloat = 12
    /// An item row's icon tile, and the add bar's tile (56 high, in columns at least 72 wide).
    static let itemTile: CGFloat = 40
    static let addTile: CGFloat = 56
    static let addColumn: CGFloat = 72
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
    static let buttonFoot: CGFloat = 4
  }

  /// How long a field a greyed button points to keeps its outline, in seconds.
  static let pointSeconds: Double = 6
  static let wholeWordScale: CGFloat = 0.6

  /// Opacity of pressed, off and soft states.
  enum fade {
    static let pressed: Double = 0.85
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
