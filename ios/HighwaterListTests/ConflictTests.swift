import Foundation
import HighwaterLogic
import HybridKit
import HybridKitTesting
import Testing
@testable import Highwater_List

/// HW-IOS-GAPS 2.6, conflicts (spec A 16.A4, web `Conflicts.tsx` and `journal.ts` keepLocal and takeCloud, Android
/// R27 `Core.kt` keepMine and takeCloud): the same item changed here and on another device. The row waits as a
/// conflict and the sheet offers "Use this version" (this copy goes up again at the account revision plus one) and
/// "Use account version" (the account copy replaces this one and the change stops waiting).
@MainActor
struct ConflictTests {
  let w = SyncWire()

  func path(_ i: Item) -> String { "\(SyncWire.claimPath)/items/\(i.id)" }

  /// The item is synced, another device steps it in the account, then this iPhone changes it too.
  func conflicted() async throws -> Item {
    let i = w.addItem("sofa")
    await w.app.syncAccount()
    var other = try #require(w.fake.stored[path(i)]?.objectValue)
    other["revision"] = .number(Double(i.revision + 1))
    other["name"] = .string("couch")
    w.fake.put(path(i), .object(other))
    var mine = w.app.item(i.id)!
    mine.name = "settee"
    #expect(w.app.saveItem(mine))
    await w.app.syncAccount()
    return w.app.item(i.id)!
  }

  @Test func aChangeOnTwoDevicesWaitsAsAConflict() async throws {
    let i = try await conflicted()
    #expect(w.app.syncConflicts.map(\.path) == ["claims/\(AppModel.claimId)/items/\(i.id)"])
    #expect(w.app.conflictName(w.app.syncConflicts[0]) == "settee")
    #expect(w.fake.stored[path(i)]?["name"] == .string("couch"))
  }

  @Test func useThisVersionSendsThisCopyAtTheNextRevision() async throws {
    let i = try await conflicted()
    let cloudRev = try #require(w.fake.stored[path(i)]?["revision"]?.numberValue)
    #expect(await w.app.keepMine(w.app.syncConflicts[0]))
    #expect(w.app.item(i.id)?.revision == Int(cloudRev) + 1)
    await w.app.syncAccount()
    #expect(w.app.syncConflicts.isEmpty && w.app.syncWaiting == 0)
    #expect(w.fake.stored[path(i)]?["name"] == .string("settee"))
    #expect(w.fake.stored[path(i)]?["revision"]?.numberValue == cloudRev + 1)
  }

  @Test func aLaterChangeHeldBehindTheConflictGoesUpWithIt() async throws {
    let i = try await conflicted()
    var again = w.app.item(i.id)!
    again.name = "settee two"
    #expect(w.app.saveItem(again))
    await w.app.syncAccount()
    #expect(w.app.syncConflicts.count == 1)
    #expect(await w.app.keepMine(w.app.syncConflicts[0]))
    await w.app.syncAccount()
    #expect(w.app.syncConflicts.isEmpty && w.app.syncWaiting == 0)
    #expect(w.fake.stored[path(i)]?["name"] == .string("settee two"))
  }

  @Test func useAccountVersionTakesTheAccountCopy() async throws {
    let i = try await conflicted()
    #expect(await w.app.takeCloud(w.app.syncConflicts[0]))
    #expect(w.app.item(i.id)?.name == "couch")
    #expect(w.app.syncConflicts.isEmpty && w.app.syncWaiting == 0)
    await w.app.syncAccount()
    #expect(w.fake.stored[path(i)]?["name"] == .string("couch"))
  }

  @Test func withNoSignalNothingChanges() async throws {
    let i = try await conflicted()
    w.fake.set(online: false)
    #expect(await w.app.takeCloud(w.app.syncConflicts[0]) == false)
    #expect(await w.app.keepMine(w.app.syncConflicts[0]) == false)
    #expect(w.app.item(i.id)?.name == "settee" && w.app.syncConflicts.count == 1)
  }
}
