import Foundation
#if DEBUG
import os
#endif
import HighwaterLogic
import HybridKit

/// A message for one field, shown under it ("Quantity is 1 to 999").
typealias FieldErrors = [String: String]

extension AppModel {
  var firstRunDone: Bool { prefs.tourDone }
  var hasClaim: Bool { claim != nil }

  func finishTour(skipped: Bool = false) {
    prefs.tourDone = true
    savePrefs()
    log("tour_end", ["skipped": .word(skipped ? "1" : "0")])
  }

  // MARK: Claim (S2)

  static let defaultRoomKinds = ["living_room", "kitchen", "bedroom", "bathroom", "garage", "other"]

  func claimErrors(lossDate: String, currency: String, places: Int) -> FieldErrors {
    var e: FieldErrors = [:]
    if !DueDates.isRealDate(lossDate) || lossDate > today() { e["date"] = S.t("setup.date_error") }
    if currency.count != 3 || !currency.allSatisfy({ $0.isASCII && $0.isUppercase }) { e["currency"] = S.t("setup.other_code_error") }
    if !(0...3).contains(places) { e["places"] = S.t("setup.places_error") }
    return e
  }

  /// "Start my list": creates the claim at the fixed id and six default rooms in one write.
  @discardableResult
  func startClaim(lossDate: String, cause: String, currency: String, places: Int, home: String) -> Bool {
    act("claim_create") { startClaimNow(lossDate: lossDate, cause: cause, currency: currency, places: places, home: home) }
  }

  private func startClaimNow(lossDate: String, cause: String, currency: String, places: Int, home: String) -> Bool {
    guard claim == nil, claimErrors(lossDate: lossDate, currency: currency, places: places).isEmpty else { return false }
    let now = Dates.stamp()
    let new = Claim(id: Self.claimId, lossDate: lossDate, cause: cause, currency: currency, currencyPlaces: places, homeKind: home, createdAt: now, updatedAt: now)
    var put: [(kind: String, id: String, value: any Encodable)] = [("claim", new.id, new)]
    for (i, kind) in Self.defaultRoomKinds.enumerated() {
      let room = Room(id: Dates.newId(), name: labels.roomKind[kind] ?? kind, kind: kind, order: i, createdAt: now, updatedAt: now)
      put.append(("room", room.id, room))
    }
    let ok = commit(put)
    if ok {
      prefs.lastRoomId = nil
      savePrefs()
      log("claim_create", ["cause": .word(cause), "home_kind": .word(home)])
    }
    return ok
  }

  /// "Claim details" in More. A changed loss date moves every calendar deadline counted from it.
  @discardableResult
  func updateClaim(lossDate: String, cause: String, homeKind: String) -> Bool {
    act("claim_edit") { updateClaimNow(lossDate: lossDate, cause: cause, homeKind: homeKind) }
  }

  private func updateClaimNow(lossDate: String, cause: String, homeKind: String) -> Bool {
    guard var c = claim, claimErrors(lossDate: lossDate, currency: c.currency, places: c.currencyPlaces).isEmpty else { return false }
    c.lossDate = lossDate
    c.cause = cause
    c.homeKind = homeKind
    c.revision += 1
    c.updatedAt = Dates.stamp()
    return commit([("claim", c.id, c)])
  }

  /// Due dates before and after a loss date change, for the confirm sheet.
  func dueChange(newLossDate: String) -> [(title: String, before: String, after: String)] {
    guard let claim else { return [] }
    return cards.filter { $0.kind == "deadline" && $0.inUse && $0.dateMode == "calendar_days" && $0.countsFrom == "loss_date" }.map { c in
      let before = DueDates.dueFor(.init(dateMode: c.dateMode, start: claim.lossDate, days: c.days, exactDueDate: nil), today: today()).due ?? "none"
      let after = DueDates.dueFor(.init(dateMode: c.dateMode, start: newLossDate, days: c.days, exactDueDate: nil), today: today()).due ?? "none"
      return (c.displayTitle, Dates.medium(before), Dates.medium(after))
    }
  }

