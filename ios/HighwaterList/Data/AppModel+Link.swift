import CryptoKit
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
  /// That Google account already has its own list: `theirs` items there, last saved at `saved` (ISO text, nil when the
  /// claim has no time). The person picks.
  case clash(theirs: Int, saved: String?)
  case cancelled
  case failed

  /// The line S19 shows under the link buttons (web `linkLineKey`): the sign in did not finish, or did not work.
  var lineKey: String? {
    switch self {
    case .cancelled: "more.link_cancelled"
    case .failed: "more.link_failed"
    default: nil
    }
  }
}

/// The other sign in's list, seen without leaving this sign in (Android `OtherList`).
struct OtherList: Equatable {
  let items: Int
  /// The claim's updated_at as ISO text; nil when it has none.
  let savedAt: String?
}

/// One claim as the account holds it, with its rooms, items and cards.
struct CloudTree {
  var claim: JSONValue?
  var rooms: [JSONValue]
  var items: [JSONValue]
  var cards: [JSONValue]
}

/// What the Sign in with Apple sheet gave: the ID token and the nonce it was asked with.
struct AppleToken: Equatable {
  let idToken: String
  let rawNonce: String
  let fullName: PersonNameComponents?
}

/// How the Sign in with Apple sheet ended.
enum AppleAnswer: Equatable {
  case token(AppleToken)
  case cancelled
  case failed
}

/// The Google and Apple sign ins (GoogleLink.swift on Firebase, a fake in tests).
protocol GoogleLinker: AnyObject {
  /// True when the sign in in use is a Google one.
  var isGoogle: Bool { get }
  /// True when the sign in in use is an Apple one.
  var isApple: Bool { get }
  /// Links the Apple answer to the sign in in use.
  func linkApple(_ token: AppleToken) async -> LinkOut
  /// Shows the Google picker and links the answer to the sign in in use.
  func link() async -> LinkOut
  /// How many items the other sign in's claim at `claimPath` holds and when it was last saved, without leaving this
  /// sign in.
  func peekList(_ handle: LinkHandle, claimPath: String) async -> OtherList?
  /// Switches to the other sign in.
  func useAccount(_ handle: LinkHandle) async -> Bool
  /// The claim at `users/{uid}/{claimPath}` of the sign in in use, read from the server. Nil when the read fails.
  func readTree(claimPath: String) async -> CloudTree?
  /// Signs out of the account and of Google on this iPhone.
  func signOut() async
}

/// S19 Link Google, as Android `MoreActs.kt` and web `account.ts`: link_start, then link_end ok 1 choice this when
/// linked. When that Google account has its own list, both counts show and the person picks: Keep this list, or Use
/// account list. Closing the picker ends with reason cancelled, any other refusal with reason failed: only the reason
/// class goes to the log, never the auth code.
extension AppModel {
  static var claimPath: String { "claims/\(claimId)" }

  /// "google", "anonymous" or "not_signed" (more.google, more.anonymous, more.not_signed).
  var accountKind: String {
    if linker?.isGoogle == true { return "google" }
    if linker?.isApple == true { return "apple" }
    return signedIn ? "anonymous" : "not_signed"
  }

  func linkGoogle() async -> LinkView {
    log("link_start", ["provider": .word("google")])
    guard let linker else { return ended(.failed, provider: "google") }
    return await linked(await linker.link(), provider: "google")
  }

  /// Sign in with Apple, on iPhone only: the same steps and collision sheet as Google, with provider apple.
  func linkApple(_ answer: AppleAnswer) async -> LinkView {
    log("link_start", ["provider": .word("apple")])
    guard let linker else { return ended(.failed, provider: "apple") }
    switch answer {
    case let .token(token): return await linked(await linker.linkApple(token), provider: "apple")
    case .cancelled: return ended(.cancelled, provider: "apple")
    case .failed: return ended(.failed, provider: "apple")
    }
  }

  private func linked(_ out: LinkOut, provider: String) async -> LinkView {
    guard let linker else { return ended(.failed, provider: provider) }
    switch out {
    case .linked:
      log("link_end", ["provider": .word(provider), "ok": .word("1"), "choice": .word("this")])
      return .linked
    case let .inUse(handle):
      guard let theirs = await linker.peekList(handle, claimPath: Self.claimPath) else { return ended(.failed, provider: provider) }
      linkHandle = handle
      linkProvider = provider
      return .clash(theirs: theirs.items, saved: theirs.savedAt)
    case .cancelled:
      return ended(.cancelled, provider: provider)
    case .failed:
      return ended(.failed, provider: provider)
    }
  }

  /// link_end ok 0 with the reason class, cancelled or failed.
  private func ended(_ view: LinkView, provider: String) -> LinkView {
    let reason = view == .cancelled ? "cancelled" : "failed"
    log("link_end", ["provider": .word(provider), "ok": .word("0"), "reason": .word(reason)])
    return view
  }

  /// "Keep this list": this iPhone stays as it is, on its own sign in.
  func keepThisList() {
    linkHandle = nil
    log("link_end", ["provider": .word(linkProvider), "ok": .word("0"), "choice": .word("this")])
  }

  /// "Use account list": switch to the other sign in and load its list from the server. The list on this iPhone is
  /// kept first as an older list, never deleted. Photos and policy sources stay with the device. Every record is
  /// checked against its schema before any of it lands. False when the switch, the read or a check fails.
  func useAccountList() async -> Bool {
    // Keep the switch between the old account's syncs and any syncs requested during the switch.
    let before = syncChain
    let handoff = Task {
      await before?.value
      return await switchToAccountList()
    }
    syncChain = Task { _ = await handoff.value }
    return await handoff.value
  }

  private func switchToAccountList() async -> Bool {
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
    // The list here is now that account's own, so the next sign in adopts it (R26 owner switch).
    defaults.removeObject(forKey: Self.ownerKey)
    reload()
    log("link_end", ["provider": .word(linkProvider), "ok": .word("1"), "choice": .word("account")])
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

/// Sign in with Apple (spec A lines 444 and 886 to 887): the nonce and the link.
/// Firebase checks the raw nonce against the SHA-256 the Apple request carried.
enum AppleNonce {
  static func make() -> String {
    let letters = Array("0123456789ABCDEFGHIJKLMNOPQRSTUVXYZabcdefghijklmnopqrstuvwxyz-._")
    var rng = SystemRandomNumberGenerator()
    return String((0..<32).map { _ in letters[Int(rng.next(upperBound: UInt(letters.count)))] })
  }

  static func sha256(_ s: String) -> String { SHA256.hash(data: Data(s.utf8)).map { String(format: "%02x", $0) }.joined() }
}
