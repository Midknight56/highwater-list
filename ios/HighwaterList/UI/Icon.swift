import SwiftUI

#if DEBUG
/// Draws the app icon (the same AppMark: a house crossed by the high water line, three list bars above it, amber and
/// foam on storm navy) at 1024 points, for the asset catalog. Run with `-renderIcon <file.png>`.
@MainActor
enum Icon {
  static func render(to path: String) {
    let view = AppMark(size: 1024, background: Palette.highWater.background, line: Palette.highWater.main, ink: Palette.highWater.text, square: true)
    let r = ImageRenderer(content: view)
    r.scale = 1
    if let data = r.uiImage?.pngData() { try? data.write(to: URL(fileURLWithPath: path)) }
  }
}
#endif