  /// "Proof of loss moves from {a} to {b}." when a new loss date moves the proof of loss due date (web S19More), else nil.
  func lossChangeWords(newLossDate: String) -> String? {
    guard let claim, newLossDate != claim.lossDate,
          let c = cards.first(where: { $0.kind == "deadline" && $0.inUse && $0.deadlineTask == "proof_of_loss" && $0.dateMode == "calendar_days" && $0.countsFrom == "loss_date" })
    else { return nil }
    let due = { (start: String) in DueDates.dueFor(.init(dateMode: c.dateMode, start: start, days: c.days, exactDueDate: nil), today: self.today()).due }
    guard let a = due(claim.lossDate), let b = due(newLossDate), a != b else { return nil }
    return S.t("more.loss_change", ["a": Dates.medium(a), "b": Dates.medium(b)])
  }

  // MARK: Rooms (S3, S4)

  @discardableResult
  func addRoom(name: String, kind: String) -> Room? {
    act("room_change", ["action": "add"], { addRoomNow(name: name, kind: kind) }) { $0 == nil ? "failed" : "success" }
  }

  private func addRoomNow(name: String, kind: String) -> Room? {
    let n = name.trimmingCharacters(in: .whitespacesAndNewlines)
    guard !n.isEmpty, n.count <= 40, claim != nil else { return nil }
    let now = Dates.stamp()
    let room = Room(id: Dates.newId(), name: n, kind: kind, order: (rooms.map(\.order).max() ?? -1) + 1, createdAt: now, updatedAt: now)
    guard commit([("room", room.id, room)]) else { return nil }
    log("room_add", ["kind": .word(kind)])
    return room
  }

  @discardableResult
  func renameRoom(_ room: Room, to name: String) -> Bool {
    act("room_change", ["action": "rename"]) { renameRoomNow(room, to: name) }
  }

  private func renameRoomNow(_ room: Room, to name: String) -> Bool {
    let n = name.trimmingCharacters(in: .whitespacesAndNewlines)
    guard !n.isEmpty, n.count <= 40 else { return false }
    var r = room
    r.name = n
    r.revision += 1
    r.updatedAt = Dates.stamp()
    return commit([("room", r.id, r)])
  }

  /// nil when the room was deleted; else the reason it was refused ("Move or delete its 6 items first").
  func deleteRoom(_ room: Room) -> String? {
    act("room_change", ["action": "delete"], { deleteRoomNow(room) }) { $0 == nil ? "success" : "blocked" }
  }

  private func deleteRoomNow(_ room: Room) -> String? {
    let n = items(in: room.id).count
    if n > 0 { return S.t("room.delete_refused", ["n": n]) }
    commit(remove: [("room", room.id)])
    return nil
  }

  /// Move up or down, for people who cannot drag.
  func moveRoom(_ room: Room, by step: Int) {
    act("room_change", ["action": "move"]) { moveRoomNow(room, by: step) }
  }

  @discardableResult
  private func moveRoomNow(_ room: Room, by step: Int) -> Bool {
    guard let i = rooms.firstIndex(where: { $0.id == room.id }), (0..<rooms.count).contains(i + step) else { return false }
    var list = rooms
    list.swapAt(i, i + step)
    let now = Dates.stamp()
    let put: [(kind: String, id: String, value: any Encodable)] = list.enumerated().map { n, r in
      var x = r
      x.order = n
      if r.order != n { x.revision += 1; x.updatedAt = now }
      return ("room", x.id, x)
    }
    return commit(put)
  }

  func lastRoom() -> Room? { prefs.lastRoomId.flatMap(room) ?? rooms.first }

  func useRoom(_ id: String) {
    prefs.lastRoomId = id
    savePrefs()
  }

  // MARK: Items (S4, S7)

