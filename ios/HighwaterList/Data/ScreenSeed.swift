import Foundation
import HighwaterLogic
import HybridKit

#if DEBUG
extension AppModel {
  /// Fills an empty install for screen tests: the tour is done and the walkthrough claim is loaded, with the states
  /// each screen needs: estimates, an accepted estimate, two unconfirmed rows, doubles, photos, a policy page, rule
  /// cards, a letter and an offer. `-fakeCloud` also turns the scripted cloud on.
  func seedForScreens() {
    if !prefs.tourDone { prefs.tourDone = true; savePrefs() }
    if Launch.demoLeftRules {
      lastBooklet = BookletOutcome(kept: 2, dropped: 2, left: [
        AIChecks.LeftCard(kind: "sub_limit", title: "Jewelry limit", quote: "The limit for jewelry is USD 1,500 in total.", why: .amount),
        AIChecks.LeftCard(kind: "deadline", title: "Repair report", quote: "A repair report is due within ten (10) business days after a written request.", why: .quote),
      ], sourceId: "demo", unreadableParts: 0, pages: nil)
    }
    guard claim == nil else { return }
    loadWalkthrough()
    guard let claim else { return }
    let now = Dates.stamp()
    var put: [(kind: String, id: String, value: any Encodable)] = []
    let rows = items
    // Estimates, an accepted estimate that is not checked, a missing age.
    for (n, i) in rows.enumerated() {
      var x = i
      switch n {
      case 5, 6:
        x.priceState = .estimate; x.estLowMinor = 38000; x.estHighMinor = 52000; x.unitPriceMinor = nil; x.priceOrigin = "cloud_estimate"; x.priceChecked = false
      case 7:
        // An accepted estimate: confirmed at the midpoint, not checked, and it keeps its range (the schema asks for it).
        x.priceOrigin = "cloud_estimate"; x.priceChecked = false; x.estLowMinor = 3000; x.estHighMinor = 5000; x.unitPriceMinor = 4000
      case 8: x.ageYears = nil
      case 1: x.insurerPaidMinor = (x.unitPriceMinor ?? 0) * x.qty * 65 / 100
      case 2: x.insurerPaidMinor = (x.unitPriceMinor ?? 0) * x.qty
      default: break
      }
      put.append(("item", x.id, x))
    }
    // Photos.
    let living = rooms.first!
    var photoIds: [String] = []
    for n in 0..<3 {
      if case let .success(p) = addPhoto(data: Self.walkthroughRoomPhoto(seed: n), roomId: living.id) { photoIds.append(p.id) }
    }
    if var first = rows.first, let p = photoIds.first { first.photoIds = [p]; put.append(("item", first.id, first)) }
    if rows.count > 3, let p = photoIds.last { var x = rows[3]; x.photoIds = [p]; put.append(("item", x.id, x)) }
    // Two unconfirmed rows and a pair of doubles in the living room.
    var cloudRow = makeItem(roomId: living.id, name: "Floor lamp", qty: 1, category: "furniture", source: "cloud", madeBy: "photo", confirmed: false, photoIds: photoIds.first.map { [$0] } ?? [])
    cloudRow.createdAt = now
    var deviceRow = makeItem(roomId: living.id, name: "Bookshelf", qty: 1, category: "furniture", source: "device", madeBy: "line", confirmed: false, ageYears: 4)
    deviceRow.createdAt = now
    put.append(("item", cloudRow.id, cloudRow))
    put.append(("item", deviceRow.id, deviceRow))
    if let sofa = rows.first(where: { $0.name == "Sofa" }) {
      var twin = makeItem(roomId: sofa.roomId, name: "sofas", qty: 1, category: "furniture", source: "typed", madeBy: "line", ageYears: 2)
      twin.damageState = "damaged"
      twin.unitPriceMinor = 42000; twin.priceState = .confirmed; twin.priceOrigin = "typed"; twin.priceChecked = true
      twin.damageNote = "Soaked to the seat"
      put.append(("item", twin.id, twin))
    }
    if !commit(put) { print("SEED FAILED: \(lastError ?? "?")") }
    // Policy page, rule cards, letter.
    _ = savePage(PersonalPage(insuredName: "Pat Doe", address: "1 Shore Road\nKingston", policyNumber: "HL 2201 77", claimNumber: "CL-889",
                              contentsLimitMinor: 5_000_000, deductibleMinor: 100_000, periodStart: "2026-01-01", periodEnd: "2027-01-01", updatedAt: now))
    let sourceId = Dates.newId()
    let furniture = confirmedItems.filter { $0.category == "furniture" }.map(\.id)
    let proof = RuleCard(id: Dates.newId(), kind: "deadline", title: "Proof of loss", quote: "A proof of loss is due within sixty (60) calendar days after the date of loss.",
                         page: 2, endPage: 2, origin: "cloud", sourceId: sourceId, quoteSha256: Self.sha("proof"), amountText: nil, timingText: "within sixty (60) calendar days", scope: "quote_only", scopeConfirmed: true,
                         deadlineTask: "proof_of_loss", dateMode: "calendar_days", days: 60, countsFrom: "loss_date", inUse: true, model: "gemini-4-hydrogen", createdAt: now, updatedAt: now)
    let limit = RuleCard(id: Dates.newId(), kind: "sub_limit", title: "Furniture limit", quote: "For this wording, the total limit for the selected furniture items is USD 500.50.",
                         page: 1, endPage: 1, origin: "cloud", sourceId: sourceId, quoteSha256: Self.sha("limit"), amountText: "USD 500.50", amountMinor: 50050, scope: "selected_items", itemIds: furniture, scopeConfirmed: true,
                         inUse: true, model: "gemini-4-hydrogen", createdAt: now, updatedAt: now)
    let repair = RuleCard(id: Dates.newId(), kind: "deadline", title: "Repair report", quote: "A repair report is due within ten (10) business days after a written request.",
                          page: 3, endPage: 3, origin: "cloud", sourceId: sourceId, quoteSha256: Self.sha("repair"), timingText: "within ten (10) business days", scope: "quote_only", dateMode: "quote_only", model: "gemini-4-hydrogen", createdAt: now, updatedAt: now)
    if !commit([("rule_card", proof.id, proof), ("rule_card", limit.id, limit), ("rule_card", repair.id, repair)]) { print("SEED CARDS FAILED: \(lastError ?? "?")") }
    if !Launch.noLetter { saveLetter(body: builtinLetterBody(asks: [.advance]), asks: [.advance], origin: "builtin", model: nil, edited: false) }
    if Launch.fakeCloud {
      consent.cloudHelpOn = true; consent.adult = "yes"; consent.currentCountry = "CA"; saveConsent()
      remoteFresh = true
      refreshCloudFlag()
    } else if Launch.cloudConsent {
      consent.cloudHelpOn = true; consent.adult = "yes"; consent.currentCountry = "CA"; saveConsent()
    }
  }

