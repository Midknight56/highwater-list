import Foundation
import HighwaterLogic
import HybridKit
import UIKit

/// The acts that call a model. Each one decides first whether the cloud may be used for this exact payload,
/// runs the call through the kit router, and stores any rows as unconfirmed proposals for the person to review.
extension AppModel {
  static func msWord(_ ms: Int) -> String {
    switch ms {
    case ..<1000: "lt1s"
    case ..<5000: "1to5s"
    case ..<20_000: "5to20s"
    case ..<60_000: "20to60s"
    default: "gt60s"
    }
  }

  static func sourceWord(_ s: AnswerSource?) -> String {
    switch s {
    case .onDevice: "device"
    case .inCloud: "cloud"
    case .byApp: "builtin"
    case nil: "none"
    }
  }

  /// The chip an item shows: only values a model made. Typed and built in values show none.
  /// The chip for an answer just given: "Source not reported" when the SDK named no side (R40, web features.ts sideOf),
  /// never "In the cloud" or "On this device" then.
  static func side(_ source: AnswerSource?, reported: Bool) -> SourceChip.Side? {
    guard reported else { return .unknown }
    switch source {
    case .onDevice: return .device
    case .inCloud: return .cloud
    default: return nil
    }
  }

  static func chip(for source: String) -> SourceChip.Side? {
    switch source {
    case "device": .device
    case "cloud": .cloud
    default: nil
    }
  }

  // The shared item schema has no unknown source. Keep the report alongside the item on this iPhone.
  static let unreportedSourceKind = "item_source_unreported"

  func chip(for item: Item) -> SourceChip.Side? {
    if store.get(Self.unreportedSourceKind, item.id, as: Bool.self) == true { return .unknown }
    return Self.chip(for: item.source)
  }

  func refreshLedger() async {
    // Each answer the checks refused, once (web events.ts logReject).
    let rows = await ai.ledger.store.entries()
    for row in rows.dropFirst(min(ledgerRowsSeen, rows.count)) {
      if let why = row.rejectReason {
        log("check_reject", ["feature": .word(row.feature.prefix(2).lowercased()), "reason": .word(reasonWord("check_reject", why))])
      }
    }
    ledgerRowsSeen = rows.count
    ledgerCounts = await ai.ledger.counts(waiting: (try? await queue.waitingCounts()) ?? [:])
    bytesUp = await ai.ledger.bytesUp()
  }

  /// A reason as the events table lists it; anything else is "unknown".
  func reasonWord(_ event: String, _ raw: String?) -> String {
    let word = switch raw {
    case FailureKind.rateLimited.rawValue: "http_429"
    case FailureKind.serverBusy.rawValue: "http_503"
    case FailureKind.unauthenticated.rawValue, FailureKind.appCheck.rawValue: "http_401"
    case FailureKind.forbidden.rawValue: "http_403"
    case FailureKind.tooLarge.rawValue: "http_413"
    default: raw ?? "unknown"
    }
    return events.allows(event, ["reason": .word(word)]) ? word : "unknown"
  }

  var roomRefs: [AIChecks.RoomRef] { rooms.map { AIChecks.RoomRef(id: $0.id, name: $0.name, kind: $0.kind) } }

  /// "Waiting for the cloud. Next try 3:00 PM." The time is the top of the next full hour when the server gave none.
  func waitingWords(feature: String) -> String {
    let at = waitingUntil[feature] ?? Self.topOfNextHour()
    log("wait_cloud_shown", ["feature": .word(feature.prefix(2).lowercased())])
    log("error_shown", ["code": .word("http_429")])
    return S.t("wait.cloud", ["time": Dates.clock(at)])
  }

  static func topOfNextHour(from date: Date = Date()) -> Date {
    let cal = Calendar.current
    let hour = cal.dateInterval(of: .hour, for: date)?.end ?? date.addingTimeInterval(3600)
    return hour
  }

  // MARK: F2 typed line (S6)

