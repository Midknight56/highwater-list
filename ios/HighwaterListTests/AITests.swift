import Foundation
import FoundationModels
import HighwaterLogic
import HybridKit
import HybridKitTesting
import Testing
@testable import Highwater_List

@MainActor
struct AITests {
  static func lines(_ items: [[String: Any]]) -> String { Rig.json(["items": items]) }

  @Test func credentialWaitShowsSignInUntilTheAnswer() async throws {
    let result = await checkCredentialWait(uid: nil, words: "Still waiting for sign in.",
                                           retry: .answer("A kettle.", source: .inCloud))
    let answer = try result.get()
    #expect(answer.text == "A kettle.")
  }

  @Test func credentialWaitShowsCloudUntilTheFailure() async {
    let result = await checkCredentialWait(uid: "u1", words: "Waiting for the cloud.", retry: .fail(.appCheck))
    guard case let .failure(error) = result else { Issue.record("Expected the retry to fail"); return }
    #expect(error.kind == .appCheck)
  }

  private func checkCredentialWait(uid: String?, words: String, retry: FakeBackend.Step) async
    -> Result<(text: String, ms: Int, source: AnswerSource, model: String?, reported: Bool), AIFailure> {
    let rig = Rig(claim: false)
    let (release, resume) = AsyncStream<Void>.makeStream()
    let backend = FakeBackend([.fail(.appCheck), retry], refresh: {
      for await _ in release {}
    })
    let clock = FakeClock()
    let ai = AIService(backend: backend, flags: AIFlags(cloudOn: true), config: rig.app.config,
                       shared: Rig.sharedURL, credentialClock: clock, currentUid: { uid })
    let status = CredentialWaitStatus()
    let call = Task { await status.run { await ai.tryCloud() } }

    let deadline = ContinuousClock.now + .seconds(1)
    while status.words == nil && ContinuousClock.now < deadline {
      try? await Task.sleep(for: .milliseconds(5))
    }
    #expect(status.words == words)
    resume.finish()
    let result = await call.value
    #expect(status.words == nil)
    #expect(clock.sleeps == [.seconds(8)])
    #expect(backend.refreshCount == 1)
    #expect(backend.requests.count == 2)
    return result
  }

