import Foundation
import HighwaterLogic
import HybridKit
import HybridKitTesting
import Testing
@testable import Highwater_List

/// HW-IOS-GAPS 8.5 (R26) and 8.11 (R43): the list belongs to the account it was made under (web owner-switch.test.ts,
/// Android OwnerSwitchTest and RemoteDeleteTest).
@MainActor
struct OwnerSwitchTests {
  /// R26: owner B after owner A sees no A rows and sends none of A's waiting writes; A gets them back on return.
  @Test func ownerBSeesNoOwnerAData() async {
    let w = SyncWire()
    await w.app.syncAccount()
    let item = w.addItem("Owner A sofa")
    #expect(w.app.syncWaiting > 0, "A's row waits to go up")
    w.fake.set(signIn: .signedIn(uid: "uid-b"))
    await w.app.syncAccount()
    #expect(w.app.items.isEmpty)
    #expect(w.app.claim == nil)
    #expect(w.app.syncWaiting == 0)
    #expect(!w.fake.stored.keys.contains { $0.hasPrefix("users/uid-b/") }, "nothing of A's under B: \(w.fake.stored.keys.sorted())")
    w.fake.set(signIn: .signedIn(uid: "uid-test"))
    await w.app.syncAccount()
    #expect(w.app.item(item.id)?.name == "Owner A sofa", "A's list comes back")
    #expect(w.fake.stored.keys.contains { $0.hasPrefix("users/uid-test/") && $0.hasSuffix(item.id) }, "A's waiting row reaches A")
  }

  /// R43: the account was deleted on another device, so a new user id signs in. The old waiting rows never go up under it.
  @Test func afterADeleteElsewhereNoOldRowGoesUpUnderTheNewUser() async {
    let w = SyncWire()
    await w.app.syncAccount()
    let item = w.addItem("Old sofa")
    w.fake.set(signIn: .signedIn(uid: "uid-new"))
    await w.app.syncAccount()
    let underNew = w.fake.stored.keys.filter { $0.hasPrefix("users/uid-new/") }
    #expect(underNew.isEmpty, "\(underNew)")
    #expect(!w.account.ops.contains { $0.path.hasPrefix("users/uid-new/") && $0.path.hasSuffix(item.id) })
    #expect(w.app.items.isEmpty)
  }

  /// The first user adopts a list made before any sign in.
  @Test func theFirstUserAdoptsTheListMadeBeforeSignIn() async {
    let w = SyncWire()
    let item = w.addItem("Before sign in")
    await w.app.syncAccount()
    #expect(w.app.item(item.id) != nil)
    #expect(w.fake.stored.keys.contains { $0.hasSuffix(item.id) })
  }

  /// Use account list loads another sign in's list; the next sync under that user keeps it on screen.
  @Test func useAccountListIsAdoptedByTheNextSignIn() async throws {
    let w = SyncWire()
    let linker = FakeLinker()
    w.app.linker = linker
    await w.app.syncAccount()
    _ = w.addItem("sofa")
    let room = try #require(w.app.store.records.first { $0.key.hasPrefix("room/") }?.value)
    var theirItem = try #require(w.app.store.records.first { $0.key.hasPrefix("item/") }?.value.objectValue)
    theirItem["id"] = .string("00000000-0000-4000-8000-0000000000aa")
    theirItem["name"] = .string("piano")
    let claim = try #require(w.app.store.records["claim/\(AppModel.claimId)"])
    linker.tree = CloudTree(claim: claim, rooms: [room], items: [.object(theirItem)], cards: [])
    linker.answer = .inUse(LinkHandle("cred"))
    _ = await w.app.linkGoogle()
    // The switch signs this iPhone in as the other account.
    let fake = w.fake
    linker.onSwitch = { fake.set(signIn: .signedIn(uid: "uid-google")) }
    #expect(await w.app.useAccountList())
    #expect(w.app.olderLists().map(\.items) == [1], "this list is kept as an older list")
    await w.app.syncAccount()
    #expect(w.app.items.map(\.name) == ["piano"], "\(w.app.items.map(\.name)) \(w.app.lastError ?? "")")
  }
}