  static func leftOutWords(_ n: Int, includesMeasurement: Bool = false) -> String {
    S.t(includesMeasurement ? "line.left_count" : "line.left_out", ["n": n])
  }

  /// The sheet behind it: one entry for each row, with its own words and the reason.
  static func leftOutEntries(_ rows: [AIChecks.LeftRow]) -> [LeftOutEntry] {
    rows.map { r in
      let why: String = switch r.why {
      case .name: S.t("line.why_name")
      case .qty: S.t("line.why_qty", ["qty": r.qty])
      case .age: S.t("line.why_age", ["age": r.ageYears.map(String.init) ?? ""])
      case .measurement: S.t("line.why_measurement")
      }
      return LeftOutEntry(title: r.name.isEmpty ? S.t("line.no_name") : r.name, reason: why)
    }
  }

  enum LineResult {
    case added(rows: [Item], putIn: String?, note: String?, left: [AIChecks.LeftRow])
    case needsSend(SendRequest)
    case failed(String)
  }

  func submitLine(_ raw: String, roomId: String, approved: SendRequest? = nil) async -> LineResult {
    let line = String(raw.trimmingCharacters(in: .whitespacesAndNewlines).prefix(300))
    guard !line.isEmpty else { return .failed(S.t("line.empty")) }
    let values = page?.values ?? PersonalValues()
    let personal = PersonalScan.hit(line, values: values)
    let canCloud = canReadInCloud(line)
    let rooms = roomRefs
    let roomNames = rooms.map(\.name).filter { !canCloud || !PersonalScan.hit($0, values: values) }
    let prompts = ai.prompts.line(line, roomNames: roomNames)
    var preview = sendRequest(feature: "F2_line", text: prompts.tool)
    preview.followUpText = prompts.guided
    let approvedHere = approved?.payload == preview.payload && approved?.followUpText == preview.followUpText
      && approved?.modelName == preview.modelName
    let cloudText = canCloud && (approvedHere || consent.textFeatures.contains("F2_line"))
    // No model on this phone, and the cloud could answer but has not been asked yet: show S21 first.
    if canCloud, (approved != nil && !approvedHere) || (!ai.gate.isReady && !cloudText) { return .needsSend(preview) }
    if canCloud, approvedHere { recordSend(preview) }
    log("line_read_start")
    let started = Date()
    let out = await ai.readLine(line, rooms: rooms, cloudText: cloudText, request: prompts)
    await refreshLedger()
    let ms = Int(Date().timeIntervalSince(started) * 1000)
    var rows: [Item] = []
    var putIn: String?
    if let plain = out.plain {
      rows = addProposals([(plain.row.name, 1, "other", nil)], roomId: roomId, source: "typed", madeBy: "line", originalWords: plain.originalWords)
    } else {
      let source = out.reported ? Self.sourceWord(out.source) : "typed"
      for checked in out.rows {
        let target = checked.roomId ?? roomId
        if checked.roomId != nil, checked.roomId != roomId, let r = room(target) { putIn = r.name }
        rows += addProposals([(checked.row.name, checked.row.qty, checked.row.cat, checked.row.ageYears)], roomId: target,
                             source: source, madeBy: "line", sourceUnreported: !out.reported)
      }
    }
    log("line_read_end", ["source": .word(out.plain != nil ? "builtin" : Self.sourceWord(out.source)), "rows": .number(rows.count), "ms": .word(Self.msWord(ms)),
                          "ok": .word(out.plain == nil ? "1" : "0")])
    var note: String?
    if out.failure?.kind == .rateLimited || out.failure?.kind == .serverBusy { note = S.lineCloudBusy }
    // No model answer passed the checks: the line is kept as one plain row, and the screen says so (web, Android).
    if out.plain != nil, out.failure == .badOutput { note = S.t("line.error") }
    if personal { note = S.t("line.personal") }
    if out.plain == nil, out.rows.isEmpty, out.left.isEmpty { note = S.t("line.none") }
    return .added(rows: rows, putIn: putIn, note: note, left: out.left)
  }

