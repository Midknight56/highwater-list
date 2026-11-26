import Foundation

/// The app writes the letter body and fills every slot. F6 can supply a checked opening sentence.
public enum Letter {
  public static let slots = ["LOSS_DATE", "ITEM_COUNT", "ROOM_COUNT", "TOTAL_CONFIRMED", "TOTAL_ESTIMATED", "POLICY_NUMBER", "PROOF_DUE_DATE"]

  public enum Ask: String, CaseIterable, Sendable, Codable {
    case advance
    case adjusterVisit = "adjuster_visit"
    case moreTime = "more_time"

    /// The request name used by the original letter draft format.
    public var words: String {
      switch self {
      case .advance: "an advance payment"
      case .adjusterVisit: "an adjuster visit"
      case .moreTime: "more time to complete the list"
      }
    }
  }

  public struct Part: Sendable, Equatable {
    public var text: String
    public var slot: String?
    public var missing: Bool
  }

  public struct Head: Sendable {
    public var insuredName: String
    public var address: String
    public var policyNumber: String
    public var claimNumber: String
    /// Already formatted in the locale's long date.
    public var today: String

    public init(insuredName: String = "", address: String = "", policyNumber: String = "", claimNumber: String = "", today: String) {
      self.insuredName = insuredName
      self.address = address
      self.policyNumber = policyNumber
      self.claimNumber = claimNumber
      self.today = today
    }
  }

