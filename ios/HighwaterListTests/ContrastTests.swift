import HybridKit
import SwiftUI
import Testing
@testable import Highwater_List

/// WCAG 1.4.3 on every text and fill pair the screens draw, in light and in dark (kit `Contrast`, as web and Android):
/// body text needs 4.5 to 1, large text and control outlines 3 to 1. Pressed fills are mixed over the page with
/// `Contrast.over`.
@MainActor
struct ContrastTests {
  static func pairs(dark: Bool) -> [Contrast.Pair] {
    func h(_ c: SwiftUI.Color) -> UInt32 { ThemeTests.hex(c, dark: dark) }
    let p = T.p
    let mode = dark ? "dark" : "light"
    let bg = h(p.background), surface = h(p.surface), raised = h(p.raised), hero = h(p.heroFill)
    var all: [Contrast.Pair] = []
    let texts: [(String, SwiftUI.Color)] = [("text", p.text), ("secondText", p.secondText), ("link", p.link), ("ok", p.ok),
                                           ("waitWords", p.waitWords), ("cloudWords", p.cloudWords), ("error", p.error)]
    for (name, c) in texts {
      for (place, fill) in [("background", bg), ("surface", surface), ("raised", raised)] {
        all.append(.init("\(mode) \(name) on \(place)", text: h(c), background: fill))
      }
    }
    // The hero card draws its words over the rising water.
    all.append(.init("\(mode) text on heroFill", text: h(p.text), background: hero))
    all.append(.init("\(mode) waitWords on heroFill", text: h(p.waitWords), background: hero))
    // The main button, resting and pressed (its fill at 85 percent over the page).
    for (place, page) in [("background", bg), ("surface", surface)] {
      all.append(.init("\(mode) main button on \(place)", text: h(p.mainText), background: h(p.main)))
      all.append(.init("\(mode) main button pressed on \(place)", text: h(p.mainText),
                       background: Contrast.over(h(p.main), page, alpha: T.fade.pressed)))
    }
    all.append(.init("\(mode) quiet button pressed", text: h(p.link), background: h(QuietButtonStyle.pressedFill)))
    // Control outlines and the amber edge against what they sit on (3 to 1).
    for (place, fill) in [("background", bg), ("surface", surface)] {
      all.append(.init("\(mode) control line on \(place)", text: h(p.line), background: fill, large: true))
    }
    all.append(.init("\(mode) amber edge on surface", text: h(p.mainEdge), background: surface, large: true))
    // The chips and the chosen pill.
    all.append(.init("\(mode) device chip", text: h(p.deviceChipText), background: h(p.deviceChip)))
    all.append(.init("\(mode) cloud chip", text: h(p.cloudChipText), background: h(p.cloudChip)))
    all.append(.init("\(mode) waiting chip", text: h(p.waitingText), background: h(p.waiting)))
    all.append(.init("\(mode) error chip", text: bg, background: h(p.error)))
    all.append(.init("\(mode) chosen pill", text: h(p.mainText), background: h(p.main)))
    // The exported PDF: dark ink on white paper, in both modes.
    all.append(.init("\(mode) pdf ink", text: h(SwiftUI.Color(T.paper.ink)), background: 0xFFFFFF))
    all.append(.init("\(mode) pdf soft", text: h(SwiftUI.Color(T.paper.soft)), background: 0xFFFFFF))
    return all
  }

  @Test func everyPairPassesInLightAndDark() {
    let faults = Contrast.faults(Self.pairs(dark: false) + Self.pairs(dark: true))
    #expect(faults == [], "\(faults)")
  }
}