  /// "Undo" after "Put in Kitchen": the rows go back to the room the person was in.
  func move(_ items: [Item], to roomId: String) {
    commit(items.compactMap { i -> (kind: String, id: String, value: any Encodable)? in
      guard var x = self.item(i.id) else { return nil }
      x.roomId = roomId
      x.revision += 1
      x.updatedAt = Dates.stamp()
      return ("item", x.id, x)
    })
  }

  // MARK: F3 damage note (S7)

  enum NoteResult {
    case note(text: String, side: SourceChip.Side?)
    case own(String)
    case needsSend(SendRequest)
  }

  func writeNote(item: Item, words: String, grantSend: Bool = false) async -> NoteResult {
    let notes = words.trimmingCharacters(in: .whitespacesAndNewlines)
    if notes.isEmpty || ai.prompts.noteRules?.keepOriginal(notes) == true { return .own(notes) }
    let scanText = item.name + " " + notes
    let canCloud = canReadInCloud(scanText)
    if grantSend, canCloud { grantText("F3_note") }
    let cloudText = canCloud && consent.textFeatures.contains("F3_note")
    if !ai.gate.isReady, !cloudText, canCloud {
      return .needsSend(sendRequest(feature: "F3_note", text: scanText))
    }
    log("note_write_start")
    let started = Date()
    let state = item.damageState.flatMap { labels.damageState[$0] }
    let r = await ai.writeNote(name: item.name, state: state, words: notes, cloudText: cloudText)
    await refreshLedger()
    let ms = Int(Date().timeIntervalSince(started) * 1000)
    switch r {
    case let .success(s):
      log("note_write_end", ["source": .word(Self.sourceWord(s.source)), "ms": .word(Self.msWord(ms)), "ok": .word("1")])
      return .note(text: s.value, side: Self.side(s.source, reported: s.reported) ?? .device)
    case .failure:
      log("note_write_end", ["source": .word("none"), "ms": .word(Self.msWord(ms)), "ok": .word("0")])
      return .own(notes)
    }
  }

  // MARK: F7 what else was here (S9)

  struct Suggestion {
    var pills: [AIChecks.Pill]
    var side: SourceChip.Side?
    var needsSend: SendRequest?
  }

  func suggestionScanText(room: Room) -> String {
    ([room.kind] + items(in: room.id).map(\.name)).joined(separator: ", ")
  }

  func suggest(roomId: String, grantSend: Bool = false) async -> Suggestion {
    guard let r = room(roomId) else { return Suggestion(pills: [], side: nil, needsSend: nil) }
    let onList = items(in: roomId).map(\.name)
    let shown = prefs.shownPrompts[roomId] ?? []
    let scanText = suggestionScanText(room: r)
    let canCloud = canReadInCloud(scanText)
    if grantSend, canCloud { grantText("F7_room") }
    let cloudText = canCloud && consent.textFeatures.contains("F7_room")
    if !ai.gate.isReady, !cloudText, canCloud {
      return Suggestion(pills: [], side: nil, needsSend: sendRequest(feature: "F7_room", text: scanText))
    }
    log("room_prompt_start")
    let out = await ai.suggest(roomKind: r.kind, onList: onList, shown: shown, cloudText: cloudText)
    await refreshLedger()
    prefs.shownPrompts[roomId] = Array(Set(shown + out.pills.map(\.name)))
    savePrefs()
    let side = out.source == nil ? nil : Self.side(out.source, reported: out.reported)
    return Suggestion(pills: out.pills, side: side, needsSend: nil)
  }

  /// A tapped pill becomes an unconfirmed row: quantity 1, the category from the built in map, made_by prompt.
  @discardableResult
  func addPill(_ pill: AIChecks.Pill, roomId: String, side: SourceChip.Side?) -> Item? {
    addProposals([(pill.name, 1, pill.category, nil)], roomId: roomId, source: pill.source == "builtin" ? "builtin" : (side == .cloud ? "cloud" : "device"), madeBy: "prompt").first
  }