  func makeItem(roomId: String, name: String = "", qty: Int = 1, category: String = "other", source: String = "typed", madeBy: String = "manual",
                confirmed: Bool = true, ageYears: Int? = nil, photoIds: [String] = [], originalWords: String = "") -> Item {
    let now = Dates.stamp()
    return Item(id: Dates.newId(), roomId: roomId, name: name, qty: qty, category: category, ageYears: ageYears, source: source, madeBy: madeBy,
                confirmed: confirmed, photoIds: photoIds, originalWords: originalWords, createdAt: now, updatedAt: now)
  }

  /// Inline errors of S7. Save is disabled only by one of these, and the reason shows.
  func itemErrors(_ i: Item, priceText: String? = nil) -> FieldErrors {
    var e: FieldErrors = [:]
    let n = i.name.trimmingCharacters(in: .whitespacesAndNewlines)
    if n.isEmpty { e["name"] = S.t("item.name_error") } else if n.count > 80 { e["name"] = S.t("common.name_long", ["max": 80]) }
    if !(1...Money.qtyMax).contains(i.qty) { e["qty"] = S.t("item.qty_error") }
    if i.confirmed, i.damageState == nil { e["state"] = S.t("item.state_error") }
    if let a = i.ageYears, !(0...99).contains(a) { e["age"] = S.t("item.age_error") }
    if i.damageNote.count > 200 { e["note"] = S.t("item.note_long", ["max": 200]) }
    if let t = priceText, !t.trimmingCharacters(in: .whitespaces).isEmpty {
      switch Money.parse(t, places: places) {
      case .success: break
      case let .failure(f):
        e["price"] = f == .cap ? S.t("item.price_cap") : (f == .decimals ? S.t("item.places_error", ["n": places]) : S.t("item.price_error"))
      }
    }
    return e
  }

  @discardableResult
  func saveItem(_ item: Item) -> Bool {
    act("item_change", ["action": self.item(item.id) == nil ? "manual" : "edit", "made_by": item.madeBy]) { saveItemNow(item) }
  }

  private func saveItemNow(_ item: Item) -> Bool {
    let isNew = self.item(item.id) == nil
    guard itemErrors(item).isEmpty, items.count < Money.rowsMax || self.item(item.id) != nil else { return false }
    var i = item
    i.name = item.name.trimmingCharacters(in: .whitespacesAndNewlines)
    i.revision += self.item(item.id) == nil ? 0 : 1
    i.updatedAt = Dates.stamp()
    let ok = commit([("item", i.id, i)])
    if ok {
      useRoom(i.roomId)
      if isNew { log("item_keep", ["made_by": .word(i.madeBy)]) } else { log("item_edit", ["made_by": .word(i.madeBy)]) }
    }
    return ok
  }

  func deleteItem(_ item: Item) {
    act("item_change", ["action": "delete", "made_by": item.madeBy]) { deleteItemNow(item) }
  }

  @discardableResult
  private func deleteItemNow(_ item: Item) -> Bool {
    // A deleted row leaves every rule card's item list and every other row's "not doubles" list.
    var put: [(kind: String, id: String, value: any Encodable)] = []
    for c in cards where c.itemIds.contains(item.id) {
      var x = c
      x.itemIds.removeAll { $0 == item.id }
      x.revision += 1
      x.updatedAt = Dates.stamp()
      put.append(("rule_card", x.id, x))
    }
    let ok = commit(put, remove: [("item", item.id)])
    if ok { log("item_delete", ["made_by": .word(item.madeBy)]) }
    return ok
  }

  /// A typed price: the row becomes confirmed priced, checked, origin typed.
  func setTypedPrice(_ item: Item, minor: Int) -> Item {
    var i = item
    i.unitPriceMinor = minor
    i.priceState = .confirmed
    i.priceOrigin = "typed"
    i.priceChecked = true
    i.estLowMinor = nil
    i.estHighMinor = nil
    return i
  }

