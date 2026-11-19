import HybridKit
import SwiftUI
import Testing
@testable import Highwater_List

/// WCAG 1.4.3 on every text and fill pair the screens draw (kit `Contrast`, as web and Android): body text needs 4.5
/// to 1, large text 3 to 1. Pressed fills are mixed over the page with `Contrast.over`.
@MainActor
struct ContrastTests {
  static func h(_ c: SwiftUI.Color) -> UInt32 { ThemeTests.hex(c) }

  var pairs: [Contrast.Pair] {
    let p = T.p
    let bg = Self.h(p.background), surface = Self.h(p.surface), raised = Self.h(p.raised), hero = Self.h(p.heroFill)
    var all: [Contrast.Pair] = []
    let texts: [(String, SwiftUI.Color)] = [("text", p.text), ("secondText", p.secondText), ("main", p.main), ("waiting", p.waiting),
                                           ("deviceChip", p.deviceChip), ("cloudChip", p.cloudChip), ("error", p.error)]
    for (name, c) in texts {
      for (place, fill) in [("background", bg), ("surface", surface), ("raised", raised)] {
        all.append(.init("\(name) on \(place)", text: Self.h(c), background: fill))
      }
    }
    // The hero card draws its words over the rising water.
    all.append(.init("text on heroFill", text: Self.h(p.text), background: hero))
    all.append(.init("waiting on heroFill", text: Self.h(p.waiting), background: hero))
    // The main button, resting and pressed (its fill at 85 percent over the page).
    for (place, page) in [("background", bg), ("surface", surface)] {
      all.append(.init("main button on \(place)", text: Self.h(p.mainText), background: Self.h(p.main)))
      all.append(.init("main button pressed on \(place)", text: Self.h(p.mainText),
                       background: Contrast.over(Self.h(p.main), page, alpha: T.fade.pressed)))
    }
    all.append(.init("quiet button pressed", text: Self.h(p.main), background: Self.h(QuietButtonStyle.pressedFill)))
    // The chips and the chosen pill.
    all.append(.init("device chip", text: Self.h(p.deviceChipText), background: Self.h(p.deviceChip)))
    all.append(.init("cloud chip", text: Self.h(p.cloudChipText), background: Self.h(p.cloudChip)))
    all.append(.init("waiting chip", text: Self.h(p.waitingText), background: Self.h(p.waiting)))
    all.append(.init("error chip", text: bg, background: Self.h(p.error)))
    all.append(.init("chosen pill", text: Self.h(p.mainText), background: Self.h(p.main)))
    // The exported PDF: dark ink on white paper.
    all.append(.init("pdf ink", text: Self.h(SwiftUI.Color(T.paper.ink)), background: 0xFFFFFF))
    all.append(.init("pdf soft", text: Self.h(SwiftUI.Color(T.paper.soft)), background: 0xFFFFFF))
    return all
  }

  @Test func everyPairPasses() {
    let faults = Contrast.faults(pairs)
    #expect(faults == [], "\(faults)")
  }
}
