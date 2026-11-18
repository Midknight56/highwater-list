import Observation
import SwiftUI

/// What is on screen above the tabs. Capture and edit screens are sheets, so the bottom bar is not shown on them.
@MainActor @Observable
final class Nav {
  enum Sheet: Identifiable, Equatable {
    case photo(String)
    case line(String)
    case item(String)
    case newItem(String)
    case doubles
    case whatElse(String)
    case prices(String?)
    case page
    case booklet
    case letter
    case export
    case offer
    case gate
    case preview
    case ledger
    case about
    case status
    case claimDetails
    case account
    case photoView(String)
    case addRoom
    case typedRule(String)
    case saveCopy
    case restore
    case older
    case sendDemo
    #if DEBUG
    /// `-screen Sdamage`: the "what happened" choice on its own, for a test of its greyed Keep.
    case damageDemo
    #endif

    var id: String {
      switch self {
      case let .photo(r): "photo-\(r)"
      case let .line(r): "line-\(r)"
      case let .item(i): "item-\(i)"
      case let .newItem(r): "new-\(r)"
      case .doubles: "doubles"
      case let .whatElse(r): "what-\(r)"
      case let .prices(r): "prices-\(r ?? "all")"
      case .page: "page"
      case .booklet: "booklet"
      case .letter: "letter"
      case .export: "export"
      case .offer: "offer"
      case .gate: "gate"
      case .preview: "preview"
      case .ledger: "ledger"
      case .about: "about"
      case .status: "status"
      case .claimDetails: "claim"
      case .account: "account"
      case let .photoView(p): "photoview-\(p)"
      case .addRoom: "addroom"
      case let .typedRule(k): "typed-\(k)"
      case .saveCopy: "savecopy"
      case .restore: "restore"
      case .older: "older"
      case .sendDemo: "senddemo"
      #if DEBUG
      case .damageDemo: "damagedemo"
      #endif
      }
    }
  }

  var tab: MainTab = .list
  var listPath: [String] = []
  var policyPath: [String] = []
  var morePath: [String] = []
  var sheet: Sheet?

  func close() { sheet = nil }
}
