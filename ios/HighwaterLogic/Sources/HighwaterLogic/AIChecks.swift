import Foundation

/// The plain code checks on model answers, run after the schema guard. Same rules on every platform.
public enum AIChecks {
  private static func words(_ s: String) -> [String] { Names.normal(s).split(separator: " ").map(String.init) }

  // MARK: F1 photo rows

  public struct PhotoRow: Sendable, Equatable {
    public var name: String
    public var qty: Int
    public var cat: String

    public init(name: String, qty: Int, cat: String) {
      self.name = name
      self.qty = qty
      self.cat = cat
    }
  }

  public static func checkF1(_ items: [PhotoRow], stop: [String], max: Int) -> [PhotoRow] {
    let stopSet = Set(stop)
    var order: [String] = []
    var merged: [String: PhotoRow] = [:]
    for r in items {
      let name = r.name.trimmingCharacters(in: .whitespacesAndNewlines)
      if name.isEmpty || stopSet.contains(name.lowercased()) { continue }
      let key = Names.normal(name)
      if var prev = merged[key] {
        prev.qty = Swift.min(99, prev.qty + r.qty)
        merged[key] = prev
      } else {
        merged[key] = PhotoRow(name: name, qty: r.qty, cat: r.cat)
        order.append(key)
      }
    }
    return Array(order.compactMap { merged[$0] }.prefix(max))
  }

  // MARK: F2 typed line rows

  public struct LineRow: Codable, Sendable, Equatable {
    public var name: String
    public var qty: Int
    public var cat: String
    public var ageYears: Int?
    public var room: String?

    public init(name: String, qty: Int, cat: String, ageYears: Int? = nil, room: String? = nil) {
      self.name = name
      self.qty = qty
      self.cat = cat
      self.ageYears = ageYears
      self.room = room
    }

    enum CodingKeys: String, CodingKey {
      case name, qty, cat
      case ageYears = "age_years"
      case room
    }
  }

  public struct RoomRef: Sendable {
    public var id: String
    public var name: String
    public var kind: String

    public init(id: String, name: String, kind: String) {
      self.id = id
      self.name = name
      self.kind = kind
    }
  }

  public struct CheckedLine: Sendable, Equatable {
    public var row: LineRow
    public var roomId: String?
  }

  /// A row the checks left out, kept so the person is shown it and why (a valid row is never dropped unseen).
  public struct LeftRow: Sendable, Equatable {
    public enum Why: String, Sendable, Equatable { case name, qty, age, measurement }
    public var name: String
    public var qty: Int
    public var ageYears: Int?
    public var why: Why

    public init(name: String, qty: Int, ageYears: Int? = nil, why: Why) {
      self.name = name
      self.qty = qty
      self.ageYears = ageYears
      self.why = why
    }
  }

  public enum F2Result: Sendable, Equatable {
    case ok(rows: [CheckedLine], dropped: Int, left: [LeftRow])
    case empty(dropped: Int, left: [LeftRow])

    public var left: [LeftRow] {
      switch self {
      case let .ok(_, _, left), let .empty(_, left): left
      }
    }
  }

  /// R14: a native answer may leave out nullable fields. They become null; a missing name still fails the schema.
  public static func normalizeLine(_ o: [String: Any]) -> [String: Any] {
    var r = o
    if r["age_years"] == nil { r["age_years"] = NSNull() }
    if r["room"] == nil { r["room"] = NSNull() }
    return r
  }

  private struct LineRule: Decodable {
    let pattern: String
  }

  public static func measurementPattern(shared: URL) -> NSRegularExpression? {
    linePattern(shared: shared, file: "line-measurements.json")
  }

  public static func emptyNamePattern(shared: URL) -> NSRegularExpression? {
    linePattern(shared: shared, file: "line-empty-names.json")
  }

