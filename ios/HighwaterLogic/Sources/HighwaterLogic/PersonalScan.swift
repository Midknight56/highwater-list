import Foundation

public struct PersonalValues: Codable, Sendable, Equatable {
  public var insuredName: String?
  public var address: String?
  public var policyNumber: String?
  public var claimNumber: String?

  public init(insuredName: String? = nil, address: String? = nil, policyNumber: String? = nil, claimNumber: String? = nil) {
    self.insuredName = insuredName
    self.address = address
    self.policyNumber = policyNumber
    self.claimNumber = claimNumber
  }

  enum CodingKeys: String, CodingKey {
    case insuredName = "insured_name"
    case address
    case policyNumber = "policy_number"
    case claimNumber = "claim_number"
  }
}

/// Spec 6k. A guard on every text that could go to the cloud, and on every PDF page before S13 shows it.
public enum PersonalScan {
  public enum Kind: String, Sendable { case text, page }
  public enum Reason: String, Sendable { case value, email, phone, pageLabel = "page_label" }

  nonisolated(unsafe) private static let email = try! Regex(##"[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}"##)
  nonisolated(unsafe) private static let phone = try! Regex(##"\+?\d(?:[\s.()-]*\d){9,}"##)
  nonisolated(unsafe) private static let pagePolicy = try! Regex(##"policy\s*(number|no\.?|#)\s*[:-]?\s*([A-Z0-9][A-Z0-9\- ]{4,})"##).ignoresCase()
  nonisolated(unsafe) private static let pageInsured = try! Regex(##"named insured\s*[:-]\s*\S+"##).ignoresCase()

  private static func isWordChar(_ c: Character) -> Bool { c.isLetter || c.isNumber }

  /// True when `word` sits in `text` between characters that are not letters or digits.
  private static func hasWholeWord(_ word: String, in text: String) -> Bool {
    var from = text.startIndex
    while let r = text.range(of: word, range: from..<text.endIndex) {
      let before = r.lowerBound == text.startIndex ? nil : text[text.index(before: r.lowerBound)]
      let after = r.upperBound == text.endIndex ? nil : text[r.upperBound]
      if !(before.map(isWordChar) ?? false) && !(after.map(isWordChar) ?? false) { return true }
      from = text.index(after: r.lowerBound)
    }
    return false
  }

  public static func reason(_ text: String, values: PersonalValues, kind: Kind = .text) -> Reason? {
    let low = text.lowercased()
    func has(_ v: String?) -> Bool {
      guard let v = v?.trimmingCharacters(in: .whitespacesAndNewlines), !v.isEmpty else { return false }
      return low.contains(v.lowercased())
    }
    let firstLine = (values.address ?? "").split(separator: "\n", maxSplits: 1, omittingEmptySubsequences: false).first.map(String.init)
    if has(values.policyNumber) || has(values.claimNumber) || has(firstLine) { return .value }
    let separators = CharacterSet.letters.union(.decimalDigits).union(CharacterSet(charactersIn: "'-")).inverted
    for w in (values.insuredName ?? "").components(separatedBy: separators) where w.count >= 3 {
      if hasWholeWord(w.lowercased(), in: low) { return .value }
    }
    if text.firstMatch(of: email) != nil { return .email }
    if text.firstMatch(of: phone) != nil { return .phone }
    if kind == .page {
      for m in text.matches(of: pagePolicy) {
        if let tail = m.output[2].substring, tail.contains(where: \.isNumber) { return .pageLabel }
      }
      if text.firstMatch(of: pageInsured) != nil { return .pageLabel }
    }
    return nil
  }

  public static func hit(_ text: String, values: PersonalValues, kind: Kind = .text) -> Bool {
    reason(text, values: values, kind: kind) != nil
  }
}