  /// "Use $450" on an estimate: accepted, but not checked until the person says so.
  func acceptEstimate(_ item: Item) -> Item {
    guard let lo = item.estLowMinor, let hi = item.estHighMinor else { return item }
    var i = item
    i.unitPriceMinor = Sums.mid(lo, hi)
    i.priceState = .confirmed
    i.priceChecked = false
    return i
  }

  func markChecked(_ item: Item) -> Item {
    var i = item
    if i.priceState == .confirmed { i.priceChecked = true }
    return i
  }

  // MARK: Proposals: keep and drop (S4, S5, S6, S9)

  /// Stores rows as unconfirmed proposals. They show on S4 with a dashed edge, and no number counts them.
  @discardableResult
  func addProposals(_ rows: [(name: String, qty: Int, cat: String, age: Int?)], roomId: String, source: String, madeBy: String, photoIds: [String] = [],
                    originalWords: String = "", sourceUnreported: Bool = false) -> [Item] {
    guard !rows.isEmpty else { return [] }
    let made = rows.map { r -> Item in
      var i = makeItem(roomId: roomId, name: String(r.name.prefix(80)), qty: r.qty, category: r.cat, source: source, madeBy: madeBy, confirmed: false,
                       ageYears: r.age, photoIds: photoIds, originalWords: originalWords)
      i.priceOrigin = "none"
      return i
    }
    var put: [(kind: String, id: String, value: any Encodable)] = made.map { ("item", $0.id, $0) }
    if sourceUnreported { put += made.map { (Self.unreportedSourceKind, $0.id, true) } }
    return commit(put) ? made : []
  }

  @discardableResult
  func keep(_ ids: [String], damage: String?) -> Bool {
    act("item_change", ["action": "keep", "made_by": ids.first.flatMap(item)?.madeBy ?? "manual"]) { keepNow(ids, damage: damage) }
  }

  @discardableResult
  private func keepNow(_ ids: [String], damage: String?) -> Bool {
    let now = Dates.stamp()
    let put: [(kind: String, id: String, value: any Encodable)] = ids.compactMap { id in
      guard var i = item(id), !i.confirmed else { return nil }
      i.confirmed = true
      if let damage { i.damageState = damage }
      i.revision += 1
      i.updatedAt = now
      return ("item", i.id, i)
    }
    let ok = commit(put)
    if ok { for (_, id, _) in put { log("item_keep", ["made_by": .word(item(id)?.madeBy ?? "manual")]) } }
    return ok
  }

  @discardableResult
  func drop(_ ids: [String]) -> Bool {
    let made = ids.compactMap { item($0)?.madeBy }
    return act("item_change", ["action": "drop", "made_by": made.first ?? "manual"]) {
      let ok = commit(remove: ids.compactMap { id in item(id).map { _ in ("item", id) } })
      if ok { for m in made { log("item_drop", ["made_by": .word(m)]) } }
      return ok
    }
  }

  // MARK: Doubles (S8)

  func merge(_ a: Item, _ b: Item) {
    func row(_ i: Item) -> AIChecks.MergeRow {
      AIChecks.MergeRow(id: i.id, createdAt: i.createdAt, qty: i.qty, photoIds: i.photoIds, priceState: i.priceState, unitPriceMinor: i.unitPriceMinor,
                        estLowMinor: i.estLowMinor, estHighMinor: i.estHighMinor, priceOrigin: i.priceOrigin, priceChecked: i.priceChecked,
                        ageYears: i.ageYears, condition: i.condition, brandModel: i.brandModel, damageNote: i.damageNote)
    }
    let m = AIChecks.mergeRows(row(a), row(b))
    guard let older = item(m.keep.id), let gone = item(m.deleteId) else { return }
    var keep = older
    keep.qty = m.keep.qty
    keep.photoIds = m.keep.photoIds
    keep.priceState = m.keep.priceState
    keep.unitPriceMinor = m.keep.unitPriceMinor
    keep.estLowMinor = m.keep.estLowMinor
    keep.estHighMinor = m.keep.estHighMinor
    keep.priceOrigin = m.keep.priceOrigin
    keep.priceChecked = m.keep.priceChecked
    keep.ageYears = m.keep.ageYears
    keep.condition = m.keep.condition
    keep.brandModel = m.keep.brandModel
    keep.damageNote = m.keep.damageNote
    keep.revision += 1
    keep.updatedAt = Dates.stamp()
    lastMerge = MergeUndo(keep: older, deleted: gone, expires: Date().addingTimeInterval(10))
    commit([("item", keep.id, keep)], remove: [("item", gone.id)])
  }