  private static func linePattern(shared: URL, file: String) -> NSRegularExpression? {
    guard let data = try? Data(contentsOf: shared.appending(path: "rules/\(file)")),
          let rule = try? JSONDecoder().decode(LineRule.self, from: data) else { return nil }
    return try? NSRegularExpression(pattern: "\\A(?:\(rule.pattern))\\z", options: .caseInsensitive)
  }

  public struct DeviceLineRules: Sendable {
    private struct Patterns: Decodable {
      let line: String
      let name: String
      let counts: [String: [String]]
    }

    private let line: NSRegularExpression
    private let name: NSRegularExpression
    private let countPattern: NSRegularExpression
    private let countValues: [String: Int]
    private static let unreadCount = "tree"
    private static let countContainer = #"^(?:bags?|box(?:es)?|cases?|cartons?|crates?|packs?|pallets?)[ \t]+of[ \t]+"#

    public static func load(shared: URL) -> DeviceLineRules? {
      guard let data = try? Data(contentsOf: shared.appending(path: "rules/line-device-no-loss.json")),
            let rules = try? JSONDecoder().decode(Patterns.self, from: data),
            let line = try? NSRegularExpression(pattern: "\\A(?:\(rules.line))\\z", options: .caseInsensitive),
            let name = try? NSRegularExpression(pattern: "\\A(?:\(rules.name))\\z", options: .caseInsensitive)
      else { return nil }
      var countValues: [String: Int] = [:]
      for (value, phrases) in rules.counts {
        guard let qty = Int(value) else { return nil }
        for phrase in phrases { countValues[phrase] = qty }
      }
      let counts = ([unreadCount] + countValues.keys).sorted { $0.count > $1.count }
        .map { $0.replacingOccurrences(of: " ", with: #"[ \t-]+"#) }.joined(separator: "|")
      let pattern = #"(?<![\p{L}\p{M}\p{N}_])("# + counts + #")(?=[ \t]+([\p{L}\p{M}\p{N} \t'’-]+))"#
      guard let countPattern = try? NSRegularExpression(pattern: pattern, options: .caseInsensitive) else { return nil }
      return DeviceLineRules(line: line, name: name, countPattern: countPattern, countValues: countValues)
    }

    public func reportsNoLoss(_ text: String) -> Bool { AIChecks.matches(line, text) }
    public func isLossWord(_ text: String) -> Bool { AIChecks.matches(name, text) }

    func countPrefixes(in line: String) -> [(qty: Int?, following: String)] {
      let text = line.precomposedStringWithCanonicalMapping
      let matches = countPattern.matches(in: text, range: NSRange(text.startIndex..., in: text))
      return matches.flatMap { match -> [(qty: Int?, following: String)] in
        guard let count = Range(match.range(at: 1), in: text),
              let following = Range(match.range(at: 2), in: text) else { return [] }
        let key = text[count].lowercased().replacingOccurrences(of: #"[ \t-]+"#, with: " ", options: .regularExpression)
        let words = String(text[following])
        let prefix = Names.normal(words) + " "
        if let qty = countValues[key] { return [(qty, prefix)] }
        guard key == Self.unreadCount else { return [] }
        // An unread count can refer to a container or to the items it holds.
        let contents = words.replacingOccurrences(of: Self.countContainer, with: "", options: [.caseInsensitive, .regularExpression])
        if contents == words { return [(nil, prefix)] }
        return [(nil, prefix), (nil, Names.normal(contents) + " ")]
      }
    }

    public func hasConflictingCount(line: String, name: String, qty: Int) -> Bool {
      let prefix = Names.normal(name) + " "
      return countPrefixes(in: line).contains { $0.qty != qty && $0.following.hasPrefix(prefix) }
    }
  }

  private static func matches(_ pattern: NSRegularExpression, _ text: String) -> Bool {
    let value = text.trimmingCharacters(in: .whitespacesAndNewlines)
    return pattern.firstMatch(in: value, range: NSRange(value.startIndex..., in: value)) != nil
  }

  public struct DevicePageFields: Sendable {
    private struct Patterns: Decodable {
      let cover: String
    }

    private let cover: NSRegularExpression

    public static func load(shared: URL) -> DevicePageFields? {
      guard let data = try? Data(contentsOf: shared.appending(path: "rules/page-device-fields.json")),
            let rules = try? JSONDecoder().decode(Patterns.self, from: data),
            let cover = try? NSRegularExpression(pattern: "\\A(?:\(rules.cover))+\\z", options: .caseInsensitive)
      else { return nil }
      return DevicePageFields(cover: cover)
    }

    public func insuredName(_ text: String) -> String {
      let value = text.trimmingCharacters(in: .whitespacesAndNewlines)
      return AIChecks.matches(cover, value) ? "" : value
    }
  }

  /// Match a size to the item named after it in the typed line, regardless of the order the model used.
  public static func joinMeasurements(line: String, rows: [CheckedLine], left: inout [LeftRow],
                                      matching pattern: NSRegularExpression) -> [CheckedLine] {
    var sizes: [LineRow] = []
    var items: [CheckedLine] = []
    for row in rows {
      let name = row.row.name
      if pattern.firstMatch(in: name, range: NSRange(name.startIndex..., in: name)) != nil {
        sizes.append(row.row)
      } else {
        items.append(row)
      }
    }
    guard !sizes.isEmpty, !items.isEmpty else { return rows }

    let separators = CharacterSet(charactersIn: ",;\r\n")
    let segments = line.components(separatedBy: separators).map(boundedName)
    let names = items.map { boundedName($0.row.name) }
    for size in sizes {
      let key = boundedName(size.name)
      let matches = items.indices.filter { i in
        var following = names[i]
        if let range = following.range(of: key) { following.replaceSubrange(range, with: " ") }
        following = following.trimmingCharacters(in: .whitespaces)
        let fits = names[i].contains(key) || size.name.utf16.count + 1 + items[i].row.name.utf16.count <= 80
        return fits && segments.contains { $0.contains(key + following + " ") }
      }
      guard matches.count == 1, let index = matches.first else {
        left.append(LeftRow(name: size.name, qty: size.qty, ageYears: size.ageYears, why: .measurement))
        continue
      }
      if !boundedName(items[index].row.name).contains(key) {
        items[index].row.name = size.name + " " + items[index].row.name
      }
    }
    return items
  }

  private static func boundedName(_ name: String) -> String {
    " " + Names.normal(name.replacingOccurrences(of: "×", with: " x ")) + " "
  }

  private static let lineNonItemWords: Set<Substring> = [
    "was", "is", "are", "were", "in", "on", "at", "the", "a", "an", "my", "of",
    "damaged", "broken", "ruined", "wet", "flooded", "nothing", "none", "no", "not", "and",
    "garage", "basement", "kitchen", "bedroom", "bathroom", "attic", "yard", "porch", "hall", "room",
  ]
  private static let lineNegations: Set<Substring> = ["nothing", "no", "none", "not", "never"]

  private static func lineTokens(_ text: String) -> [Substring] {
    text.lowercased().split { !$0.isLetter && !$0.isNumber }
  }

  private static func lineNamesRoom(_ label: String, in line: [Substring]) -> Bool {
    let name = lineTokens(label)
    return !name.isEmpty && line.indices.contains { line[$0...].starts(with: name) }
  }

  private static func isNonItemLineName(_ name: String) -> Bool {
    let tokens = lineTokens(name)
    return !tokens.isEmpty && tokens.enumerated().allSatisfy { index, word in
      lineNonItemWords.contains(word)
        || (word == "living" && tokens.dropFirst(index + 1).first == "room")
    }
  }

  public static func checkF2(line: String, items: [LineRow], rooms: [RoomRef],
                             measurement: NSRegularExpression? = nil, emptyName: NSRegularExpression? = nil,
                             deviceRules: DeviceLineRules? = nil) -> F2Result {
    if deviceRules?.reportsNoLoss(line) == true { return .ok(rows: [], dropped: 0, left: []) }
    let lineWords = Set(words(line))
    let tokens = lineTokens(line)
    // Separate the count marker from digits before checking numbers. A dimension like 8x10 stays intact.
    let countLine = line.replacingOccurrences(
      of: #"(?<![\p{L}\p{N}_])(?:([0-9]+)[ \t]*x|x([0-9]+))(?=[ \t]+\p{L})"#,
      with: "$1$2 x", options: [.regularExpression, .caseInsensitive])
    let stated = Set(QuoteCheck.numbersIn(countLine))
    let sizes = QuoteCheck.sizeOrAgeOnly(countLine)
    let counts = deviceRules?.countPrefixes(in: line) ?? []
    var rows: [CheckedLine] = []
    var left: [LeftRow] = []
    var nonItems = 0
    var emptyNames = 0
    var lossWords = 0
    var needsQtyReview = false
    for var r in items {
      r.name = r.name.trimmingCharacters(in: .whitespacesAndNewlines)
      if deviceRules?.isLossWord(r.name) == true {
        lossWords += 1
        continue
      }
      let isEmptyName = emptyName.map { matches($0, r.name) } ?? false
      if isEmptyName { emptyNames += 1 }
      if isEmptyName || isNonItemLineName(r.name) {
        nonItems += 1
        continue
      }
      if sizes.contains(r.qty) { r.qty = 1 }
      let content = words(r.name)
      let invented = content.isEmpty || content.contains { !lineWords.contains($0) }
      let prefix = content.joined(separator: " ") + " "
      let countConflict = !invented && counts.contains { $0.qty != r.qty && $0.following.hasPrefix(prefix) }
      let badQty = countConflict || (r.qty != 1 && !stated.contains(r.qty))
      if countConflict { needsQtyReview = true }
      let badAge = r.ageYears.map { !stated.contains($0) } ?? false
      if invented || badQty || badAge {
        left.append(LeftRow(name: r.name, qty: r.qty, ageYears: r.ageYears,
                            why: invented ? .name : (badQty ? .qty : .age)))
        continue
      }
      let want = r.room?.trimmingCharacters(in: .whitespaces).lowercased()
      let room = want.flatMap { w in
        let wantedKind = w.replacingOccurrences(of: "_", with: " ")
        return rooms.first { room in
          let kind = room.kind.replacingOccurrences(of: "_", with: " ")
          return (room.name.lowercased() == w || kind == wantedKind)
            && (lineNamesRoom(room.name, in: tokens) || lineNamesRoom(kind, in: tokens))
        }
      }
      r.room = room?.name
      rows.append(CheckedLine(row: r, roomId: room?.id))
    }
    if let measurement { rows = joinMeasurements(line: line, rows: rows, left: &left, matching: measurement) }
    if rows.isEmpty && !needsQtyReview {
      if lossWords > 0, lossWords + emptyNames == items.count { return .ok(rows: [], dropped: 0, left: []) }
      if nonItems > 0, lossWords + nonItems == items.count, tokens.contains(where: lineNegations.contains) {
        return .ok(rows: [], dropped: 0, left: [])
      }
      return .empty(dropped: left.count, left: left)
    }
    return .ok(rows: rows, dropped: left.count, left: left)
  }

  public struct PlainRow: Sendable, Equatable {
    public var row: LineRow
    public var originalWords: String
  }

  /// S6 with no model and no cloud: the line becomes one row by plain code.
  public static func plainRow(_ line: String) -> PlainRow {
    let t = line.trimmingCharacters(in: .whitespacesAndNewlines)
    return PlainRow(row: LineRow(name: String(t.prefix(80)), qty: 1, cat: "other"), originalWords: t)
  }

  // MARK: F4 rule cards

  /// A rule card as the model sent it, before the quote check.
  public struct RawCard: Sendable, Equatable {
    public var kind: String
    public var title: String
    public var quote: String
    public var amountText: String?
    public var timingText: String?

    public init(kind: String, title: String, quote: String, amountText: String? = nil, timingText: String? = nil) {
      self.kind = kind
      self.title = title
      self.quote = quote
      self.amountText = amountText
      self.timingText = timingText
    }
  }

  /// A rule the quote check left out, kept so the person is shown it and why.
  public struct LeftCard: Sendable, Equatable {
    public enum Why: String, Sendable, Equatable { case quote, amount, timing }
    public var kind: String
    public var title: String
    public var quote: String
    public var why: Why

    public init(kind: String, title: String, quote: String, why: Why) {
      self.kind = kind
      self.title = title
      self.quote = quote
      self.why = why
    }
  }

  public struct KeptCard: Sendable, Equatable {
    /// Position in the answer's cards.
    public var index: Int
    public var page: Int
    public var endPage: Int

    public init(index: Int, page: Int, endPage: Int) {
      self.index = index
      self.page = page
      self.endPage = endPage
    }
  }

  public struct CardsResult: Sendable, Equatable {
    public var kept: [KeptCard]
    public var left: [LeftCard]
    public var dropped: Int { left.count }

    public init(kept: [KeptCard], left: [LeftCard]) {
      self.kept = kept
      self.left = left
    }
  }

  /// The quote check (spec 6g) on every card. Same order as the web: quote first, then amount, then timing.
  public static func checkCards(_ cards: [RawCard], pages: [SentPage]) -> CardsResult {
    var kept: [KeptCard] = []
    var left: [LeftCard] = []
    for (i, c) in cards.enumerated() {
      let why: LeftCard.Why?
      var found: (page: Int, endPage: Int)?
      if case let .found(page, endPage, _) = QuoteCheck.findQuote(pages, c.quote) { found = (page, endPage) }
      if found == nil { why = .quote }
      else if let a = c.amountText, !a.isEmpty, !QuoteCheck.amountInQuote(a, c.quote) { why = .amount }
      else if let t = c.timingText, !t.isEmpty, !QuoteCheck.norm(c.quote).contains(QuoteCheck.norm(t)) { why = .timing }
      else { why = nil }
      if let why {
        left.append(LeftCard(kind: c.kind, title: String(c.title.prefix(80)), quote: c.quote, why: why))
      } else if let found {
        kept.append(KeptCard(index: i, page: found.page, endPage: found.endPage))
      }
    }
    return CardsResult(kept: kept, left: left)
  }

  // MARK: F3 damage note

  public enum NoteCheck: Sendable, Equatable {
    case ok(String)
    case failed(String)
  }

  private static func digitRuns(_ s: String) -> [String] {
    var runs: [String] = []
    var cur = ""
    for ch in s {
      if ch.isASCIIDigit { cur.append(ch) } else if !cur.isEmpty { runs.append(cur); cur = "" }
    }
    if !cur.isEmpty { runs.append(cur) }
    return runs
  }

  public struct NoteRules: Sendable {
    private struct Context: Decodable {
      let uncertainNote: String
      let negatedLoss: String
      let lossClaims: [String]
      let missingInformation: [String]
      let joins: Set<String>
      let skip: Set<String>
    }

    private let noDamage: NSRegularExpression
    private let missingInformation: NSRegularExpression
    private let uncertainNote: NSRegularExpression
    private let lossClaims: [NSRegularExpression]
    private let context: Context
    private static let word = try! NSRegularExpression(pattern: #"[\p{L}\p{M}\p{N}]+(?:['’][\p{L}\p{M}\p{N}]+)*"#)

    public static func load(shared: URL) -> NoteRules? {
      let decoder = JSONDecoder()
      guard let damageData = try? Data(contentsOf: shared.appending(path: "rules/note-no-damage.json")),
            let damage = try? decoder.decode(LineRule.self, from: damageData),
            let noDamage = try? NSRegularExpression(pattern: damage.pattern, options: .caseInsensitive),
            let contextData = try? Data(contentsOf: shared.appending(path: "rules/note-device-context.json")),
            let context = try? decoder.decode(Context.self, from: contextData),
            let uncertain = try? NSRegularExpression(pattern: context.uncertainNote, options: .caseInsensitive),
            let missing = try? NSRegularExpression(pattern: context.missingInformation.joined(separator: "|"), options: .caseInsensitive)
      else { return nil }
      guard let claims = try? context.lossClaims.map({ claim in
        try NSRegularExpression(pattern: "(\(context.negatedLoss))?(?:\(claim))", options: .caseInsensitive)
      }) else { return nil }
      return NoteRules(noDamage: noDamage, missingInformation: missing, uncertainNote: uncertain,
                       lossClaims: claims, context: context)
    }

    public func keepOriginal(_ text: String) -> Bool {
      noDamage.firstMatch(in: text, range: NSRange(text.startIndex..., in: text)) != nil
    }

    fileprivate func supportsContext(in answer: String, notes: String) -> Bool {
      let trimmed = notes.trimmingCharacters(in: .whitespacesAndNewlines)
      guard uncertainNote.firstMatch(in: trimmed, range: NSRange(trimmed.startIndex..., in: trimmed)) == nil,
            missingInformation.firstMatch(in: answer, range: NSRange(answer.startIndex..., in: answer)) == nil,
            !lossClaims.contains(where: { statesLoss(in: answer, claim: $0) && !statesLoss(in: notes, claim: $0) })
      else { return false }
      let stated = Set(joinPairs(in: notes).compactMap { $0 })
      return joinPairs(in: answer).allSatisfy { $0.map(stated.contains) ?? false }
    }

    private func statesLoss(in text: String, claim: NSRegularExpression) -> Bool {
      claim.matches(in: text, range: NSRange(text.startIndex..., in: text)).contains { $0.range(at: 1).location == NSNotFound }
    }

    private func joinPairs(in text: String) -> [String?] {
      let lower = text.lowercased()
      let tokens = Self.word.matches(in: lower, range: NSRange(lower.startIndex..., in: lower))
        .compactMap { Range($0.range, in: lower).map { String(lower[$0]) } }
        .filter { !context.skip.contains($0) }
      return tokens.indices.filter { context.joins.contains(tokens[$0]) }.map { index in
        guard index + 1 < tokens.count else { return nil }
        return tokens[index] + " " + tokens[index + 1]
      }
    }
  }

  private static let noteCurrency = try! NSRegularExpression(
    pattern: #"[$€£¥₹¢][ \t]*[0-9]+(?:[.,][0-9]+)*|(?<![0-9])[0-9]+(?:[.,][0-9]+)*[ \t]*[$€£¥₹¢](?![ \t]*[0-9])|[$€£¥₹¢]"#)

  private static func noteAmounts(_ text: String) -> [String] {
    noteCurrency.matches(in: text, range: NSRange(text.startIndex..., in: text)).compactMap { match in
      Range(match.range, in: text).map { text[$0].filter { $0 != " " && $0 != "\t" } }
    }
  }

  public static func checkF3Candidate(_ answer: String, notes: String, itemName: String,
                                      rules: NoteRules? = nil) -> NoteCheck {
    var t = answer.trimmingCharacters(in: .whitespacesAndNewlines)
    let lead = CharacterSet(charactersIn: "\"'“‘")
    let trail = CharacterSet(charactersIn: "\"'”’")
    while let f = t.unicodeScalars.first, lead.contains(f) { t.unicodeScalars.removeFirst() }
    while let l = t.unicodeScalars.last, trail.contains(l) { t.unicodeScalars.removeLast() }
    t = t.trimmingCharacters(in: .whitespacesAndNewlines)
    if t.contains("\r") || t.contains("\n") { return .failed("lines") }
    if t.count < 10 || t.count > 200 { return .failed("length") }
    if t.split(whereSeparator: \.isWhitespace).count > 25 { return .failed("words") }
    let statedAmounts = Set(noteAmounts(notes))
    for amount in noteAmounts(t) where !amount.contains(where: \.isASCIIDigit) || !statedAmounts.contains(amount) {
      return .failed("currency")
    }
    if t.lowercased().contains("http") { return .failed("forbidden") }
    if rules?.keepOriginal(notes) == true || rules?.keepOriginal(t) == true { return .failed("damage") }
    let allowed = Set(digitRuns(notes + " " + itemName))
    for run in digitRuns(t) where !allowed.contains(run) { return .failed("digits") }
    return .ok(t)
  }

  public static func checkF3(_ answer: String, notes: String, itemName: String,
                             rules: NoteRules? = nil, deviceContext: Bool = true) -> NoteCheck {
    let candidate = checkF3Candidate(answer, notes: notes, itemName: itemName, rules: rules)
    guard case let .ok(t) = candidate else { return candidate }
    let answerDigits = Set(digitRuns(t))
    let missingDigits = digitRuns(notes).filter { !answerDigits.contains($0) }
    if !missingDigits.isEmpty {
      let words = t.replacingOccurrences(of: #"[0-9]+"#, with: "x", options: .regularExpression)
      let spelledNumbers = Set(QuoteCheck.numbersIn(words))
      for run in missingDigits {
        guard run.count <= 3, let number = Int(run), spelledNumbers.contains(number) else {
          return .failed("digits")
        }
      }
    }
    if deviceContext, rules?.supportsContext(in: t, notes: notes) == false { return .failed("context") }
    return .ok(t)
  }

  // MARK: F7 room reminders

  public struct Pill: Sendable, Equatable, Hashable {
    public var name: String
    public var source: String
    public var category: String

    public init(name: String, source: String, category: String) {
      self.name = name
      self.source = source
      self.category = category
    }
  }

  public struct BuiltinReminder: Codable, Sendable, Equatable {
    public var name: String
    public var category: String
  }

  public static func checkF7(_ suggestions: [String], onList: [String], shown: [String], builtin: [BuiltinReminder], max: Int = 8) -> [Pill] {
    var taken = Set((onList + shown).map(Names.normal))
    let catOf = Dictionary(builtin.map { (Names.normal($0.name), $0.category) }, uniquingKeysWith: { a, _ in a })
    var out: [Pill] = []
    for s in suggestions {
      let k = Names.normal(s)
      if k.isEmpty || taken.contains(k) || s.contains(where: { $0.isASCIIDigit || "$€£¥₹¢".contains($0) }) { continue }
      taken.insert(k)
      out.append(Pill(name: s.trimmingCharacters(in: .whitespacesAndNewlines), source: "model", category: catOf[k] ?? "other"))
    }
    if out.count < 3 {
      for b in builtin {
        if out.count >= 3 { break }
        let k = Names.normal(b.name)
        if taken.contains(k) { continue }
        taken.insert(k)
        out.append(Pill(name: b.name, source: "builtin", category: b.category))
      }
    }
    return Array(out.prefix(max))
  }

  /// No model and no cloud: the built in list only.
  public static func builtinPills(onList: [String], shown: [String], builtin: [BuiltinReminder], max: Int = 8) -> [Pill] {
    let taken = Set((onList + shown).map(Names.normal))
    return Array(builtin.filter { !taken.contains(Names.normal($0.name)) }.prefix(max))
      .map { Pill(name: $0.name, source: "builtin", category: $0.category) }
  }

  // MARK: F8 prices

  public struct PriceEntry: Sendable, Equatable {
    public var n: Int
    public var low: Int?
    public var high: Int?

    public init(n: Int, low: Int?, high: Int?) {
      self.n = n
      self.low = low
      self.high = high
    }
  }

  public enum F8Result: Sendable, Equatable {
    /// `ranges[n]` is `[low, high]` in minor units.
    case ok(ranges: [Int: [Int]], noPrice: [Int])
    case ids
  }

  public static func checkF8(sent: [Int], estimates: [PriceEntry], places: Int) -> F8Result {
    let seen = estimates.map(\.n)
    if Set(seen).count != seen.count || seen.count != sent.count || seen.contains(where: { !sent.contains($0) }) { return .ids }
    var ranges: [Int: [Int]] = [:]
    var noPrice: [Int] = []
    for e in estimates {
      var low: Int?
      var high: Int?
      if let l = e.low, let h = e.high, l <= h, h <= 10 * l {
        low = Money.majorToMinor(l, places: places)
        high = Money.majorToMinor(h, places: places)
      }
      if let lo = low, let hi = high, hi <= Money.unitMax { ranges[e.n] = [lo, hi] } else { noPrice.append(e.n) }
    }
    return .ok(ranges: ranges, noPrice: noPrice)
  }

  // MARK: 6f merge

  public struct MergeRow: Sendable, Equatable {
    public var id: String
    public var createdAt: String
    public var qty: Int
    public var photoIds: [String]
    public var priceState: PriceState
    public var unitPriceMinor: Int?
    public var estLowMinor: Int?
    public var estHighMinor: Int?
    public var priceOrigin: String
    public var priceChecked: Bool
    public var ageYears: Int?
    public var condition: String?
    public var brandModel: String
    public var damageNote: String

    public init(id: String, createdAt: String, qty: Int, photoIds: [String], priceState: PriceState, unitPriceMinor: Int?,
                estLowMinor: Int?, estHighMinor: Int?, priceOrigin: String, priceChecked: Bool, ageYears: Int?, condition: String?,
                brandModel: String, damageNote: String) {
      self.id = id
      self.createdAt = createdAt
      self.qty = qty
      self.photoIds = photoIds
      self.priceState = priceState
      self.unitPriceMinor = unitPriceMinor
      self.estLowMinor = estLowMinor
      self.estHighMinor = estHighMinor
      self.priceOrigin = priceOrigin
      self.priceChecked = priceChecked
      self.ageYears = ageYears
      self.condition = condition
      self.brandModel = brandModel
      self.damageNote = damageNote
    }
  }

  private static func rank(_ s: PriceState) -> Int {
    switch s {
    case .confirmed: 2
    case .estimate: 1
    case .none: 0
    }
  }

  /// "Same item": the older row stays with the merged values; the newer row's id is deleted.
  public static func mergeRows(_ a: MergeRow, _ b: MergeRow) -> (keep: MergeRow, deleteId: String) {
    let aOlder = a.createdAt < b.createdAt || (a.createdAt == b.createdAt && a.id <= b.id)
    let (older, newer) = aOlder ? (a, b) : (b, a)
    let price = rank(newer.priceState) > rank(older.priceState) ? newer : older
    var seen = Set<String>()
    let photos = (older.photoIds + newer.photoIds).filter { seen.insert($0).inserted }
    var keep = older
    keep.qty = Swift.max(older.qty, newer.qty)
    keep.photoIds = Array(photos.prefix(12))
    keep.priceState = price.priceState
    keep.unitPriceMinor = price.unitPriceMinor
    keep.estLowMinor = price.estLowMinor
    keep.estHighMinor = price.estHighMinor
    keep.priceOrigin = price.priceOrigin
    keep.priceChecked = price.priceChecked
    keep.ageYears = older.ageYears ?? newer.ageYears
    keep.condition = older.condition ?? newer.condition
    keep.brandModel = older.brandModel.isEmpty ? newer.brandModel : older.brandModel
    keep.damageNote = newer.damageNote.count > older.damageNote.count ? newer.damageNote : older.damageNote
    return (keep, newer.id)
  }
}
