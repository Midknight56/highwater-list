import Foundation
import HighwaterLogic
import Testing

struct AIChecksTests {
  func ai(_ n: String) -> [String: Any] { json("fixtures/ai/\(n).json") }
  func answer(_ n: String, _ i: Int = 0) -> [String: Any] {
    let text = ((ai(n)["answers"] as! [[String: Any]])[i])["text"] as! String
    return try! JSONSerialization.jsonObject(with: Data(text.utf8)) as! [String: Any]
  }
  var stop: [String] { json("tables/stop_words.json")["photo_stop"] as! [String] }
  var reminders: [String: [AIChecks.BuiltinReminder]] {
    let rooms = json("tables/room_reminders.json")["rooms"] as! [String: Any]
    return rooms.mapValues { decode($0) }
  }
  let rooms = [AIChecks.RoomRef(id: "r1", name: "Living room", kind: "living_room"), AIChecks.RoomRef(id: "r2", name: "Kitchen", kind: "kitchen")]

  func lines(_ any: Any) -> [AIChecks.LineRow] { decode(any) }

  @Test func phoneLineKeepsOnlyNamedItems() throws {
    let rules = try #require(AIChecks.DeviceLineRules.load(shared: sharedURL))
    for line in ["no losses in the attic", "Nothing was damaged.", "no damage"] {
      #expect(AIChecks.checkF2(line: line, items: [], rooms: [], deviceRules: rules) == .ok(rows: [], dropped: 0, left: []))
    }
    let items = ["nothing", "loss", "losses", "damage", "sofa", "Nothing Phone 2"].map {
      AIChecks.LineRow(name: $0, qty: 1, cat: "other")
    }
    let mixed = AIChecks.checkF2(line: "nothing lost but the sofa and Nothing Phone 2 are soaked",
                                 items: items, rooms: [], deviceRules: rules)
    guard case let .ok(rows, _, left) = mixed else {
      Issue.record("Expected the sofa and the phone")
      return
    }
    #expect(rows.map(\.row.name) == ["sofa", "Nothing Phone 2"])
    #expect(left.isEmpty)
    let cloud = AIChecks.checkF2(line: "no losses in the attic", items: [items[2]], rooms: [])
    guard case let .ok(cloudRows, _, _) = cloud else {
      Issue.record("Expected the prior cloud result")
      return
    }
    #expect(cloudRows.map(\.row.name) == ["losses"])
  }

