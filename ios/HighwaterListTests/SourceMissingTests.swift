import Foundation
import HighwaterLogic
import HybridKit
import HybridKitTesting
import Testing
@testable import Highwater_List

/// HW-IOS-GAPS 8.9 and 9.2 (R40, web source-missing.test.ts): the SDK answer names no side (no `modelVersion`). The kit
/// says cloud with `sourceReported` false, as web does; the app shows "Source not reported" (`chip.unknown`), never
/// "In the cloud" or "On this device", and the ledger counts no device success.
@MainActor
struct SourceMissingTests {
  /// A fake answer whose `modelVersion` is empty: the SDK named no side.
  static func unreported(_ text: String) -> FakeBackend.Step { .answer(text, source: .inCloud, model: "") }

  @Test func aNoteWithNoReportedSideShowsSourceNotReported() async {
    let r = Rig(steps: [Self.unreported("The sofa is soaked and swollen and will not dry.")])
    let item = r.add("Sofa")
    guard case let .note(_, side) = await r.app.writeNote(item: item, words: "wet, swollen") else { Issue.record("no note"); return }
    #expect(side == .unknown, "never In the cloud or On this device: \(String(describing: side))")
    let counts = await r.app.ai.ledger.store.entries().filter { $0.feature == "F3_note" && $0.source == .onDevice && $0.ok }
    #expect(counts.isEmpty, "no device success is counted")
  }

  @Test func tryItWithNoReportedSideShowsSourceNotReported() async throws {
    let r = Rig(steps: [Self.unreported("A kettle, a toaster and a set of plates are three things people keep in a kitchen.")])
    guard case let .success(v) = await r.app.ai.tryDevice() else { Issue.record("no answer"); return }
    #expect(AppModel.side(v.source, reported: v.reported) == .unknown)
  }

  @Test func aReportedSideStillShowsItsChip() {
    #expect(AppModel.side(.inCloud, reported: true) == .cloud)
    #expect(AppModel.side(.onDevice, reported: true) == .device)
    #expect(AppModel.side(.inCloud, reported: false) == .unknown)
  }
}
