import Foundation

public struct SentPage: Codable, Sendable, Equatable {
  /// The original page number in the booklet.
  public var page: Int
  public var text: String

  public init(page: Int, text: String) {
    self.page = page
    self.text = text
  }
}

public enum QuoteResult: Sendable, Equatable {
  case found(page: Int, endPage: Int, places: Int)
  case notFound(reason: String)
}

/// Spec 6g. A rule card exists only when its quote is in the booklet's own words.
public enum QuoteCheck {
  public static func norm(_ s: String) -> String {
    var t = s.precomposedStringWithCompatibilityMapping
    for c in "‘’‚‛′" { t = t.replacingOccurrences(of: String(c), with: "'") }
    for c in "“”„‟″" { t = t.replacingOccurrences(of: String(c), with: "\"") }
    for c in "–—−" { t = t.replacingOccurrences(of: String(c), with: "-") }
    t = t.replacingOccurrences(of: "\u{00A0}", with: " ").replacingOccurrences(of: "\u{00AD}", with: "")
    return t.split(whereSeparator: \.isWhitespace).joined(separator: " ")
  }

  /// Join words split by a line end hyphen: "replace- ment" becomes "replacement".
  public static func joinHyphens(_ s: String) -> String {
    let c = Array(s)
    var out: [Character] = []
    var i = 0
    func lower(_ x: Character) -> Bool { x.isASCII && x.isLowercase && x.isLetter }
    while i < c.count {
      if i + 3 < c.count, lower(c[i]), c[i + 1] == "-", c[i + 2] == " ", lower(c[i + 3]) {
        out.append(c[i])
        out.append(c[i + 3])
        i += 4
      } else {
        out.append(c[i])
        i += 1
      }
    }
    return String(out)
  }

  /// amount_text must sit in the quote as a whole token, not part of a longer number.
  public static func amountInQuote(_ amountText: String, _ quote: String) -> Bool {
    let a = norm(amountText)
    let q = norm(quote)
    if a.isEmpty { return false }
    var from = q.startIndex
    while let r = q.range(of: a, range: from..<q.endIndex) {
      let beforeDigit = r.lowerBound > q.startIndex && q[q.index(before: r.lowerBound)].isASCIIDigit
      let rest = q[r.upperBound...]
      var afterDigit = false
      if let f = rest.first {
        if f.isASCIIDigit { afterDigit = true }
        else if f == "." || f == "," { afterDigit = rest.dropFirst().first?.isASCIIDigit ?? false }
      }
      if !beforeDigit && !afterDigit { return true }
      from = q.index(after: r.lowerBound)
    }
    return false
  }

  /// True when q starts before the join point and ends after it, so it truly crosses the two pages.
  private static func crosses(_ joined: String, _ q: String, splitAt: Int) -> Bool {
    let chars = Array(joined)
    let needle = Array(q)
    if needle.isEmpty || needle.count > chars.count { return false }
    var at = 0
    while at + needle.count <= chars.count {
      if Array(chars[at..<(at + needle.count)]) == needle, at < splitAt, at + needle.count > splitAt + 1 { return true }
      at += 1
    }
    return false
  }

  public static func findQuote(_ pages: [SentPage], _ quote: String, amountText: String? = nil, timingText: String? = nil) -> QuoteResult {
    let q = norm(quote)
    if q.isEmpty { return .notFound(reason: "not_found") }
    if let a = amountText, !amountInQuote(a, quote) { return .notFound(reason: "amount") }
    if let t = timingText, !q.contains(norm(t)) { return .notFound(reason: "timing") }
    var hits: [(Int, Int)] = []
    var byNumber: [Int: String] = [:]
    for p in pages { byNumber[p.page] = norm(p.text) }
    for p in pages {
      let t = byNumber[p.page]!
      if t.contains(q) || joinHyphens(t).contains(q) { hits.append((p.page, p.page)) }
    }
    // Two pages are joined only when they were next to each other in the original booklet.
    for p in pages {
      guard let a = byNumber[p.page], let b = byNumber[p.page + 1] else { continue }
      let plain = a + " " + b
      if crosses(plain, q, splitAt: a.count) || crosses(joinHyphens(plain), q, splitAt: joinHyphens(a).count) {
        hits.append((p.page, p.page + 1))
      }
    }
    if hits.isEmpty { return .notFound(reason: "not_found") }
    hits.sort { $0.0 < $1.0 }
    return .found(page: hits[0].0, endPage: hits[0].1, places: hits.count)
  }

  private static let ones: [String: Int] = ["one": 1, "two": 2, "three": 3, "four": 4, "five": 5, "six": 6, "seven": 7, "eight": 8, "nine": 9]
  private static let teens: [String: Int] = [
    "ten": 10, "eleven": 11, "twelve": 12, "thirteen": 13, "fourteen": 14, "fifteen": 15, "sixteen": 16, "seventeen": 17,
    "eighteen": 18, "nineteen": 19,
  ]
  private static let tens: [String: Int] = ["twenty": 20, "thirty": 30, "forty": 40, "fifty": 50, "sixty": 60, "seventy": 70, "eighty": 80, "ninety": 90]

  private static func isDigits(_ s: String, max: Int) -> Bool {
    !s.isEmpty && s.count <= max && s.allSatisfy(\.isASCIIDigit)
  }

