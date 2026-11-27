import Foundation
import HighwaterLogic
import HybridKit

/// Checks recorded policy-page answers against the shared rules. The personal page on iPhone is entered by hand.
struct PageAnswerChecks {
  private struct MoneyLabels: Decodable {
    let line: String
    let contents: String
    let deductible: String
  }

  private let moneyLine: NSRegularExpression
  private let contents: NSRegularExpression
  private let deductible: NSRegularExpression
  private let deviceFields: AIChecks.DevicePageFields
  private static let fieldAmount = try! NSRegularExpression(
    pattern: #"(?:[$€£][ \t\u00a0\u202f]*)?(?:[0-9]{1,3}(?:[ \u00a0\u202f][0-9]{3})+\b|[0-9]+)(?:[.,][0-9]+)*(?:[ \t\u00a0\u202f]*[$€£])?"#)
  private static let otherContents = try! NSRegularExpression(
    pattern: #"\b(?:dwelling|building|coverage a|premium|deductible|deducible|franchise)\b"#, options: .caseInsensitive)
  private static let otherDeductible = try! NSRegularExpression(
    pattern: #"\b(?:wind|hail|hurricane|earthquake|flood|water damage|all (?:other )?perils|premium|contents|contenido|contenu|personal property)\b"#,
    options: .caseInsensitive)

  init(shared: URL) throws {
    let rules = shared.appending(path: "rules")
    let decoder = JSONDecoder()
    let labels = try decoder.decode(MoneyLabels.self, from: Data(contentsOf: rules.appending(path: "page-money-labels.json")))
    guard let deviceFields = AIChecks.DevicePageFields.load(shared: shared) else {
      throw CocoaError(.fileReadCorruptFile)
    }
    self.deviceFields = deviceFields
    func pattern(_ body: String) throws -> NSRegularExpression {
      try NSRegularExpression(pattern: "\\A(?:\(body))\\z", options: .caseInsensitive)
    }
    moneyLine = try pattern(labels.line)
    contents = try pattern(labels.contents)
    deductible = try pattern(labels.deductible)
  }

  func check(_ answer: JSONValue, source: AnswerSource, places: Int) -> JSONValue {
    func field(_ key: String) -> String {
      plainAnswer(answer[key]?.stringValue ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        .replacingOccurrences(of: "^•\\s*", with: "", options: .regularExpression)
    }

    let name = field("insured_name")
    let start = field("period_start")
    let end = field("period_end")
    let hasPeriod = start < end && DueDates.isRealDate(start) && DueDates.isRealDate(end)
    let fields: [(String, JSONValue)] = [
      ("insured_name", .string(source == .onDevice ? deviceFields.insuredName(name) : name)),
      ("address", .string(field("address"))),
      ("policy_number", .string(field("policy_number"))),
      ("contents_limit_minor", amount(field("contents_limit_text"), labeled: contents,
                                     excluding: Self.otherContents, source: source, places: places)),
      ("deductible_minor", amount(field("deductible_text"), labeled: deductible,
                                 excluding: Self.otherDeductible, source: source, places: places)),
      ("period_start", hasPeriod ? .string(start) : .null),
      ("period_end", hasPeriod ? .string(end) : .null),
    ]
    let marks = fields.compactMap { key, value in
      value == .null || value == .string("") ? nil : JSONValue.string(key)
    }
    return .object(["form": .object(Dictionary(uniqueKeysWithValues: fields)), "marks": .array(marks)])
  }

  private func amount(_ text: String, labeled label: NSRegularExpression, excluding otherLabel: NSRegularExpression,
                      source: AnswerSource, places: Int) -> JSONValue {
    let printed = labeledAmount(text, label: label)
      ?? (source == .onDevice ? singleDeviceAmount(text, excluding: otherLabel) : nil)
    guard let printed, case let .success(minor) = Money.parse(printed, places: places, max: 9_007_199_254_740_991)
    else { return .null }
    return .number(Double(minor))
  }

  private func labeledAmount(_ text: String, label: NSRegularExpression) -> String? {
    guard let match = moneyLine.firstMatch(in: text, range: NSRange(text.startIndex..., in: text)),
          let labelRange = Range(match.range(at: 1), in: text),
          let amountRange = Range(match.range(at: 2), in: text) else { return nil }
    let words = text[labelRange].replacingOccurrences(of: "[^A-Za-z]+", with: " ", options: .regularExpression)
      .trimmingCharacters(in: .whitespacesAndNewlines)
    guard label.firstMatch(in: words, range: NSRange(words.startIndex..., in: words)) != nil else { return nil }
    return String(text[amountRange])
  }

  private func singleDeviceAmount(_ text: String, excluding otherLabel: NSRegularExpression) -> String? {
    let range = NSRange(text.startIndex..., in: text)
    guard !text.contains("%"), otherLabel.firstMatch(in: text, range: range) == nil else { return nil }
    let amounts = Self.fieldAmount.matches(in: text, range: range)
    guard amounts.count == 1, let amountRange = Range(amounts[0].range, in: text) else { return nil }
    let amount = text[amountRange]
    let before = text[..<amountRange.lowerBound].trimmingCharacters(in: .whitespacesAndNewlines)
    guard amount.filter({ "$€£".contains($0) }).count == 1, !before.hasSuffix("-"), !before.hasSuffix("−")
    else { return nil }
    return String(amount)
  }
}