  func undoMerge() {
    guard let u = lastMerge, u.expires > Date() else { lastMerge = nil; return }
    commit([("item", u.keep.id, u.keep), ("item", u.deleted.id, u.deleted)])
    lastMerge = nil
  }

  /// "Two items": each id goes into the other's `not_double_of`.
  func keepBoth(_ a: Item, _ b: Item) {
    var x = a
    var y = b
    x.notDoubleOf = Array(Set(x.notDoubleOf + [b.id]))
    y.notDoubleOf = Array(Set(y.notDoubleOf + [a.id]))
    x.revision += 1
    y.revision += 1
    let now = Dates.stamp()
    x.updatedAt = now
    y.updatedAt = now
    commit([("item", x.id, x), ("item", y.id, y)])
  }

  // MARK: Walkthrough and delete (S19)

  var canLoadWalkthrough: Bool { items.isEmpty }

  /// Loads the built in walkthrough into an empty list, keeping any claim details and rooms already entered.
  @discardableResult
  func loadWalkthrough() -> Bool {
    act("walkthrough") { loadWalkthroughNow() }
  }

  private func loadWalkthroughNow() -> Bool {
    guard canLoadWalkthrough,
          let data = try? Data(contentsOf: shared.appending(path: "fixtures/walkthrough/claim.json")),
          let root = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any],
          let claimJSON = root["claim"], let roomsJSON = root["rooms"] as? [Any], let itemsJSON = root["items"] as? [Any] else { return false }
    log("walkthrough_load_start", [:])
    func decode<T: Decodable>(_ any: Any, as: T.Type) -> T? {
      (try? JSONSerialization.data(withJSONObject: any)).flatMap { try? JSONDecoder().decode(T.self, from: $0) }
    }
    guard let c = decode(claimJSON, as: Claim.self) else { return false }
    var put: [(kind: String, id: String, value: any Encodable)] = []
    if claim == nil { put.append(("claim", c.id, c)) }
    var roomIDs: [String: String] = [:]
    var nextOrder = (rooms.last?.order ?? -1) + 1
    for json in roomsJSON {
      guard var room = decode(json, as: Room.self) else { return false }
      let fixtureID = room.id
      if let existing = rooms.first(where: { $0.kind == room.kind && $0.name == room.name }) {
        roomIDs[fixtureID] = existing.id
      } else {
        if rooms.contains(where: { $0.id == fixtureID }) { room.id = Dates.newId() }
        roomIDs[fixtureID] = room.id
        room.order = nextOrder
        nextOrder += 1
        put.append(("room", room.id, room))
      }
    }
    for json in itemsJSON {
      guard var item = decode(json, as: Item.self), let roomID = roomIDs[item.roomId] else { return false }
      item.roomId = roomID
      put.append(("item", item.id, item))
    }
    let ok = commit(put)
    log("walkthrough_load_end", [:])
    return ok
  }

  /// "Delete my data": the whole owner store, then back to the tour.
  func deleteAllData() async {
    log("delete_data_start", [:])
    try? FileManager.default.removeItem(at: folder.appending(path: "originals"))
    try? FileManager.default.removeItem(at: folder.appending(path: "photos"))
    try? FileManager.default.removeItem(at: folder.appending(path: "thumbs"))
    try? FileManager.default.removeItem(at: folder.appending(path: "policies"))
    try? FileManager.default.removeItem(at: folder.appending(path: "work"))
    try? FileManager.default.removeItem(at: archiveFolder)
    try? FileManager.default.removeItem(at: exportFolder)
    // The sync journal: what still waited to go up goes with the list.
    try? FileManager.default.removeItem(at: folder.appending(path: "sync-journal.json"))
    syncWaiting = 0
    syncProblems = [:]
    syncConflicts = []
    // The kit's stores: its keys, the ledger, the queue file, and with Firebase the Firestore cache and the install id.
    // With no signal the install id stays (that call needs the network); every other step still runs.
    do {
      try await deleteDeviceData(stores: [UserDefaultsStore(defaults)], ledger: ai.ledger.store, queue: queue, cache: localCache)
    } catch {
      #if DEBUG
      os_log("delete my data: %{public}@", String(describing: error))
      #endif
    }
    jobsUnreadable = false
    try? store.clear()
    try? privateStore.clear()
    jobs = []
    prefs = Prefs(deviceId: Dates.newId())
    consent = Consent(ownerKey: "device", updatedAt: Dates.stamp())
    // Nothing is written back: the fresh settings are saved with the next change, or at the next start.
    reload()
    log("delete_data_end", [:])
  }
}