  // MARK: F8 prices (S10)

  enum PriceResult {
    case applied(kept: Int, noPrice: Int, changed: Int, side: SourceChip.Side)
    case needsSend(SendRequest)
    case waiting(String)
    case queued
    case message(String)
  }

  /// Rows with no checked price, for S10.
  func priceRows(room roomId: String? = nil) -> [Item] {
    confirmedItems.filter { $0.priceState != .confirmed && (roomId == nil || $0.roomId == roomId) }
  }

  func suggestPrices(itemIds: [String], grantSend: Bool = false) async -> PriceResult {
    let rows = itemIds.compactMap(item).filter { $0.confirmed && $0.priceState != .confirmed }
    guard !rows.isEmpty else { return .message(S.t("prices.empty")) }
    let text = rows.map(\.name).joined(separator: ", ")
    let personal = PersonalScan.hit(text, values: page?.values ?? PersonalValues())
    let canCloud = !personal && cloudBlock(text: text) == nil && online
    if grantSend, canCloud { grantText("F8_price") }
    let cloudText = canCloud && consent.textFeatures.contains("F8_price")
    let numbered = rows.enumerated().map { (n: $0.offset + 1, name: $0.element.name, category: $0.element.category) }
    if !ai.gate.isReady && !cloudText {
      // Offline with no device model, or the cloud has not been asked: a job after the yes.
      if canCloud { return .needsSend(sendRequest(feature: "F8_price", text: text)) }
      if !online, consent.cloudHelpOn, cloudBlock(text: text) == nil || cloudBlock(text: text) == .offline {
        return .message(S.t("prices.when_connected"))
      }
      return .message(cloudBlock(text: text)?.words ?? "\(S.t("gate.missing")) \(S.t("gate.type_it"))")
    }
    log("price_start")
    let started = Date()
    let result = await ai.priceRanges(rows: numbered, country: claim?.country.map(Self.countryName), currency: currency, places: places, cloud: cloudText)
    await refreshLedger()
    let ms = Int(Date().timeIntervalSince(started) * 1000)
    switch result {
    case let .failure(f):
      log("price_end", ["source": .word("none"), "rows": .number(rows.count), "kept": .number(0), "ms": .word(Self.msWord(ms))])
      if f.isWaitingForCloud { return .waiting(waitingWords(feature: "F8_price")) }
      return .message(f.isModelMissing ? "\(S.t("gate.missing")) \(S.t("gate.type_it"))" : S.t("prices.error"))
    case let .success(p):
      var put: [(kind: String, id: String, value: any Encodable)] = []
      var changed = 0
      for (n, range) in p.ranges {
        let original = rows[n - 1]
        // The row as it is now (5c F8, T39): a deleted, renamed, recategorised or newly priced row keeps what the
        // person did and counts as changed, as web applyRanges and Android applyPrices.
        guard var now = item(original.id), now.name == original.name, now.category == original.category,
              now.priceState == original.priceState else {
          changed += 1
          continue
        }
        now.priceState = .estimate
        now.estLowMinor = range[0]
        now.estHighMinor = range[1]
        now.unitPriceMinor = nil
        now.priceOrigin = p.source == .inCloud ? "cloud_estimate" : "device_estimate"
        now.priceChecked = false
        now.revision += 1
        now.updatedAt = Dates.stamp()
        put.append(("item", now.id, now))
      }
      commit(put)
      log("price_end", ["source": .word(Self.sourceWord(p.source)), "rows": .number(rows.count), "kept": .number(put.count), "ms": .word(Self.msWord(ms))])
      return .applied(kept: put.count, noPrice: rows.count - put.count - changed, changed: changed, side: Self.side(p.source, reported: p.reported) ?? .device)
    }
  }

  // MARK: F1 photo (S5)

  enum Crop: String, CaseIterable {
    case whole, centre, left, right, top, bottom

    /// The words of `photo.crop_*`.
    var label: String { S.t("photo.crop_\(rawValue)") }

