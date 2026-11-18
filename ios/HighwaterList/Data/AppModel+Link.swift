import Foundation
import HybridKit

/// The other sign in's credential while the person picks a list. Only the Google side reads what it holds.
struct LinkHandle: @unchecked Sendable {
  let value: Any
  init(_ value: Any) { self.value = value }
}

/// What the Google side answers (Android `LinkOut`).
enum LinkOut {
  case linked
  /// That Google account already has its own sign in.
  case inUse(LinkHandle)
  case cancelled
  case failed
}

/// What S19 shows after Link Google (Android `LinkView`).
enum LinkView: Equatable {
  case linked
  /// That Google account already has its own list: `theirs` items there, the person picks.
  case clash(theirs: Int)
  case cancelled
  case failed
}

/// One claim as the account holds it, with its rooms, items and cards.
struct CloudTree {
  var claim: JSONValue?
  var rooms: [JSONValue]
  var items: [JSONValue]
  var cards: [JSONValue]
}

/// The Google sign in (GoogleLink.swift on Firebase, a fake in tests).
protocol GoogleLinker: AnyObject {
  /// True when the sign in in use is a Google one.
  var isGoogle: Bool { get }
  /// Shows the Google picker and links the answer to the sign in in use.
  func link() async -> LinkOut
  /// How many items the other sign in's claim at `claimPath` holds, without leaving this sign in.
  func peekItems(_ handle: LinkHandle, claimPath: String) async -> Int?
  /// Switches to the other sign in.
  func useAccount(_ handle: LinkHandle) async -> Bool
  /// The claim at `users/{uid}/{claimPath}` of the sign in in use, read from the server. Nil when the read fails.
  func readTree(claimPath: String) async -> CloudTree?
  /// Signs out of the account and of Google on this iPhone.
  func signOut() async
}

/// S19 Link Google, as Android `MoreActs.kt` and web `account.ts`: link_start, then link_end ok 1 choice this when
/// linked. When that Google account has its own list, both counts show and the person picks: Keep this list, or Use
/// account list. Closing the picker or a refused link ends nothing.
extension AppModel {
  static var claimPath: String { "claims/\(claimId)" }

  /// "google", "anonymous" or "not_signed" (more.google, more.anonymous, more.not_signed).
  var accountKind: String {
    if linker?.isGoogle == true { return "google" }
    return signedIn ? "anonymous" : "not_signed"
  }

  func linkGoogle() async -> LinkView {
    log("link_start", ["provider": .word("google")])
    guard let linker else { return .failed }
    switch await linker.link() {
    case .linked:
      log("link_end", ["provider": .word("google"), "ok": .word("1"), "choice": .word("this")])
      return .linked
    case let .inUse(handle):
      guard let theirs = await linker.peekItems(handle, claimPath: Self.claimPath) else { return .failed }
      linkHandle = handle
      return .clash(theirs: theirs)
    case .cancelled:
      return .cancelled
    case .failed:
      return .failed
    }
  }

  /// "Keep this list": this iPhone stays as it is, on its own sign in.
  func keepThisList() {
    linkHandle = nil
    log("link_end", ["provider": .word("google"), "ok": .word("0"), "choice": .word("this")])
  }

  /// "Use account list": switch to the other sign in and load its list from the server. The list on this iPhone is
  /// kept first as an older list, never deleted. Photos and policy sources stay with the device. Every record is
  /// checked against its schema before any of it lands. False when the switch, the read or a check fails.
  func useAccountList() async -> Bool {
    guard let linker, let handle = linkHandle, await linker.useAccount(handle) else { return false }
    linkHandle = nil
    guard let tree = await linker.readTree(claimPath: Self.claimPath) else { return false }
    var put: [(kind: String, id: String, value: JSONValue)] = []
    if let c = tree.claim {
      guard store.passes("claim.schema.json", c), c["id"]?.stringValue == Self.claimId else { return false }
      put.append(("claim", Self.claimId, c))
    }
    for (kind, rows) in [("room", tree.rooms), ("item", tree.items), ("rule_card", tree.cards)] {
      for v in rows {
        guard let schema = Self.syncKinds[kind]?.schema, store.passes(schema, v), let id = v["id"]?.stringValue else { return false }
        put.append((kind, id, v))
      }
    }
    if claim != nil {
      guard let current = copyJSON(), keepOlder(current) != nil else { return false }
    }
    do {
      try store.replace(kinds: ["claim", "room", "item", "rule_card"], with: put)
    } catch {
      lastError = "Not opened. \(error)"  // words-ok: for logs and tests, no screen shows it
      return false
    }
    reload()
    log("link_end", ["provider": .word("google"), "ok": .word("1"), "choice": .word("account")])
    return true
  }
}

/// S19 Sign out (HW-IOS-GAPS 7.10), as web `account.ts` signOut and Android `MoreActs.kt` `signOutAccount`: the account
/// signs out and the list stays on this iPhone.
extension AppModel {
  /// "{n} changes are not sent yet. They stay on this device." Nil when nothing waits.
  var signOutWarning: String? { pendingSync > 0 ? S.t("more.sign_out_warn", ["n": "\(pendingSync)"]) : nil }

  func signOutAccount() async {
    log("sign_out_start")
    await linker?.signOut()
    signedIn = false
    log("sign_out_end", ["ok": .word("1")])
  }
}
