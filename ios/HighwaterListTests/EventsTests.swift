import Foundation
import HighwaterLogic
import HybridKit
import Testing
@testable import Highwater_List

/// Analytics events (spec A 16.A9, HW-IOS-GAPS 7.1): only names in `shared/tables/events.json` go out, every name in it
/// is sent on its path, and an action logs `<name>_start`, then exactly one `<name>_end` with its result.
@MainActor
struct EventsTests {
  static let root = URL(fileURLWithPath: #filePath).deletingLastPathComponent().deletingLastPathComponent().appending(path: "HighwaterList")
  /// Names with no path on iPhone yet, each with its reason.
  static let notOnIPhone: [String: String] = [
    "model_get_start": "no model download on iPhone", "model_get_end": "no model download on iPhone",
    "link_start": "owed: row 7.10 (S19 Link and Sign out are not built on iPhone)", "link_end": "owed: row 7.10 (S19 Link and Sign out are not built on iPhone)",
    "sign_out_start": "owed: row 7.10 (S19 Link and Sign out are not built on iPhone)", "sign_out_end": "owed: row 7.10 (S19 Link and Sign out are not built on iPhone)",
    "page_read_start": "spec A line 438: the personal page is typed on iPhone", "page_read_end": "spec A line 438: the personal page is typed on iPhone",
  ]

  /// `log("x"` sends x; `act("x"` sends x_start and x_end. Not `\b`: Swift's word boundary reads `app.log` as one word.
  static func sent() throws -> Set<String> {
    var out: Set<String> = []
    for f in (FileManager.default.enumerator(atPath: root.path)?.allObjects as? [String] ?? []) where f.hasSuffix(".swift") {
      let text = try String(contentsOf: root.appending(path: f), encoding: .utf8)
      for m in text.matches(of: /(?:^|[^\w])log\("([a-z0-9_]+)"/) { out.insert(String(m.1)) }
      for m in text.matches(of: /(?:^|[^\w])act\("([a-z0-9_]+)"/) { out.formUnion(["\(m.1)_start", "\(m.1)_end"]) }
    }
    return out
  }

  @Test func everyEventInTheTableIsSentSomewhere() throws {
    let missing = Rig(claim: false).app.events.names.subtracting(try Self.sent()).subtracting(Self.notOnIPhone.keys).sorted()
    #expect(missing.isEmpty, "\(missing.count) events never sent: \(missing)")
  }

  @Test func everySentNameIsInTheTable() throws {
    let unknown = try Self.sent().subtracting(Rig(claim: false).app.events.names).sorted()
    #expect(unknown.isEmpty, "sent but not in the table: \(unknown)")
  }

  /// Each start has one end, and the last end says how it went.
  func pair(_ app: AppModel, _ base: String) -> (starts: Int, ends: Int, last: [String: TelemetryValue]?) {
    let ring = app.telemetry.ring
    let ends = ring.filter { $0.name == "\(base)_end" }
    return (ring.filter { $0.name == "\(base)_start" }.count, ends.count, ends.last?.params)
  }

  @Test func theActionsLogOneStartAndOneEndWithTheirResult() async throws {
    let r = Rig()
    let app = r.app
    #expect(pair(app, "claim_create").ends == 1)
    #expect(app.updateClaim(lossDate: "2026-10-27", cause: "flood", homeKind: "house"))
    let room = try #require(app.addRoom(name: "Den", kind: "other"))
    #expect(app.renameRoom(room, to: "Study"))
    app.moveRoom(app.room(room.id)!, by: -1)
    let sofa = r.add("Sofa", room: app.room(room.id))
    #expect(app.deleteRoom(app.room(room.id)!) != nil, "a room with items is refused")
    #expect(pair(app, "room_change").last?["result"] == .word("blocked"))
    var edited = sofa
    edited.qty = 2
    #expect(app.saveItem(edited))
    app.deleteItem(app.item(sofa.id)!)
    #expect(app.deleteRoom(app.room(room.id)!) == nil)
    app.setSync(true)
    #expect(app.makeArchive() != nil)

    for base in ["claim_create", "claim_edit", "room_change", "item_change", "sync_change", "archive"] {
      let p = pair(app, base)
      #expect(p.starts == p.ends && p.ends > 0, "\(base): \(p.starts) starts, \(p.ends) ends")
    }
    #expect(pair(app, "room_change").ends == 5, "add, rename, move, delete refused, delete")
    #expect(pair(app, "room_change").last?["result"] == .word("success"))
    #expect(pair(app, "item_change").last?["action"] == .word("delete"))
    #expect(pair(app, "sync_change").last?["on"] == .word("1"))
  }
}