    func rect(in size: CGSize) -> CGRect {
      switch self {
      case .whole: CGRect(origin: .zero, size: size)
      case .centre: CGRect(x: size.width * 0.15, y: size.height * 0.15, width: size.width * 0.7, height: size.height * 0.7)
      case .left: CGRect(x: 0, y: 0, width: size.width / 2, height: size.height)
      case .right: CGRect(x: size.width / 2, y: 0, width: size.width / 2, height: size.height)
      case .top: CGRect(x: 0, y: 0, width: size.width, height: size.height / 2)
      case .bottom: CGRect(x: 0, y: size.height / 2, width: size.width, height: size.height / 2)
      }
    }
  }

  struct CropFile {
    var data: Data
    var width: Int
    var height: Int
  }

  /// The reviewed crop: re-drawn so metadata is gone, longest side 1,024, JPEG quality 80. Never the original.
  func makeCrop(photoId: String, crop: Crop) -> CropFile? {
    guard let image = displayImage(photoId), let cg = image.cgImage else { return nil }
    let size = CGSize(width: cg.width, height: cg.height)
    guard let part = cg.cropping(to: crop.rect(in: size).integral) else { return nil }
    let ui = UIImage(cgImage: part)
    let scale = min(1, 1024 / max(ui.size.width, ui.size.height))
    let target = CGSize(width: (ui.size.width * scale).rounded(), height: (ui.size.height * scale).rounded())
    let format = UIGraphicsImageRendererFormat.default()
    format.scale = 1
    format.opaque = true
    let out = UIGraphicsImageRenderer(size: target, format: format).image { _ in ui.draw(in: CGRect(origin: .zero, size: target)) }
    guard let data = out.jpegData(compressionQuality: 0.8) else { return nil }
    return CropFile(data: data, width: Int(target.width), height: Int(target.height))
  }

  /// True when "Review photo" may be offered: online, and every cloud check passes (a photo has its own yes).
  var cloudPhotoOffered: Bool { canReadInCloud("") }

  func cropRequest(_ c: CropFile) -> SendRequest {
    var r = sendRequest(feature: "F1_photo", text: "", kind: .photo,
                        attachments: [.init(kind: "image", name: S.t("photo.crop_name", ["w": c.width, "h": c.height]), bytes: c.data.count)])
    r.needsCrop = true
    return r
  }

  func readCrop(photoId: String, roomId: String, crop: CropFile) async -> LineResult {
    guard let r = room(roomId) else { return .failed(S.t("room.pick_first")) }
    if !ai.gate.isReady, !cloudPhotoOffered { return .added(rows: [], putIn: nil, note: nil, left: []) }
    log("photo_read_start")
    let started = Date()
    let out = await ai.readPhotoCrop(roomKind: r.kind, crop: crop.data, cloudAllowed: cloudPhotoOffered)
    await refreshLedger()
    let ms = Int(Date().timeIntervalSince(started) * 1000)
    switch out {
    case let .success(s):
      let rows = addProposals(s.value.map { ($0.name, $0.qty, $0.cat, nil) }, roomId: roomId, source: "cloud", madeBy: "photo", photoIds: [photoId])
      if var p = photo(photoId) {
        p.sharedCrop = true
        commit([("photo", p.id, p)])
      }
      log("photo_read_end", ["source": .word("cloud"), "rows": .number(rows.count), "ms": .word(Self.msWord(ms)), "ok": .word("1")])
      return .added(rows: rows, putIn: nil, note: rows.isEmpty ? S.t("photo.nothing") : nil, left: [])
    case let .failure(f):
      log("photo_read_end", ["source": .word("none"), "rows": .number(0), "ms": .word(Self.msWord(ms)), "ok": .word("0")]) // theme-ok: a log count, not a design value
      if f.isWaitingForCloud { return .failed(waitingWords(feature: "F1_photo")) }
      return .failed(S.t("photo.error"))
    }
  }
}
