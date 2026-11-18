import SwiftUI

/// Every icon name the views use (SF Symbols). A redesign swaps these here.
extension T {
  enum icon {
    static let chevronRight = "chevron.right"
    static let chevronLeft = "chevron.left"
    static let chevronDown = "chevron.down"
    static let checkboxOn = "checkmark.square.fill"
    static let checkboxOff = "square"
    static let radioOff = "circle"
    static let check = "checkmark"
    static let plus = "plus"
    static let minus = "minus"
    static let photo = "photo"
    static let document = "doc.text"
    static let noText = "nosign"
    static let calendar = "calendar.badge.clock"
    static let warning = "exclamationmark.triangle.fill"
    static let ready = "checkmark.circle.fill"
    static let notReady = "exclamationmark.circle"
    static let sync = "arrow.triangle.2.circlepath"
    static let offline = "wifi.slash"
    static let online = "wifi"
    static let device = "iphone"
    static let cloud = "cloud"
    static let tag = "tag"
    static let doubles = "square.on.square"
    static let lock = "lock"
    static let model = "cpu"
    static let ledger = "list.bullet.clipboard"
    static let claim = "house"
    static let account = "person.crop.circle"
    static let saveCopy = "externaldrive"
    static let openCopy = "tray.and.arrow.down"
    static let older = "clock.arrow.circlepath"
    static let about = "info.circle"
    static let privacy = "hand.raised"
    static let fallbackItem = "shippingbox"
    static let share = "square.and.arrow.up"
    static let flag = "flag.fill"
    static let checked = "checkmark.circle"
    static let addCircle = "plus.circle"
    static let camera = "camera"
    static let pickPhoto = "photo.on.rectangle"
    static let lockFilled = "lock.fill"
    static let tabList = "list.bullet.rectangle"
    static let tabPolicy = "doc.text"
    static let tabSend = "paperplane"
    static let tabMore = "ellipsis.circle"
    /// One icon for each item category.
    static let category: [String: String] = [
      "electronics": "tv", "appliances": "refrigerator", "furniture": "chair.lounge", "kitchenware": "fork.knife", "clothing_shoes": "tshirt",
      "bedding_linens": "bed.double", "tools_garden": "wrench.and.screwdriver", "sports_outdoor": "figure.run", "toys_games": "teddybear",
      "books_media_software": "book", "jewelry_watches": "clock", "art_antiques": "paintpalette", "cash_papers": "doc.text",
      "food_pantry": "takeoutbag.and.cup.and.straw", "other": "shippingbox",
    ]
  }
}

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