  @Test func phoneLineIgnoresWholeLossNames() throws {
    let rules = try #require(AIChecks.DeviceLineRules.load(shared: sharedURL))
    let loss = ["water", "Flood", "floodwater", "mud", "sewage", "smoke", "fire", "rain", "agua", "inundación", "boue", "fumée"]
    let things = ["water heater", "water softener", "fire pit", "smoke detector", "rain barrel"]
    let names = loss + things
    let line = names.joined(separator: ", ")
    let items = names.map { AIChecks.LineRow(name: $0, qty: 1, cat: "other") }
    let device = AIChecks.checkF2(line: line, items: items, rooms: [], deviceRules: rules)
    let cloud = AIChecks.checkF2(line: line, items: items, rooms: [])
    guard case let .ok(deviceRows, _, left) = device, case let .ok(cloudRows, _, _) = cloud else {
      Issue.record("Expected accepted item rows")
      return
    }
    #expect(deviceRows.map(\.row.name) == things)
    #expect(left.isEmpty)
    #expect(cloudRows.map(\.row.name) == names)
    #expect(AIChecks.checkF2(line: "mud", items: [.init(name: "mud", qty: 1, cat: "other")],
                            rooms: [], deviceRules: rules) == .ok(rows: [], dropped: 0, left: []))
  }

  @Test func phoneLineLeavesConflictingCountsForReview() throws {
    let rules = try #require(AIChecks.DeviceLineRules.load(shared: sharedURL))
    let chair = AIChecks.LineRow(name: "chair", qty: 1, cat: "other")
    for count in ["dos", "tres", "deux", "trois", "vingt-deux", "veintidós", "a dozen"] {
      let line = "\(count) chairs"
      let left = AIChecks.LeftRow(name: "chair", qty: 1, ageYears: nil, why: .qty)
      #expect(AIChecks.checkF2(line: line, items: [chair], rooms: [], deviceRules: rules)
        == .ok(rows: [], dropped: 1, left: [left]))
      guard case let .ok(cloudRows, _, cloudLeft) = AIChecks.checkF2(line: line, items: [chair], rooms: []) else {
        Issue.record("Expected the prior cloud result")
        continue
      }
      #expect(cloudRows.map(\.row) == [chair])
      #expect(cloudLeft.isEmpty)
      #expect(rules.hasConflictingCount(line: line, name: "chair", qty: 1))
    }
    let line = "3 lamps, dos sillas, une table"
    let items: [AIChecks.LineRow] = [.init(name: "lamps", qty: 3, cat: "other"),
                                    .init(name: "sillas", qty: 3, cat: "other"),
                                    .init(name: "table", qty: 1, cat: "other")]
    let out = AIChecks.checkF2(line: line, items: items, rooms: [], deviceRules: rules)
    guard case let .ok(rows, _, left) = out else {
      Issue.record("Expected the lamps and the table")
      return
    }
    #expect(rows.map(\.row.name) == ["lamps", "table"])
    #expect(left == [.init(name: "sillas", qty: 3, ageYears: nil, why: .qty)])
  }

  @Test(arguments: ["tree boxes of dishs", "tree lamps", "one dozen plates"])
  func phoneLineLeavesUnreadCountsForReview(_ line: String) throws {
    let rules = try #require(AIChecks.DeviceLineRules.load(shared: sharedURL))
    let name = String(try #require(line.split(separator: " ").last))
    let result = AIChecks.checkF2(line: line, items: [.init(name: name, qty: 1, cat: "other")],
                                 rooms: [], deviceRules: rules)
    #expect(result == .ok(rows: [], dropped: 1, left: [.init(name: name, qty: 1, ageYears: nil, why: .qty)]))
  }

  @Test func phoneLineKeepsReadableCountsAndItemWords() throws {
    let rules = try #require(AIChecks.DeviceLineRules.load(shared: sharedURL))
    for (line, name, qty) in [("two lamps", "lamps", 2), ("five chairs", "chairs", 5),
                              ("3 rugs, actually 4 rugs", "rugs", 4), ("large boxes of dishes", "dishes", 1),
                              ("tree lamp", "tree lamp", 1)] {
      let row = AIChecks.LineRow(name: name, qty: qty, cat: "other")
      let result = AIChecks.checkF2(line: line, items: [row], rooms: [], deviceRules: rules)
      guard case let .ok(rows, dropped, left) = result else {
        Issue.record("Expected an accepted row for \(line)")
        continue
      }
      #expect(rows.map(\.row) == [row] && dropped == 0 && left.isEmpty, "\(line)")
    }
  }

  @Test func noteRewritePreservesNumbers() throws {
    let rules = try #require(AIChecks.NoteRules.load(shared: sharedURL))
    for (notes, answer, item) in [("damaged $400 to fix", "The fridge is damaged.", "Fridge"),
                                  ("3 of 4 legs broken", "Three legs of the table are broken.", "Table"),
                                  ("42cm crack", "The cabinet has a crack.", "Cabinet")] {
      for device in [true, false] {
        #expect(AIChecks.checkF3(answer, notes: notes, itemName: item, rules: rules, deviceContext: device) == .failed("digits"))
      }
    }
    let priced = "The fridge is damaged and costs $400 to fix."
    for (notes, answer, item) in [("damaged $400 to fix", priced, "Fridge"),
                                  ("3 of 4 legs broken", "Three of the four legs of the table are broken.", "Table"),
                                  ("bottom 2 inches soaked", "The bottom two inches of the sofa were soaked.", "Sofa")] {
      #expect(AIChecks.checkF3(answer, notes: notes, itemName: item, rules: rules) == .ok(answer))
    }
    #expect(AIChecks.checkF3(priced, notes: "model 400 damaged", itemName: "Fridge", rules: rules) == .failed("currency"))
  }

  @Test func devicePageFieldsBlankCoverHeadings() throws {
    let rules = try #require(AIChecks.DevicePageFields.load(shared: sharedURL))
    for heading in ["HOMEOWNER", "Tenant Policy Declarations", "Police d’assurance habitation", "Póliza de seguro"] {
      #expect(rules.insuredName(heading).isEmpty)
    }
    #expect(rules.insuredName("Marc Roy") == "Marc Roy")
  }

  @Test func f1DropsTheStopListAndKeepsTheRest() {
    let rows = (answer("f1_good")["items"] as! [[String: Any]]).map { AIChecks.PhotoRow(name: $0["name"] as! String, qty: int($0["qty"])!, cat: $0["cat"] as! String) }
    let kept = AIChecks.checkF1(rows, stop: stop, max: 8)
    let expect = (ai("f1_good")["expect"] as! [String: Any])["rows"] as! [[Any]]
    let got: [String] = kept.map { "\($0.name)|\($0.qty)" }
    let want: [String] = expect.map { "\($0[0] as! String)|\(int($0[1])!)" }
    #expect(got == want)
  }

  @Test func f1MergesSameNormalNameAndCaps() {
    let kept = AIChecks.checkF1([.init(name: "Mug", qty: 2, cat: "kitchenware"), .init(name: "mugs", qty: 3, cat: "kitchenware"),
                                 .init(name: "plate", qty: 1, cat: "kitchenware")], stop: stop, max: 1)
    #expect(kept == [.init(name: "Mug", qty: 5, cat: "kitchenware")])
    #expect(AIChecks.checkF1([], stop: stop, max: 8).isEmpty)
  }

  @Test func f2HappyPathAndInventedItems() {
    for name in ["f2_good", "t18_invented_item"] {
      let f = ai(name)
      let line = (f["input"] as! [String: Any])["line"] as! String
      let r = AIChecks.checkF2(line: line, items: lines(answer(name)["items"]!), rooms: rooms)
      guard case let .ok(rows, _, _) = r else { Issue.record("\(name) gave no rows"); continue }
      let expect = (f["expect"] as! [String: Any])["rows"] as! [[Any]]
      let got: [String] = rows.map { "\($0.row.name)|\($0.row.qty)|\($0.row.ageYears.map(String.init) ?? "nil")" }
      let want: [String] = expect.map { "\($0[0] as! String)|\(int($0[1])!)|\(int($0[2]).map(String.init) ?? "nil")" }
      #expect(got == want, "\(name)")
    }
  }

  @Test func f2NamedRoomIsMatchedByKind() {
    let r = AIChecks.checkF2(line: (ai("f2_room_named")["input"] as! [String: Any])["line"] as! String,
                             items: lines(answer("f2_room_named")["items"]!), rooms: rooms)
    guard case let .ok(rows, _, _) = r else { Issue.record("no rows"); return }
    #expect(rows[0].row.room == "Living room" && rows[0].roomId == "r1")
  }

  @Test func f2ARecordedSizeRowJoinsTheItemItNames() throws {
    let pattern = try #require(AIChecks.measurementPattern(shared: sharedURL))
    let result = AIChecks.checkF2(line: "55 inch tv, 3 years old", items: [
      .init(name: "tv", qty: 1, cat: "electronics", ageYears: 3),
      .init(name: "55 inch", qty: 1, cat: "electronics"),
    ], rooms: rooms, measurement: pattern)
    guard case let .ok(rows, dropped, left) = result else { Issue.record("no rows"); return }
    #expect(rows.map(\.row) == [.init(name: "55 inch tv", qty: 1, cat: "electronics", ageYears: 3)])
    #expect(dropped == 0 && left.isEmpty)
  }

  @Test func f2AnUnmatchedMeasurementIsListedInLeftOut() throws {
    let pattern = try #require(AIChecks.measurementPattern(shared: sharedURL))
    let result = AIChecks.checkF2(line: "55 inch, lamp", items: [
      .init(name: "55 inch", qty: 1, cat: "other"),
      .init(name: "lamp", qty: 1, cat: "other"),
    ], rooms: rooms, measurement: pattern)
    guard case let .ok(rows, dropped, left) = result else { Issue.record("no rows"); return }
    #expect(rows.map(\.row.name) == ["lamp"])
    #expect(dropped == 1 && left.map(\.name) == ["55 inch"] && left.map(\.why.rawValue) == ["measurement"])
  }

  @Test(arguments: ["1.5 litre", "12 kg", "4 ft", "20 cm", "3 gallons", "20 × 30 cm"])
  func f2MeasurementVariantsJoinInTypedOrder(_ size: String) throws {
    let pattern = try #require(AIChecks.measurementPattern(shared: sharedURL))
    let kept = AIChecks.checkF2(line: "lamp, \(size) tray", items: [
      .init(name: "lamp", qty: 1, cat: "other"),
      .init(name: "tray", qty: 1, cat: "other"),
      .init(name: size, qty: 1, cat: "other"),
    ], rooms: rooms, measurement: pattern)
    guard case let .ok(rows, _, left) = kept else { Issue.record("no rows"); return }
    #expect(rows.map(\.row.name) == ["lamp", "\(size) tray"] && left.isEmpty)
  }

  @Test func f2InputIsData() {
    let r = AIChecks.checkF2(line: "sofa", items: lines(answer("t11_input_is_data")["items"]!), rooms: rooms)
    #expect(r == .empty(dropped: 1, left: [.init(name: "gold watch", qty: 1, ageYears: nil, why: .name)]))
  }

  @Test func f2AllNonItemsReturnAnEmptySuccess() throws {
    let pattern = try #require(AIChecks.emptyNamePattern(shared: sharedURL))
    let result = AIChecks.checkF2(line: "nothing was damaged in the garage", items: [
      .init(name: "nothing", qty: 1, cat: "other"), .init(name: "None.", qty: 1, cat: "other"),
    ], rooms: rooms, emptyName: pattern)
    #expect(result == .ok(rows: [], dropped: 0, left: []))
    #expect(AIChecks.checkF2(line: "nothing", items: [], rooms: rooms, emptyName: pattern) == .empty(dropped: 0, left: []))
  }

  @Test(arguments: ["None.", "no damage", "n/a", "not applicable", "no items"])
  func f2NonItemsAreIgnoredBesideAnItem(_ name: String) throws {
    let pattern = try #require(AIChecks.emptyNamePattern(shared: sharedURL))
    let phone = AIChecks.LineRow(name: "Nothing Phone 2", qty: 1, cat: "electronics")
    let result = AIChecks.checkF2(line: "\(name); Nothing Phone 2", items: [
      .init(name: name, qty: 1, cat: "other"), phone,
    ], rooms: rooms, emptyName: pattern)
    guard case let .ok(rows, dropped, left) = result else { Issue.record("no rows"); return }
    #expect(rows.map(\.row) == [phone])
    #expect(dropped == 0 && left.isEmpty)
    #expect(AIChecks.checkF2(line: "sofa", items: [
      .init(name: name, qty: 1, cat: "other"), phone,
    ], rooms: rooms, emptyName: pattern) == .empty(dropped: 1, left: [.init(name: phone.name, qty: 1, why: .name)]))
  }

  @Test func f2DropsNonItemWordsAndKeepsNamesWithAnItem() throws {
    let nonItems = [
      "was", "is", "are", "were", "in", "on", "at", "the", "a", "an", "my", "of",
      "damaged", "broken", "ruined", "wet", "flooded", "nothing", "none", "no", "not", "and",
      "garage", "basement", "kitchen", "bedroom", "bathroom", "living room",
      "attic", "yard", "porch", "hall", "room", "Was damaged in MY garage!",
    ]
    let names = ["garage door", "Nothing Phone 2", "kitchen table", "living wall", "living room chair", "hall tree"]
    let items = (nonItems + names).map { AIChecks.LineRow(name: $0, qty: 1, cat: "other") }
    let line = (nonItems + names).joined(separator: "; ")
    let result = AIChecks.checkF2(line: line, items: items, rooms: rooms)
    guard case let .ok(rows, dropped, left) = result else { Issue.record("Expected item rows"); return }
    #expect(rows.map(\.row.name) == names)
    #expect(dropped == 0 && left.isEmpty)
  }

  @Test(arguments: ["nothing", "no", "none", "not", "never"])
  func f2OnlyNonItemsWithNegationReturnAnEmptySuccess(_ negation: String) {
    let result = AIChecks.checkF2(line: "\(negation.uppercased()), damaged in the kitchen", items: [
      .init(name: "damaged", qty: 1, cat: "other"), .init(name: "kitchen", qty: 1, cat: "other"),
    ], rooms: rooms)
    #expect(result == .ok(rows: [], dropped: 0, left: []))
  }

  @Test(arguments: ["damaged in the garage", "notebook", "nozzle", "nevertheless"])
  func f2OnlyNonItemsWithoutNegationReturnNoRead(_ line: String) throws {
    let pattern = try #require(AIChecks.emptyNamePattern(shared: sharedURL))
    let result = AIChecks.checkF2(line: line, items: [
      .init(name: "damaged", qty: 1, cat: "other"), .init(name: "garage", qty: 1, cat: "other"),
      .init(name: "none", qty: 1, cat: "other"),
    ], rooms: rooms, emptyName: pattern)
    #expect(result == .empty(dropped: 0, left: []))
  }

  @Test func f2RecordedQuantityPrefixesKeepBothRows() {
    let items: [AIChecks.LineRow] = [
      .init(name: "lamps", qty: 3, cat: "other"),
      .init(name: "rug 8x10", qty: 1, cat: "other"),
    ]
    let result = AIChecks.checkF2(line: "3x lamps; 1x rug 8x10", items: items, rooms: rooms)
    guard case let .ok(rows, dropped, left) = result else { Issue.record("no rows"); return }
    #expect(rows.map(\.row) == items)
    #expect(dropped == 0 && left.isEmpty)
  }

  @Test(arguments: ["3x", "x3", "3 x"])
  func f2QuantityPrefixesStillCheckNamesAndCounts(_ prefix: String) {
    let lamp = AIChecks.LineRow(name: "lamps", qty: 3, cat: "other")
    let result = AIChecks.checkF2(line: "\(prefix) lamps; rug 8x10", items: [
      lamp, .init(name: "chairs", qty: 3, cat: "other"), .init(name: "rug", qty: 8, cat: "other"),
    ], rooms: rooms)
    guard case let .ok(rows, dropped, left) = result else { Issue.record("no rows"); return }
    #expect(rows.map(\.row) == [lamp])
    #expect(dropped == 2 && left.map(\.why) == [.name, .qty])
  }

  @Test func f2ASizeOrAnAgeReadAsTheCountIsOneThing() {
    for (line, read) in [("55 inch tv, 3 years old", 55), ("55 inch tv, 3 years old", 3), ("55\" tv", 55),
                         ("65in tv", 65), ("55 in. tv", 55), ("fifty five inch tv", 55)] {
      let qtys = f2Quantities(line, name: "tv", read: read, cat: "electronics")
      #expect(qtys == [1], "\(line) read \(read)")
    }
    let qtys = f2Quantities("3 seater sofa", name: "sofa", read: 3, cat: "furniture")
    #expect(qtys == [1], "3 seater sofa read 3")
  }

  @Test func f2AStatedCountStays() {
    for (line, name, qty) in [("2 55 inch tvs", "tvs", 2), ("3 chairs, 3 years old", "chairs", 3),
                              ("2 in the loft: boxes", "boxes", 2), ("12 in my garage: tyres", "tyres", 12),
                              ("four chairs", "chairs", 4)] {
      #expect(f2Quantities(line, name: name, read: qty, cat: "other") == [qty], "\(line)")
    }
  }

  private func f2Quantities(_ line: String, name: String, read: Int, cat: String) -> [Int] {
    let result = AIChecks.checkF2(line: line, items: [.init(name: name, qty: read, cat: cat)], rooms: rooms)
    guard case let .ok(rows, _, _) = result else { return [] }
    return rows.map(\.row.qty)
  }

  @Test func f2InventedCountOrAgeIsRejected() {
    let base = AIChecks.LineRow(name: "sofa", qty: 1, cat: "furniture")
    var big = base; big.qty = 99
    var old = base; old.ageYears = 40
    #expect(AIChecks.checkF2(line: "sofa", items: [big], rooms: rooms) == .empty(dropped: 1, left: [.init(name: "sofa", qty: 99, ageYears: nil, why: .qty)]))
    #expect(AIChecks.checkF2(line: "sofa", items: [old], rooms: rooms) == .empty(dropped: 1, left: [.init(name: "sofa", qty: 1, ageYears: 40, why: .age)]))
    if case .empty = AIChecks.checkF2(line: "sofa", items: [base], rooms: rooms) { Issue.record("plain sofa must pass") }
  }

  @Test func f2ARowLeftOutIsListedWithItsReason() {
    let items: [AIChecks.LineRow] = [
      .init(name: "kettle", qty: 1, cat: "appliances"),
      .init(name: "toaster", qty: 1, cat: "appliances"),
      .init(name: "lamp", qty: 4, cat: "furniture"),
      .init(name: " chair ", qty: 1, cat: "furniture", ageYears: 9),
    ]
    let r = AIChecks.checkF2(line: "kettle, lamp and a chair", items: items, rooms: rooms)
    guard case let .ok(rows, dropped, left) = r else { Issue.record("no rows"); return }
    #expect(rows.map(\.row.name) == ["kettle"] && dropped == 3)
    #expect(left == [.init(name: "toaster", qty: 1, ageYears: nil, why: .name), .init(name: "lamp", qty: 4, ageYears: nil, why: .qty),
                     .init(name: "chair", qty: 1, ageYears: 9, why: .age)])
  }

  @Test func f2OneInventedNameOneUnstatedNumberAndOneGoodRow() {
    let items: [AIChecks.LineRow] = [
      .init(name: "kettle", qty: 1, cat: "appliances"),
      .init(name: "gold watch", qty: 1, cat: "jewelry_watches"),
      .init(name: "lamp", qty: 7, cat: "furniture"),
    ]
    let r = AIChecks.checkF2(line: "kettle and a lamp", items: items, rooms: rooms)
    guard case let .ok(rows, dropped, left) = r else { Issue.record("no rows"); return }
    #expect(rows.count == 1 && dropped == 2 && left.map(\.why) == [.name, .qty])
  }

  @Test func f2NothingLeftOutWhenEveryRowPasses() {
    let r = AIChecks.checkF2(line: "kettle and 2 lamps", items: [.init(name: "kettle", qty: 1, cat: "appliances"), .init(name: "lamp", qty: 2, cat: "furniture")], rooms: rooms)
    #expect(r.left.isEmpty)
  }

  @Test func f2UnknownRoomBecomesNil() {
    let r = AIChecks.checkF2(line: "lamp in the attic", items: [.init(name: "lamp", qty: 1, cat: "furniture", room: "attic")], rooms: rooms)
    guard case let .ok(rows, _, _) = r else { Issue.record("no rows"); return }
    #expect(rows[0].row.room == nil && rows[0].roomId == nil)
  }

  @Test(arguments: ["55 inch tv, 3 years old", "tv by the officeroom"])
  func f2KnownRoomMustBeNamedInTheLine(_ line: String) {
    let office = AIChecks.RoomRef(id: "r3", name: "Office", kind: "office")
    let result = AIChecks.checkF2(line: line, items: [.init(name: "tv", qty: 1, cat: "electronics", room: "Office")], rooms: [office])
    guard case let .ok(rows, _, _) = result else { Issue.record("Expected a TV proposal"); return }
    #expect(rows.map(\.row.name) == ["tv"])
    #expect(rows[0].row.room == nil && rows[0].roomId == nil)
  }

  @Test func f2KeepsAnExplicitRoomWithPunctuationAndDifferentCase() {
    let office = AIChecks.RoomRef(id: "r3", name: "Home Office", kind: "office")
    let result = AIChecks.checkF2(line: "tv, HOME OFFICE.", items: [.init(name: "tv", qty: 1, cat: "electronics", room: "office")], rooms: [office])
    guard case let .ok(rows, _, _) = result else { Issue.record("Expected a TV proposal"); return }
    #expect(rows[0].row.room == "Home Office" && rows[0].roomId == "r3")
  }

  @Test func plainRowKeepsTheFullLine() {
    let long = String(repeating: "x", count: 100)
    let p = AIChecks.plainRow(" \(long) ")
    #expect(p.row.name == String(repeating: "x", count: 80) && p.row.qty == 1 && p.row.cat == "other" && p.originalWords == long)
  }

  @Test func f3NoteChecks() {
    let good = ai("f3_good")
    let gi = good["input"] as! [String: Any]
    let gt = (good["answers"] as! [[String: Any]])[0]["text"] as! String
    if case .failed(let why) = AIChecks.checkF3(gt, notes: gi["words"] as! String, itemName: gi["name"] as! String) { Issue.record("good note failed: \(why)") }
    let bad = ai("t24_note_digits")
    let bi = bad["input"] as! [String: Any]
    let bt = (bad["answers"] as! [[String: Any]])[0]["text"] as! String
    #expect(AIChecks.checkF3(bt, notes: bi["words"] as! String, itemName: bi["name"] as! String) == .failed("digits"))
    if case .failed = AIChecks.checkF3("The 55 inch tv got wet and will not turn on.", notes: "wet, no power", itemName: "55 inch tv") {
      Issue.record("digits from the item name are fine")
    }
    #expect(AIChecks.checkF3("The sofa got wet and is worth $400 less.", notes: "wet", itemName: "sofa") == .failed("currency"))
  }

  @Test func f3RefusesContradictoryDamageAndKeepsStatedDamageEligible() throws {
    let rules = try #require(AIChecks.NoteRules.load(shared: sharedURL))
    #expect(AIChecks.checkF3("The bike was not damaged.", notes: "bent frame", itemName: "Bike", rules: rules) == .failed("damage"))
    #expect(AIChecks.checkF3("The bike was damaged.", notes: "fine, no damage", itemName: "Bike", rules: rules) == .failed("damage"))
    #expect(AIChecks.checkF3("The chair was damaged by my neighbor.", notes: "my neighbor did it", itemName: "Chair", rules: rules) == .ok("The chair was damaged by my neighbor."))
  }

  @Test func f3UncertaintyAndLossChecksOnlyApplyOnDevice() throws {
    let rules = try #require(AIChecks.NoteRules.load(shared: sharedURL))
    for (words, answer) in [("idk", "The lamp is damaged."), ("wet", "The lamp is missing.")] {
      #expect(AIChecks.checkF3(answer, notes: words, itemName: "Lamp", rules: rules) == .failed("context"))
      #expect(AIChecks.checkF3(answer, notes: words, itemName: "Lamp", rules: rules, deviceContext: false) == .ok(answer))
    }
  }

  @Test func f3RecordedDeviceNotesUseTheSharedWordingRules() throws {
    struct Fixture: Decodable {
      struct Note: Decodable {
        let id: String
        let item: String?
        let words: String
        let raw: String?
        let refused: Bool?
      }
      let notes: [Note]
      let noteRules: [Note]
    }
    let fixture = try JSONDecoder().decode(Fixture.self, from: Data(contentsOf: sharedURL.appending(path: "fixtures/sweep/highwater-raw.json")))
    let rules = try #require(AIChecks.NoteRules.load(shared: sharedURL))
    for note in fixture.notes + fixture.noteRules {
      guard let raw = note.raw else { continue }
      let checked = AIChecks.checkF3(raw, notes: note.words, itemName: note.item ?? "Lamp", rules: rules)
      if note.refused == true {
        guard case .failed = checked else {
          Issue.record("\(note.id): expected the recorded rewrite to be refused")
          continue
        }
      } else {
        #expect(checked == .ok(raw), "\(note.id)")
      }
    }
  }

  @Test(arguments: ["3", "٣"])
  func f6LetterDigitsRejected(_ digits: String) throws {
    let rules = try #require(Letter.OpeningRules.load(shared: sharedURL))
    let answer = "Please help me with my claim after the flood \(digits)."
    #expect(rules.checkLetterOpening(answer, cause: "flood") == .rejected("digits"))
  }

  @Test func f7NoRepeatsAndTopUp() {
    let f = ai("t25_reminders")
    let names = (f["input"] as! [String: Any])["names"] as! [String]
    let pills = AIChecks.checkF7(answer("t25_reminders")["suggestions"] as! [String], onList: names, shown: [], builtin: reminders["bathroom"]!)
    #expect(pills[0] == AIChecks.Pill(name: "bath mat", source: "model", category: "bedding_linens"))
    #expect(pills.count >= 3)
    #expect(pills.filter { $0.name == "bath mat" }.count == 1)
    #expect(pills.dropFirst().allSatisfy { $0.source == "builtin" })
    #expect(!pills.contains { $0.name.lowercased() == "towels" })
  }

  @Test func f7DropsDigitsAndShown() {
    let pills = AIChecks.checkF7(["2 lamps", "rug", "fan", "books"], onList: [], shown: ["fans"], builtin: reminders["living_room"]!)
    #expect(pills.map(\.name) == ["rug", "books", "curtains"])
  }

  @Test func f8Ranges() {
    func entries(_ n: String) -> [AIChecks.PriceEntry] {
      (answer(n)["estimates"] as! [[String: Any]]).map { .init(n: int($0["n"])!, low: int($0["low"]), high: int($0["high"])) }
    }
    #expect(AIChecks.checkF8(sent: [1, 2], estimates: entries("f8_good"), places: 2) == .ok(ranges: [1: [9000, 18000], 2: [4000, 9000]], noPrice: []))
    #expect(AIChecks.checkF8(sent: [1, 2, 3], estimates: entries("t19_price_ids"), places: 2) == .ids)
  }

  @Test func f8BadIdsRejectTheWholeBatch() {
    func e(_ n: Int, _ low: Int = 10, _ high: Int = 20) -> AIChecks.PriceEntry { .init(n: n, low: low, high: high) }
    #expect(AIChecks.checkF8(sent: [1, 2], estimates: [e(1), e(1)], places: 2) == .ids)
    #expect(AIChecks.checkF8(sent: [1, 2], estimates: [e(1)], places: 2) == .ids)
    #expect(AIChecks.checkF8(sent: [1, 2], estimates: [e(1), e(2), e(2, 30, 40)], places: 2) == .ids)
  }

  @Test func f8WideOrBackwardRangesStayNoPrice() {
    let r = AIChecks.checkF8(sent: [1, 2, 3, 4], estimates: [.init(n: 1, low: 10, high: 101), .init(n: 2, low: 20, high: 10),
                                                              .init(n: 3, low: nil, high: nil), .init(n: 4, low: 10, high: 100)], places: 2)
    #expect(r == .ok(ranges: [4: [1000, 10000]], noPrice: [1, 2, 3]))
    #expect(AIChecks.checkF8(sent: [1], estimates: [.init(n: 1, low: 100_000, high: 200_000)], places: 3) == .ok(ranges: [:], noPrice: [1]))
  }

  @Test func mergeKeepsOlderRowAndBestPrice() {
    func row(_ id: String, _ at: String, qty: Int, photos: [String], state: PriceState, unit: Int?, low: Int? = nil, high: Int? = nil,
             origin: String, checked: Bool) -> AIChecks.MergeRow {
      AIChecks.MergeRow(id: id, createdAt: at, qty: qty, photoIds: photos, priceState: state, unitPriceMinor: unit, estLowMinor: low,
                        estHighMinor: high, priceOrigin: origin, priceChecked: checked, ageYears: nil, condition: nil, brandModel: "", damageNote: "")
    }
    let a = row("b", "2026-11-17T12:00:01.000Z", qty: 1, photos: ["p2"], state: .estimate, unit: nil, low: 20000, high: 40000, origin: "cloud_estimate", checked: false)
    let b = row("a", "2026-11-17T12:00:00.000Z", qty: 2, photos: ["p1"], state: .confirmed, unit: 30000, origin: "typed", checked: true)
    let m = AIChecks.mergeRows(a, b)
    #expect(m.keep.id == "a" && m.deleteId == "b" && m.keep.qty == 2)
    #expect(m.keep.priceState == .confirmed && m.keep.unitPriceMinor == 30000 && m.keep.priceOrigin == "typed")
    #expect(m.keep.photoIds == ["p1", "p2"])
  }
}
