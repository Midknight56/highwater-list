import SwiftUI

/// Every icon the views use, by Material Symbols name (UI/Symbols.swift, made from symbols.txt). A name ending in
/// ".fill" draws the filled cut. A redesign swaps these here.
extension T {
  enum icon {
    static let chevronRight = "chevron_right"
    static let chevronLeft = "chevron_left"
    static let chevronDown = "expand_more"
    static let back = "arrow_back"
    static let checkboxOn = "check_box.fill"
    static let checkboxOff = "check_box_outline_blank"
    static let radioOff = "radio_button_unchecked"
    static let check = "check"
    static let close = "close"
    static let plus = "add"
    static let minus = "remove"
    static let photo = "image"
    static let document = "description"
    static let noText = "block"
    static let calendar = "event"
    static let warning = "warning.fill"
    static let ready = "check_circle.fill"
    static let notReady = "error"
    static let estimated = "error"
    static let saved = "check_circle"
    static let sync = "sync"
    static let offline = "wifi_off"
    static let online = "wifi"
    static let device = "smartphone"
    static let cloud = "cloud"
    static let tag = "sell"
    static let doubles = "content_copy"
    static let lock = "lock"
    static let model = "memory"
    static let ledger = "receipt_long"
    static let claim = "home"
    static let account = "account_circle"
    static let saveCopy = "save"
    static let openCopy = "folder_open"
    static let older = "history"
    static let about = "info"
    static let privacy = "back_hand"
    static let fallbackItem = "inventory_2"
    static let share = "ios_share"
    static let flag = "flag.fill"
    static let checked = "check_circle"
    static let addCircle = "add_circle"
    static let camera = "photo_camera"
    static let type = "keyboard"
    static let whatElse = "help"
    static let byHand = "edit_note"
    static let makeFiles = "download"
    static let pickPhoto = "photo_library"
    static let lockFilled = "lock.fill"
    static let tabList = "list_alt"
    static let tabPolicy = "description"
    static let tabSend = "send"
    static let tabMore = "more_horiz"
    /// One icon for each item category.
    static let category: [String: String] = [
      "electronics": "tv", "appliances": "kitchen", "furniture": "weekend", "kitchenware": "restaurant", "clothing_shoes": "checkroom",
      "bedding_linens": "bed", "tools_garden": "handyman", "sports_outdoor": "sports_soccer", "toys_games": "toys",
      "books_media_software": "menu_book", "jewelry_watches": "watch", "art_antiques": "palette", "cash_papers": "description",
      "food_pantry": "local_grocery_store", "other": "inventory_2",
    ]
  }

  /// One icon for each room kind.
  static let roomIcon: [String: String] = [
    "living_room": "weekend", "kitchen": "kitchen", "bedroom": "bed", "bathroom": "bathtub", "dining_room": "restaurant",
    "office": "desk", "garage": "garage", "basement": "stairs", "laundry": "local_laundry_service", "outdoor": "yard",
    "storage": "inventory_2", "other": "home",
  ]

  /// Icon size: 22 at normal text and 33 at 200% (11 + 11 times the text size). Chips use 80% of it.
  enum iconSize {
    static let base: CGFloat = 11
    static let chip: CGFloat = 0.8
    /// The big picture on a tour card.
    static let tour: CGFloat = 2.5
  }
}

/// A Material Symbols icon from the app's bundled subset font. It grows with the text size and is hidden from
/// VoiceOver (the words next to it carry the meaning).
struct SymbolIcon: View {
  var name: String
  /// The filled cut (the active tab), on top of a name's own ".fill".
  var filled = false
  /// A share of the icon size: 1 for a row or tab, `T.iconSize.chip` in a chip; a larger share for a hero picture.
  var scale: CGFloat = 1
  @ScaledMetric(relativeTo: .body) private var grow: CGFloat = T.iconSize.base

  init(_ name: String, filled: Bool = false, scale: CGFloat = 1) {
    self.name = name
    self.filled = filled
    self.scale = scale
  }

  var body: some View {
    let fill = filled || name.hasSuffix(".fill")
    let key = fill && name.hasSuffix(".fill") ? String(name.dropLast(5)) : name
    let code = Sym.codes[key]
    #if DEBUG
    let _ = code == nil ? assertionFailure("icon \(key) is not in symbols.txt") : ()
    #endif
    Text(code ?? "")
      .font(.custom(fill ? Sym.filledFont : Sym.plainFont, fixedSize: (T.iconSize.base + grow) * scale))
      .accessibilityHidden(true)
  }
}

#if DEBUG
/// Draws the app icon (the same AppMark: a house crossed by the high water line, three list bars above it, amber and
/// foam on storm navy) at 1024 points, for the asset catalog. Run with `-renderIcon <file.png>`.
@MainActor
enum Icon {
  static func render(to path: String) {
    let view = AppMark(size: 1024, background: Palette.iconBackground, line: Palette.iconLine, ink: Palette.iconInk, square: true)
    let r = ImageRenderer(content: view)
    r.scale = 1
    if let data = r.uiImage?.pngData() { try? data.write(to: URL(fileURLWithPath: path)) }
  }
}
#endif