  /// Ledger rows for the picture of S22 and S3's byte line, written through the kit's own ledger.
  func seedLedger() async {
    let t = Date()
    let entries: [LedgerEntry] = [
      LedgerEntry(feature: "F2_line", source: .onDevice, ok: true, milliseconds: 900, at: t),
      LedgerEntry(feature: "F2_line", source: .onDevice, ok: true, milliseconds: 1100, at: t),
      LedgerEntry(feature: "F3_note", source: .onDevice, ok: true, milliseconds: 700, at: t),
      LedgerEntry(feature: "F4_booklet", source: .inCloud, ok: true, modelName: "gemini-4-hydrogen", milliseconds: 9000, bytesUp: 31_200, at: t),
      LedgerEntry(feature: "F8_price", source: .inCloud, ok: true, modelName: "gemini-3.5-flash-lite", milliseconds: 2400, bytesUp: 1_800, at: t),
      LedgerEntry(feature: "F8_price", source: nil, ok: false, rejectReason: "ids", failure: .badOutput, milliseconds: 1500, at: t),
      LedgerEntry(feature: "F6_letter", source: .onDevice, ok: true, milliseconds: 2100, at: t),
    ]
    for e in entries { await ai.ledger.record(e) }
    await refreshLedger()
  }
}
#endif