  private static let slotRe = try! NSRegularExpression(pattern: #"\{\{([A-Z_]+)\}\}"#)
  private static let partRe = try! NSRegularExpression(pattern: #"\[(estimates|advance|adjuster_visit|more_time): ([^\]]*)\]"#)

  /// Lines wrapped inside a paragraph become one line; paragraphs stay apart.
  private static func paragraphs(_ text: String) -> [String] {
    let t = text.replacingOccurrences(of: "\r\n", with: "\n")
    let split = try! NSRegularExpression(pattern: #"\n\s*\n"#)
    let ns = t as NSString
    var out: [String] = []
    var last = 0
    for m in split.matches(in: t, range: NSRange(location: 0, length: ns.length)) {
      out.append(ns.substring(with: NSRange(location: last, length: m.range.location - last)))
      last = m.range.location + m.range.length
    }
    out.append(ns.substring(from: last))
    let wrap = try! NSRegularExpression(pattern: #"\s*\n\s*"#)
    let spaces = try! NSRegularExpression(pattern: #" {2,}"#)
    return out.map { p in
      var s = wrap.stringByReplacingMatches(in: p, range: NSRange(location: 0, length: (p as NSString).length), withTemplate: " ")
      s = spaces.stringByReplacingMatches(in: s, range: NSRange(location: 0, length: (s as NSString).length), withTemplate: " ")
      return s.trimmingCharacters(in: .whitespacesAndNewlines)
    }.filter { !$0.isEmpty }
  }

  /// The built in letter with its bracketed parts kept only when their condition holds. Slots stay as tokens.
  public static func builtinBody(_ template: String, estimates: Bool, asks: [Ask]) -> String {
    var on = Set(asks.map(\.rawValue))
    if estimates { on.insert("estimates") }
    let ns = template as NSString
    var kept = ""
    var last = 0
    for m in partRe.matches(in: template, range: NSRange(location: 0, length: ns.length)) {
      kept += ns.substring(with: NSRange(location: last, length: m.range.location - last))
      if on.contains(ns.substring(with: m.range(at: 1))) {
        // A kept part that starts a new sentence right after a full stop gets its space ("priced so far is X.A further").
        let body = ns.substring(with: m.range(at: 2))
        if let prev = kept.last, ".!?".contains(prev), let first = body.first, first.isLetter { kept += " " }
        kept += body
      }
      last = m.range.location + m.range.length
    }
    kept += ns.substring(from: last)
    return paragraphs(kept).joined(separator: "\n\n")
  }

  public struct OpeningRules: Decodable, Sendable {
    private let prefix: String
    private let maxWords: Int
    private let words: [String]
    private let causes: [String]

    public static func load(shared: URL) -> Self? {
      guard let data = try? Data(contentsOf: shared.appending(path: "rules/writing-words.json")) else { return nil }
      return try? JSONDecoder().decode(Self.self, from: data)
    }

    public func causeWord(_ cause: String) -> String {
      let word = cause.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        .replacingOccurrences(of: #"^(an?|the) "#, with: "", options: .regularExpression)
      return causes.contains(word) ? word : "loss"
    }

    public enum Check: Equatable, Sendable {
      case ok(String)
      case rejected(String)
    }

    /// Validate the raw answer before it is shown or saved.
    public func checkLetterOpening(_ answer: String, cause: String) -> Check {
      let text = answer.trimmingCharacters(in: .whitespacesAndNewlines)
      if text.unicodeScalars.contains(where: { $0.properties.numericType == .decimal }) { return .rejected("digits") }
      guard text.hasPrefix(prefix + " "),
            text.range(of: #"\A[A-Za-z]+(?: +[A-Za-z]+)*\.\z"#, options: .regularExpression) != nil else {
        return .rejected("schema")
      }
      let found = text.dropLast().lowercased().split(separator: " ").map(String.init)
      if found.count > maxWords { return .rejected("words") }
      let expected = causeWord(cause)
      guard found.contains(expected), found.allSatisfy({ $0 == expected || words.contains($0) }) else {
        return .rejected("schema")
      }
      return .ok(text)
    }
  }

  /// Parts of the filled text, so a screen can underline the app's numbers. A missing value stays a slot part.
  public static func fillParts(_ body: String, values: [String: String]) -> [Part] {
    let ns = body as NSString
    var out: [Part] = []
    var last = 0
    for m in slotRe.matches(in: body, range: NSRange(location: 0, length: ns.length)) {
      if m.range.location > last { out.append(Part(text: ns.substring(with: NSRange(location: last, length: m.range.location - last)), slot: nil, missing: false)) }
      let slot = ns.substring(with: m.range(at: 1))
      if let v = values[slot], !v.isEmpty {
        out.append(Part(text: v, slot: slot, missing: false))
      } else {
        out.append(Part(text: slot == "POLICY_NUMBER" ? "[policy number]" : "", slot: slot, missing: true))
      }
      last = m.range.location + m.range.length
    }
    if last < ns.length { out.append(Part(text: ns.substring(from: last), slot: nil, missing: false)) }
    return out
  }

  public static func fillSlots(_ body: String, values: [String: String]) -> String {
    fillParts(body, values: values).map(\.text).joined()
  }

  /// Head block, greeting, body and close. Empty lines are left out.
  public static func compose(_ head: Head, filledBody: String) -> String {
    var lines = [head.insuredName]
    lines += head.address.components(separatedBy: .newlines)
    if !head.policyNumber.isEmpty { lines.append(LogicWords.t("pdf.policy_number", ["v": head.policyNumber])) }
    if !head.claimNumber.isEmpty { lines.append(LogicWords.t("pdf.claim_number", ["v": head.claimNumber])) }
    lines.append(head.today)
    let block = lines.filter { !$0.trimmingCharacters(in: .whitespaces).isEmpty }.joined(separator: "\n")
    let close = [LogicWords.t("letter.close"), head.insuredName].filter { !$0.isEmpty }.joined(separator: "\n")
    return [block, LogicWords.t("letter.greeting"), filledBody, close].joined(separator: "\n\n")
  }

  /// The earliest proof of loss due date among in use deadline cards, or the fixed words.
  public static func proofDueText(_ dues: [String], format: (String) -> String) -> String {
    dues.sorted().first.map(format) ?? LogicWords.t("letter.date_fallback")
  }
}
