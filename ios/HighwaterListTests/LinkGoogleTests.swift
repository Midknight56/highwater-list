import Foundation
import HighwaterLogic
import HybridKit
import HybridKitTesting
import Testing
@testable import Highwater_List

/// A Google link with scripted answers, and the other sign in's list.
final class FakeLinker: GoogleLinker {
  var answer: LinkOut = .linked
  var theirs: Int? = 3
  var theirSaved: String? = "2026-11-18T14:05:00.000Z"
  var tree: CloudTree?
  var switchWorks = true
  private(set) var usedHandle = false
  private(set) var isGoogle = false

  func link() async -> LinkOut {
    if case .linked = answer { isGoogle = true }
    return answer
  }
  func peekList(_ handle: LinkHandle, claimPath: String) async -> OtherList? { theirs.map { OtherList(items: $0, savedAt: theirSaved) } }
  /// Runs when the switch works: the account the phone is now signed in as.
  var onSwitch: (() -> Void)?
  func useAccount(_ handle: LinkHandle) async -> Bool {
    if switchWorks { onSwitch?() }
    usedHandle = switchWorks
    if switchWorks { isGoogle = true }
    return switchWorks
  }
  func readTree(claimPath: String) async -> CloudTree? { tree }
  var appleAnswer: LinkOut = .linked
  private(set) var appleTokens: [AppleToken] = []
  private(set) var isApple = false
  func linkApple(_ token: AppleToken) async -> LinkOut {
    appleTokens.append(token)
    if case .linked = appleAnswer { isApple = true }
    return appleAnswer
  }
  private(set) var signedOut = false
  func signOut() async {
    signedOut = true
    isGoogle = false
  }
}

/// HW-IOS-GAPS 2.4, S19 Link Google (Android `MoreActs.kt` `linkGoogle`, `keepThisList`, `useAccountList`; web
/// `account.ts`): link_start, then link_end ok 1 choice this when linked; when that Google account has its own list,
/// both counts show and the person picks: Keep this list (link_end ok 0 choice this) or Use account list (this list is
/// kept as an older list, the account's list replaces it, link_end ok 1 choice account). Cancel ends nothing.
@MainActor
struct LinkGoogleTests {
  let w = SyncWire()
  let linker = FakeLinker()

  init() { w.app.linker = linker }

  func ends() -> [[String: TelemetryValue]] { w.app.telemetry.ring.filter { $0.name == "link_end" }.map(\.params) }
  func starts() -> Int { w.app.telemetry.ring.filter { $0.name == "link_start" }.count }

  @Test func aLinkThatWorksEndsOkOnThisList() async {
    #expect(w.app.accountKind == "anonymous" || w.app.accountKind == "not_signed")
    #expect(await w.app.linkGoogle() == .linked)
    #expect(starts() == 1)
    #expect(ends() == [["provider": .word("google"), "ok": .word("1"), "choice": .word("this")]])
    #expect(w.app.accountKind == "google")
  }

  @Test func closingThePickerEndsCancelled() async {
    linker.answer = .cancelled
    #expect(await w.app.linkGoogle() == .cancelled)
    #expect(starts() == 1)
    #expect(ends() == [["provider": .word("google"), "ok": .word("0"), "reason": .word("cancelled")]])
  }

  @Test func aRefusedLinkEndsFailed() async {
    linker.answer = .failed
    #expect(await w.app.linkGoogle() == .failed)
    #expect(ends() == [["provider": .word("google"), "ok": .word("0"), "reason": .word("failed")]])
  }

  @Test func theLineSaysCancelledOrFailedNotCloudRefused() {
    #expect(LinkView.cancelled.lineKey == "more.link_cancelled")
    #expect(LinkView.failed.lineKey == "more.link_failed")
    #expect(LinkView.linked.lineKey == nil && LinkView.clash(theirs: 1, saved: nil).lineKey == nil)
    #expect(S.t("more.link_cancelled") != "more.link_cancelled" && S.t("more.link_failed") != "more.link_failed")
  }

  @Test func noLinkerFails() async {
    w.app.linker = nil
    #expect(await w.app.linkGoogle() == .failed)
  }

  @Test func anAccountWithItsOwnListShowsBothCounts() async {
    linker.answer = .inUse(LinkHandle("cred"))
    #expect(await w.app.linkGoogle() == .clash(theirs: 3, saved: "2026-11-18T14:05:00.000Z"))
    #expect(w.app.linkHandle != nil)
  }

  @Test func aClashWhoseCountCannotBeReadFails() async {
    linker.answer = .inUse(LinkHandle("cred"))
    linker.theirs = nil
    #expect(await w.app.linkGoogle() == .failed)
  }

  @Test func keepThisListChangesNothing() async {
    _ = w.addItem("sofa")
    linker.answer = .inUse(LinkHandle("cred"))
    _ = await w.app.linkGoogle()
    w.app.keepThisList()
    #expect(ends() == [["provider": .word("google"), "ok": .word("0"), "choice": .word("this")]])
    #expect(w.app.items.map(\.name) == ["sofa"] && w.app.linkHandle == nil && !linker.usedHandle)
  }

  @Test func useAccountListKeepsThisListAndLoadsTheAccountList() async throws {
    _ = w.addItem("sofa")
    let room = try #require(w.app.store.records.first { $0.key.hasPrefix("room/") }?.value)
    var theirItem = try #require(w.app.store.records.first { $0.key.hasPrefix("item/") }?.value.objectValue)
    theirItem["id"] = .string("00000000-0000-4000-8000-0000000000aa")
    theirItem["name"] = .string("piano")
    let claim = try #require(w.app.store.records["claim/\(AppModel.claimId)"])
    linker.tree = CloudTree(claim: claim, rooms: [room], items: [.object(theirItem)], cards: [])
    linker.answer = .inUse(LinkHandle("cred"))
    _ = await w.app.linkGoogle()
    #expect(await w.app.useAccountList())
    #expect(w.app.items.map(\.name) == ["piano"])
    #expect(w.app.olderLists().map(\.items) == [1])
    #expect(ends().last == ["provider": .word("google"), "ok": .word("1"), "choice": .word("account")])
    #expect(w.app.linkHandle == nil && w.app.accountKind == "google")
  }

  @Test func aBadRecordInTheAccountListChangesNothing() async throws {
    _ = w.addItem("sofa")
    linker.tree = CloudTree(claim: w.app.store.records["claim/\(AppModel.claimId)"], rooms: [], items: [.object(["id": .string("x")])], cards: [])
    linker.answer = .inUse(LinkHandle("cred"))
    _ = await w.app.linkGoogle()
    #expect(await w.app.useAccountList() == false)
    #expect(w.app.items.map(\.name) == ["sofa"] && w.app.olderLists().isEmpty)
  }

  @Test func aSwitchThatFailsChangesNothing() async {
    _ = w.addItem("sofa")
    linker.switchWorks = false
    linker.answer = .inUse(LinkHandle("cred"))
    _ = await w.app.linkGoogle()
    #expect(await w.app.useAccountList() == false)
    #expect(w.app.items.map(\.name) == ["sofa"])
  }
}