  /// More names each cloud model once, light first (the two lists share names; the screen showed each twice).
  @Test func theModelListNamesEachModelOnce() {
    let r = Rig()
    let names = r.app.ai.modelNames
    #expect(names == Array(NSOrderedSet(array: r.app.ai.light + r.app.ai.heavy)) as? [String])
    #expect(Set(names).count == names.count && !names.isEmpty)
    let more = try! String(contentsOf: URL(fileURLWithPath: #filePath).deletingLastPathComponent().deletingLastPathComponent().appending(path: "HighwaterList/Screens/S19More.swift"), encoding: .utf8)
    #expect(more.contains("app.ai.modelNames.joined") && !more.contains("(app.ai.light + app.ai.heavy)"))
  }

  @Test func theDeviceModelCallsAddItemForTheLine() async {
    let args = Rig.json(["name": "microwave", "qty": 1, "cat": "appliances", "age_years": 2, "room": NSNull()])
    let r = Rig(steps: [.callTools(args, then: "done", source: .onDevice)])
    guard case let .added(rows, _, _, _) = await r.app.submitLine("microwave 2 years", roomId: r.living.id) else { Issue.record("no rows"); return }
    #expect(rows.map(\.name) == ["microwave"] && rows[0].ageYears == 2 && rows[0].source == "device" && !rows[0].confirmed)
    #expect(r.fake.requests.count == 1 && r.fake.requests[0].tools.count == 1)
    #expect(r.app.ledgerCounts["F2_line"]?.device == 1)
  }

  @Test func noRowFromTheToolsAsksOnceMoreWithGuidedGeneration() async {
    let json = Self.lines([["name": "bar stool", "qty": 2, "cat": "furniture", "age_years": NSNull(), "room": NSNull()]])
    let r = Rig(steps: [.answer("done", source: .onDevice), .answer(json, source: .onDevice)])
    guard case let .added(rows, _, _, _) = await r.app.submitLine("2 bar stools", roomId: r.living.id) else { Issue.record("no rows"); return }
    #expect(rows.map(\.name) == ["bar stool"] && rows[0].qty == 2)
    #expect(r.fake.requests.count == 2)
  }

  @Test func threeLineReadsKeepOneTVInTheCurrentRoom() async throws {
    let withoutAge = lineProposal("tv", cat: "electronics")
    let withAge = lineProposal("tv", cat: "electronics", age: 3)
    let withOffice = lineProposal("tv", cat: "electronics", age: 3, room: "Office")
    let reads = [[withAge, withOffice], [withoutAge, withAge], [withAge, withoutAge]]
    for (index, calls) in reads.enumerated() {
      let read = index + 1
      let r = lineRig(calls)
      _ = try #require(r.app.addRoom(name: "Office", kind: "office"))
      guard case let .added(rows, putIn, _, left) = await r.app.submitLine("55 inch tv, 3 years old", roomId: r.living.id) else {
        Issue.record("Expected an item proposal for read \(read)")
        return
      }
      #expect(rows.map { "\($0.name) x\($0.qty), age \($0.ageYears ?? -1)" } == ["tv x1, age 3"], "Read \(read)")
      #expect(rows.map(\.roomId) == [r.living.id] && putIn == nil, "Read \(read)")
      #expect(rows.allSatisfy { $0.source == "device" } && left.isEmpty)
      #expect(r.app.ledgerCounts["F2_line"]?.device == 1)
      #expect(r.fake.requests.map(\.route) == Array(repeating: .device, count: calls.count))
    }
  }

  @Test(arguments: [false, true])
  func lineProposalsCanFillBothAgeAndRoom(roomFirst: Bool) async throws {
    let withAge = lineProposal(" TV ", cat: "electronics", age: 3)
    let withRoom = lineProposal("tv", cat: "electronics", room: "Office")
    let r = lineRig(roomFirst ? [withRoom, withAge] : [withAge, withRoom])
    let office = try #require(r.app.addRoom(name: "Office", kind: "office"))

    let result = await r.app.ai.readLine("tv, 3 years old, in the office", rooms: r.app.roomRefs, cloudText: false)

    #expect(result.rows.map(\.row.ageYears) == [3])
    #expect(result.rows.map(\.roomId) == [office.id])
    #expect(result.left.isEmpty && result.plain == nil)
  }

  @Test func sameNameLineProposalsKeepDifferentStatedAgesQuantitiesAndRooms() async throws {
    let r = lineRig([
      lineProposal("chair", cat: "furniture", age: 3, room: "Office"),
      lineProposal("chair", cat: "furniture", age: 5, room: "Office"),
      lineProposal("chair", qty: 2, cat: "furniture", age: 3, room: "Office"),
      lineProposal("chair", cat: "furniture", age: 3, room: "Living room"),
    ])
    let office = try #require(r.app.addRoom(name: "Office", kind: "office"))

    let line = "office: one chair 3 years old, one chair 5 years old, 2 chairs 3 years old; living room: one chair 3 years old"
    let result = await r.app.ai.readLine(line, rooms: r.app.roomRefs, cloudText: false)

    #expect(result.rows.map(\.row.ageYears) == [3, 5, 3, 3])
    #expect(result.rows.map(\.row.qty) == [1, 1, 2, 1])
    #expect(result.rows.map(\.roomId) == [office.id, office.id, office.id, r.living.id])
    #expect(result.left.isEmpty && result.plain == nil)
  }

  @Test func anUnstatedAgeDoesNotFillALineProposal() async {
    let r = lineRig([lineProposal("tv", cat: "electronics"), lineProposal("tv", cat: "electronics", age: 5)])

    let result = await r.app.ai.readLine("55 inch tv", rooms: r.app.roomRefs, cloudText: false)

    #expect(result.rows.map(\.row.ageYears) == [nil])
    #expect(result.left == [.init(name: "tv", qty: 1, ageYears: 5, why: .age)])
  }

  @Test(arguments: ["dos sillas", "tree boxes of dishs"], [false, true])
  func onlyCountInReviewReachesLineScreen(_ line: String, toolCall: Bool) async {
    let name = line == "dos sillas" ? "sillas" : "dishs"
    let proposal = lineProposal(name, cat: "other")
    let rig = toolCall ? lineRig([proposal]) : Rig(steps: [
      .answer("done", source: .onDevice), .answer("{\"items\":[\(proposal)]}", source: .onDevice),
    ], online: false)

    guard case let .added(rows, putIn, note, left) = await rig.app.submitLine(line, roomId: rig.living.id) else {
      Issue.record("Expected a line result")
      return
    }
    #expect(rows.isEmpty && putIn == nil && note == nil)
    #expect(left == [.init(name: name, qty: 1, ageYears: nil, why: .qty)])
    #expect(AppModel.leftOutEntries(left).map(\.title) == [name])
    #expect(rig.fake.requests.count == (toolCall ? 1 : 2))
  }

  @Test func unreadToolCountTakesPriorityOverAnUnstatedAge() async {
    let rig = lineRig([lineProposal("dishs", cat: "other", age: 3)])

    guard case let .added(rows, _, note, left) = await rig.app.submitLine("tree boxes of dishs", roomId: rig.living.id) else {
      Issue.record("Expected a line result")
      return
    }
    #expect(rows.isEmpty && note == nil)
    #expect(left == [.init(name: "dishs", qty: 1, ageYears: 3, why: .qty)])
    #expect(rig.fake.requests.count == 1)
  }

  private func lineProposal(_ name: String, qty: Int = 1, cat: String, age: Int? = nil, room: String? = nil) -> String {
    Rig.json(["name": name, "qty": qty, "cat": cat, "age_years": age as Any? ?? NSNull(), "room": room as Any? ?? NSNull()])
  }

  private func lineRig(_ calls: [String]) -> Rig {
    Rig(steps: calls.map { .callTools($0, then: "done", source: .onDevice) }, online: false) {
      ToolCallBackend(fake: $0, callsPerResponse: calls.count)
    }
  }

  // FakeBackend plays one tool call per step. Play the whole batch inside one response.
  private struct ToolCallBackend: ModelBackend {
    let fake: FakeBackend
    let callsPerResponse: Int

    var knownAvailability: DeviceAvailability? { fake.knownAvailability }

    func deviceAvailability() async -> DeviceAvailability { await fake.deviceAvailability() }
    func refreshCredentials() async { await fake.refreshCredentials() }

    func respond(_ request: ModelRequest) async throws -> RawAnswer {
      for _ in 1..<callsPerResponse { _ = try await fake.respond(request) }
      return try await fake.respond(request)
    }

    func respond<T: Generable>(_ request: ModelRequest, generating type: T.Type) async throws -> (T, RawAnswer) {
      try await fake.respond(request, generating: type)
    }
  }

  @Test func anInventedItemIsDroppedAndTheLineBecomesOnePlainRow() async {
    let bad = Self.lines([["name": "diamond ring", "qty": 1, "cat": "jewelry_watches", "age_years": NSNull(), "room": NSNull()]])
    let r = Rig(steps: [.answer("done", source: .onDevice), .answer(bad, source: .onDevice), .answer(bad, source: .onDevice)])
    guard case let .added(rows, _, _, _) = await r.app.submitLine("sofa", roomId: r.living.id) else { Issue.record("no rows"); return }
    #expect(rows.map(\.name) == ["sofa"] && rows[0].source == "typed" && rows[0].originalWords == "sofa")
  }

  @Test func aRowThatFailsAContentCheckIsCountedAndListedBesideTheGoodRow() async {
    let both = Self.lines([["name": "kettle", "qty": 1, "cat": "appliances", "age_years": NSNull(), "room": NSNull()],
                           ["name": "diamond ring", "qty": 1, "cat": "jewelry_watches", "age_years": NSNull(), "room": NSNull()]])
    let r = Rig(steps: [.answer("done", source: .onDevice), .answer(both, source: .onDevice)])
    let out = await r.app.ai.readLine("a kettle", rooms: r.app.roomRefs, cloudText: false)
    #expect(out.rows.map(\.row.name) == ["kettle"] && out.plain == nil)
    #expect(out.dropped == 1 && out.left == [AIChecks.LeftRow(name: "diamond ring", qty: 1, ageYears: nil, why: .name)])
  }

  @Test func theLeftOutLineAndItsSheetReadTheSharedWords() async {
    let both = Self.lines([["name": "kettle", "qty": 1, "cat": "appliances", "age_years": NSNull(), "room": NSNull()],
                           ["name": "diamond ring", "qty": 1, "cat": "jewelry_watches", "age_years": NSNull(), "room": NSNull()],
                           ["name": "lamp", "qty": 4, "cat": "furniture", "age_years": 9, "room": NSNull()]])
    let r = Rig(steps: [.answer("done", source: .onDevice), .answer(both, source: .onDevice)])
    guard case let .added(rows, _, _, left) = await r.app.submitLine("a kettle and a lamp", roomId: r.living.id) else { Issue.record("no rows"); return }
    #expect(rows.map(\.name) == ["kettle"] && left.count == 2)
    #expect(AppModel.leftOutWords(left.count) == "2 items left out. They were not in your words.")
    #expect(AppModel.leftOutWords(1) == "1 item left out. It was not in your words.")
    let sheet = AppModel.leftOutEntries(left)
    #expect(sheet.map(\.title) == ["diamond ring", "lamp"])
    #expect(sheet.map(\.reason) == ["This name is not in your words.", "The number 4 is not in your words."])
    #expect(AppModel.leftOutEntries([.init(name: "", qty: 1, ageYears: 9, why: .age)]).map { [$0.title, $0.reason] } == [["No name", "The age 9 is not in your words."]])
  }

  @Test func aRowTheToolPassRefusedIsListedToo() async {
    let bad = Rig.json(["name": "diamond ring", "qty": 1, "cat": "jewelry_watches", "age_years": NSNull(), "room": NSNull()])
    let good = Self.lines([["name": "sofa", "qty": 1, "cat": "furniture", "age_years": NSNull(), "room": NSNull()]])
    let r = Rig(steps: [.callTools(bad, then: "done", source: .onDevice), .answer(good, source: .onDevice)])
    guard case let .added(rows, _, _, left) = await r.app.submitLine("sofa", roomId: r.living.id) else { Issue.record("no rows"); return }
    #expect(rows.map(\.name) == ["sofa"] && left.map(\.name) == ["diamond ring"])
  }

  @Test func aLineWithNothingLeftOutShowsNoLine() async {
    let r = Rig(steps: [.answer("done", source: .onDevice), .answer(Self.lines([["name": "sofa", "qty": 1, "cat": "furniture", "age_years": NSNull(), "room": NSNull()]]), source: .onDevice)])
    guard case let .added(_, _, _, left) = await r.app.submitLine("sofa", roomId: r.living.id) else { Issue.record("no rows"); return }
    #expect(left.isEmpty)
  }

  @Test func noModelAndNoCloudMakesOneRowByPlainCode() async {
    let r = Rig(availability: .appleIntelligenceNotEnabled)
    guard case let .added(rows, _, _, _) = await r.app.submitLine("sofa, 2 lamps", roomId: r.living.id) else { Issue.record("no rows"); return }
    #expect(rows.count == 1 && rows[0].name == "sofa, 2 lamps" && rows[0].originalWords == "sofa, 2 lamps")
    #expect(r.fake.requests.isEmpty)
  }

  @Test func aPersonalLineNeverReachesTheCloud() async {
    let json = Self.lines([["name": "photo albums", "qty": 1, "cat": "other", "age_years": NSNull(), "room": NSNull()]])
    let r = Rig(steps: [.answer("done", source: .onDevice), .answer(json, source: .onDevice)])
    r.cloudOn(text: ["F2_line"])
    _ = r.app.savePage(PersonalPage(insuredName: "Adrian Ferguson", updatedAt: Dates.stamp()))
    guard case let .added(_, _, note, _) = await r.app.submitLine("Ferguson family photo albums", roomId: r.living.id) else { Issue.record("no rows"); return }
    #expect(note == "This line has personal details. It stays on this device.")
    #expect(r.fake.requests.allSatisfy { $0.route == .device })
  }

  @Test func noDeviceModelButCloudAllowedShowsTheSheetFirst() async {
    let r = Rig(availability: .deviceNotEligible)
    r.cloudOn()
    guard case let .needsSend(req) = await r.app.submitLine("55 inch tv, 3 years old", roomId: r.living.id) else { Issue.record("expected the sheet"); return }
    #expect(req.payload.text.contains("55 inch tv, 3 years old") && req.kind == .text && req.feature == "F2_line")
    #expect(r.fake.requests.isEmpty)
  }

  @Test func cloudChecksRunInOrder() {
    let r = Rig()
    #expect(r.app.cloudBlock(text: "sofa") == .helpOff)
    r.app.consent.cloudHelpOn = true
    #expect(r.app.cloudBlock(text: "sofa") == .needsAge)
    r.app.consent.adult = "yes"
    #expect(r.app.cloudBlock(text: "sofa") == .needsCountry)
    r.app.consent.currentCountry = "DE"
    #expect(r.app.cloudBlock(text: "sofa") == .noFreshConfig)
    r.app.remoteFresh = true
    #expect(r.app.cloudBlock(text: "sofa") == .notOffered("DE"))
    r.app.consent.currentCountry = "CA"
    #expect(r.app.cloudBlock(text: "sofa") == nil)
    #expect(r.app.cloudBlock(text: "mail me at pat@example.com") == .personal)
  }

  @Test func cloudStaysOffUntilRemoteConfigIsFresh() {
    let r = Rig()
    r.app.consent.cloudHelpOn = true; r.app.consent.adult = "yes"; r.app.consent.currentCountry = "CA"
    r.app.saveConsent()
    #expect(!r.app.flags.isCloudOn)
    r.app.remoteFresh = true
    r.app.refreshCloudFlag()
    #expect(r.app.flags.isCloudOn)
  }

  @Test func theNoteWithAnInventedNumberIsRefusedAndTheOwnWordsStay() async {
    let bad = "The sofa is damaged: it lost 40 percent of its value."
    let r = Rig(steps: [.answer(bad, source: .onDevice), .answer(bad, source: .onDevice)])
    let item = r.add("Sofa")
    guard case let .own(words) = await r.app.writeNote(item: item, words: "wet, swollen") else { Issue.record("expected own words"); return }
    #expect(words == "wet, swollen")
  }

  @Test func aGoodNoteShowsWithItsChip() async {
    let r = Rig(steps: [.answer("The sofa is soaked and swollen and will not dry.", source: .onDevice)])
    let item = r.add("Sofa")
    guard case let .note(text, side) = await r.app.writeNote(item: item, words: "wet, swollen") else { Issue.record("no note"); return }
    #expect(text.contains("soaked") && side == .device)
  }

  @Test func priceRangesLandAsEstimatesThatCountAsNothingDocumented() async {
    let r = Rig(steps: [.answer(Rig.json(["estimates": [["n": 1, "low": 100, "high": 300]]]), source: .onDevice)])
    let item = r.add("Toaster", category: "appliances")
    guard case let .applied(kept, _, _, side) = await r.app.suggestPrices(itemIds: [item.id]) else { Issue.record("not applied"); return }
    let now = r.app.item(item.id)!
    #expect(kept == 1 && side == .device)
    #expect(now.priceState == .estimate && now.estLowMinor == 10000 && now.estHighMinor == 30000 && now.priceOrigin == "device_estimate" && !now.priceChecked)
    #expect(r.app.totals.documented == 0 && r.app.totals.estimated == 20000)
  }

  @Test func aBatchWithABadIdChangesNoPrice() async {
    let bad = Rig.json(["estimates": [["n": 2, "low": 100, "high": 300]]])
    let r = Rig(steps: [.answer(bad, source: .onDevice), .answer(bad, source: .onDevice)])
    let item = r.add("Toaster", category: "appliances")
    guard case let .message(m) = await r.app.suggestPrices(itemIds: [item.id]) else { Issue.record("expected a message"); return }
    #expect(m == "No price found. Type one.")
    #expect(r.app.item(item.id)?.priceState == PriceState.none)
  }

  @Test func theMoreSuggestionsNeverRepeatAndTopUpFromTheBuiltInList() async {
    let r = Rig(steps: [.answer(Rig.json(["suggestions": ["bath mat", "towels"]]), source: .onDevice)])
    let bath = r.app.rooms[3]
    r.add("Towels", room: bath, category: "bedding_linens")
    let s = await r.app.suggest(roomId: bath.id)
    #expect(s.pills.first == AIChecks.Pill(name: "bath mat", source: "model", category: "bedding_linens"))
    #expect(!s.pills.contains { $0.name == "towels" })
    #expect(s.pills.count >= 3 && s.side == .device)
  }

  @Test func withNoModelTheSuggestionsComeFromTheBuiltInListWithNoChip() async {
    let r = Rig(availability: .deviceNotEligible)
    let s = await r.app.suggest(roomId: r.living.id)
    #expect(!s.pills.isEmpty && s.pills.allSatisfy { $0.source == "builtin" } && s.side == nil)
  }

  @Test func theLetterDraftIsHeldUntilItsChecksPass() async {
    let digits = String(repeating: "I am writing about the loss of 5 items at my home. ", count: 6)
    let r = Rig(steps: [.answer(digits, source: .onDevice), .answer(digits, source: .onDevice)])
    guard case let .builtin(body) = await r.app.writeLetterDraft(asks: [.advance]) else { Issue.record("expected the built in letter"); return }
    #expect(body.contains("{{ITEM_COUNT}}") && body.contains("advance payment"))
  }

  @Test func aGoodLetterDraftHasItsNumbersPutInByCode() async {
    let opening = "Please help me with my claim after the hurricane."
    let r2 = Rig(steps: [.answer(opening, source: .onDevice)])
    r2.add("Sofa", price: 45000)
    guard case let .draft(draft, side, _) = await r2.app.writeLetterDraft(asks: []) else { Issue.record("no draft"); return }
    #expect(side == .device)
    #expect(draft == opening + "\n\n" + r2.app.builtinLetterBody(asks: []))
    let text = r2.app.composedLetter(body: draft)
    #expect(text.contains("The list has 1 items from 1 rooms.") && text.contains("$450.00") && text.contains("Dear Claims Team,"), "\(text)")
    #expect(!text.contains("{{"))
    #expect(r2.app.missingPolicyNumber)
  }

  @Test func photoRowsOnIPhoneAreCloudOnlyAndNeedAllTheChecks() async throws {
    let json = Rig.json(["items": [["name": "sofa", "qty": 1, "cat": "furniture"], ["name": "floor", "qty": 1, "cat": "other"]]])
    let r = Rig(steps: [.answer(json, source: .inCloud, model: "gemini-3.5-flash-lite")])
    guard case let .success(p) = r.app.addPhoto(data: AppModel.walkthroughRoomPhoto(), roomId: r.living.id) else { Issue.record("no photo"); return }
    guard case .failed = await r.app.readCrop(photoId: p.id, roomId: r.living.id, crop: r.app.makeCrop(photoId: p.id, crop: .whole)!) else { Issue.record("cloud is off, expected a refusal"); return }
    #expect(r.fake.requests.isEmpty)
    r.cloudOn()
    guard case let .added(rows, _, _, _) = await r.app.readCrop(photoId: p.id, roomId: r.living.id, crop: r.app.makeCrop(photoId: p.id, crop: .whole)!) else { Issue.record("no rows"); return }
    #expect(rows.map(\.name) == ["sofa"] && rows[0].source == "cloud" && rows[0].photoIds == [p.id])
    // HW-IOS-GAPS 9.1: the reviewed crop goes up as an image part, the same bytes the person reviewed.
    let sent = try #require(r.fake.requests.last?.files.first)
    #expect(sent.mimeType == "image/jpeg" && sent.data == r.app.makeCrop(photoId: p.id, crop: .whole)?.data)
    #expect(r.app.photo(p.id)?.sharedCrop == true)
  }

  @Test func theCropIsAFreshJPEGWithItsSize() {
    let r = Rig()
    guard case let .success(p) = r.app.addPhoto(data: AppModel.walkthroughRoomPhoto(), roomId: r.living.id) else { Issue.record("no photo"); return }
    guard let crop = r.app.makeCrop(photoId: p.id, crop: .left) else { Issue.record("no crop"); return }
    #expect(max(crop.width, crop.height) <= 1024 && crop.data.count > 0)
    #expect(AppModel.sniff(crop.data)?.mime == "image/jpeg")
  }

  @Test func theWaitingWordsGiveALocalTimeWithAMOrPM() {
    let r = Rig()
    var c = DateComponents(); c.year = 2026; c.month = 11; c.day = 17; c.hour = 15; c.minute = 0
    r.app.waitingUntil["F8_price"] = Calendar.current.date(from: c)
    #expect(r.app.waitingWords(feature: "F8_price") == "Waiting for the cloud. Next try 3:00 PM.")
  }

  @Test func theDeviceTryNeverFallsBackToTheCloud() async {
    let r = Rig(availability: .deviceNotEligible)
    r.cloudOn()
    guard case .failure = await r.app.ai.tryDevice() else { Issue.record("must fail with no model"); return }
    #expect(r.fake.requests.isEmpty)
  }
}