  /// Reads "one" to "nine hundred ninety nine" (with or without "and") or 1 to 3 digits.
  private static func readNumber(_ t: [String]) -> (value: Int, used: Int)? {
    func at(_ i: Int) -> String { i < t.count ? t[i] : "" }
    if isDigits(at(0), max: 3) { return (Int(t[0])!, 1) }
    var i = 0
    var value = 0
    var any = false
    if let h = ones[at(i)], at(i + 1) == "hundred" {
      value += h * 100
      i += 2
      any = true
      while at(i) == "and" { i += 1 }
    }
    if let tn = tens[at(i)] {
      value += tn
      i += 1
      any = true
      if let o = ones[at(i)] {
        value += o
        i += 1
      }
    } else if let te = teens[at(i)] {
      value += te
      i += 1
      any = true
    } else if let o = ones[at(i)] {
      value += o
      i += 1
      any = true
    }
    return any ? (value, i) : nil
  }

  private static func tokens(_ s: String) -> [String] {
    norm(s).lowercased().replacingOccurrences(of: "-", with: " ").split(separator: " ").map(String.init)
  }

  private static func isBracketed(_ s: String) -> Int? {
    guard s.count >= 3, s.first == "(", s.last == ")" else { return nil }
    let inner = s.dropFirst().dropLast()
    return inner.allSatisfy(\.isASCIIDigit) ? Int(inner) : nil
  }

  public static func numberFromWords(_ s: String) -> Int? {
    let t = tokens(s)
    guard let r = readNumber(t), r.value >= 1, r.value <= 999 else { return nil }
    if r.used < t.count, let bracket = isBracketed(t[r.used]), bracket != r.value { return nil }
    return r.value
  }

  /// Each number and the index of the word that follows it.
  private static func numberSpans(_ t: [String]) -> [(value: Int, next: Int)] {
    var out: [(Int, Int)] = []
    var i = 0
    while i < t.count {
      if t[i].allSatisfy(\.isASCIIDigit) {
        if let value = Int(t[i]) { out.append((value, i + 1)) }
        i += 1
        continue
      }
      if let r = readNumber(Array(t[i...])), r.used > 0 {
        i += r.used
        out.append((r.value, i))
      } else {
        i += 1
      }
    }
    return out
  }

  private static func plainWords(_ text: String) -> [String] {
    tokens(text.replacingOccurrences(of: #"[^\p{L}\p{N}\s-]"#, with: " ", options: .regularExpression))
  }

  /// Every count a text states: digit runs, and number words read by the 6g reader ("two", "ninety nine").
  public static func numbersIn(_ text: String) -> [Int] {
    numberSpans(plainWords(text)).map(\.value)
  }

  private static let measures: Set<String> = [
    "inch", "inches", "ft", "foot", "feet", "cm", "mm", "l", "litre", "litres", "liter", "liters",
    "kg", "lb", "lbs", "w", "watt", "watts", "volt", "volts", "year", "years", "yr", "yrs", "month", "months", "seater",
  ]
  private static let afterPlaceIn: Set<String> = ["the", "a", "an", "my", "our", "each"]

  /// The numbers a text gives only as a size or an age.
  static func sizeOrAgeOnly(_ text: String) -> Set<Int> {
    let expanded = text
      .replacingOccurrences(of: #"([0-9])\s*(?:"|”|″|'')"#, with: "$1 inch ", options: .regularExpression)
      .replacingOccurrences(of: #"([0-9])in(?![a-zA-Z0-9_])"#, with: "$1 inch", options: [.regularExpression, .caseInsensitive])
      .replacingOccurrences(of: #"([0-9])(?=\p{L})"#, with: "$1 ", options: .regularExpression)
    let t = plainWords(expanded)
    var sizes: Set<Int> = []
    var counts: Set<Int> = []
    for (value, next) in numberSpans(t) {
      let word = t.dropFirst(next).first ?? ""
      // "55 in tv" gives a size. "12 in the garage" gives a count.
      let measured = measures.contains(word)
        || (word == "in" && value >= 10 && !afterPlaceIn.contains(t.dropFirst(next + 1).first ?? ""))
      if measured { sizes.insert(value) } else { counts.insert(value) }
    }
    return sizes.subtracting(counts)
  }

  /// Days only for a plain count of calendar days. Business days, months and years stay quote only.
  public static func timingDays(_ text: String) -> (days: Int?, dateMode: String) {
    let none: (days: Int?, dateMode: String) = (nil, "quote_only")
    var t = tokens(text)
    if t.first == "within" { t.removeFirst() }
    guard let r = readNumber(t), r.value >= 1, r.value <= 999 else { return none }
    var i = r.used
    if i < t.count, let bracket = isBracketed(t[i]) {
      if bracket != r.value { return none }
      i += 1
    }
    if i < t.count, t[i] == "calendar" { i += 1 }
    guard i < t.count, t[i] == "days" || t[i] == "day" else { return none }
    return (r.value, "calendar_days")
  }

  /// A PDF whose sent pages hold fewer than 200 characters in total is a scan (S13 stops).
  public static func isScan(_ pageTexts: [String]) -> Bool {
    pageTexts.reduce(0) { $0 + norm($1).count } < 200
  }

  /// "No readable text": fewer than 20 letters or digits on the page.
  public static func pageReadable(_ text: String) -> Bool {
    text.filter { $0.isLetter || $0.isNumber }.count >= 20
  }
}