extension AppModel {
  /// Older lists kept on this device when an account list replaced them (7.3: account linking puts them here).
  var archiveFolder: URL { folder.appending(path: "archive") }

  /// The first Delete my data step: what goes from this device, and the older lists when there are any.
  func deleteScopeWords() -> String {
    let local = S.t("delete.scope_local", ["items": items.count, "photos": photos.count])
    let older = ((try? FileManager.default.contentsOfDirectory(atPath: archiveFolder.path)) ?? []).count
    return older > 0 ? local + "\n" + S.t("delete.scope_archives", ["n": older]) : local
  }

  /// "Save a copy": the validated records, the private fields and the original photos in one JSON file.
  func makeArchive() -> URL? {
    act("archive", ["action": "save"], { makeArchiveNow() }) { $0 == nil ? "failed" : "success" }
  }

  /// The copy of the list in use, as one JSON value (Save a copy writes it; opening an older list keeps it first).
  func copyJSON() -> JSONValue? {
    func object(_ v: JSONValue) -> Any? { try? JSONSerialization.jsonObject(with: Data(v.serialized().utf8), options: [.fragmentsAllowed]) }
    func rows(_ kind: String) -> [Any] {
      store.records.filter { $0.key.hasPrefix(kind + "/") }.sorted { $0.key < $1.key }.compactMap { object($0.value) }
    }
    func base64(_ relative: String) -> String { (try? Data(contentsOf: photoURL(relative)))?.base64EncodedString() ?? "" }
    var photosOut: [[String: Any]] = []
    for p in photos {
      guard let meta = store.records["photo/\(p.id)"].flatMap(object) else { continue }
      photosOut.append(["meta": meta, "original": base64(p.originalFile), "display": base64(p.file), "thumb": base64(p.thumbFile)])
    }
    let root: [String: Any] = [
      "format": "highwater-list-copy", "version": 2, "app_version": AppInfo.version, "made_on": today(),
      "claim": rows("claim").first ?? NSNull(), "rooms": rows("room"), "items": rows("item"), "cards": rows("rule_card"),
      "personal": privateStore.records["personal_page/page"].flatMap(object) ?? NSNull(), "photos": photosOut,
    ]
    return try? JSONValue(any: root)
  }

  /// Format 2, the file web `buildCopy()` and Android write: the claim, rooms, items, rule cards, the personal page and
  /// each photo with its original, display and thumbnail bytes. Never consent or preferences: those stay with this
  /// device, so a copy opened later never brings a yes (row 7.7).
  private func makeArchiveNow() -> URL? {
    guard let copy = copyJSON() else { return nil }
    let data = Data(copy.serialized().utf8)
    let name = "highwater-copy-\(today()).json"
    let url = exportFolder.appending(path: name)
    do { try data.write(to: url, options: .atomic); return url } catch { return nil }
  }
}
