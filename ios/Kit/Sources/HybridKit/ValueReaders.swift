import Foundation

/// Reads only the value written in a model answer, using the units and source text supplied by the feature.
public enum ValueReaders {
  /// Reads a decimal with optional thousands separators and one allowed unit.
  public static func number(_ text: String, allowedUnits: [String]) -> Double? {
    let pattern = #/([+-]?)(\$?)([+-]?)((?:[0-9]{1,3}(?:,[0-9]{3})+|[0-9]+)(?:\.[0-9]+)?)(?![0-9.,])(.*)/#
    guard let match = spaces(text).wholeMatch(of: pattern) else { return nil }
    let (_, firstSign, currency, secondSign, digits, suffix) = match.output
    let unit = suffix.trimmingCharacters(in: .whitespacesAndNewlines)
    guard secondSign.isEmpty || (!currency.isEmpty && firstSign.isEmpty),
          currency.isEmpty || unit.isEmpty,
          unit.first.map({ !"+-−–—".contains($0) }) ?? true else { return nil }

    let writtenUnit = currency.isEmpty ? unit : String(currency)
    guard writtenUnit.isEmpty || allowedUnits.contains(where: { $0.lowercased() == writtenUnit.lowercased() }),
          let value = Double((firstSign.isEmpty ? String(secondSign) : String(firstSign)) +
            digits.replacingOccurrences(of: ",", with: "")), value.isFinite else { return nil }
    return value
  }

  /// Reads a calendar date with a year. Ambiguous numeric dates require one matching date in the source.
  public static func date(_ text: String, sourceText: String) -> String? {
    let (dates, needsSource) = dateChoices(spaces(text))
    guard needsSource, !dates.isEmpty else { return dates.first }
    let source = spaces(sourceText)
    var matching = Set<String>()
    for pattern in DatePattern.allCases {
      for match in pattern.evidence.matches(in: source, range: NSRange(source.startIndex..., in: source)) {
        guard let range = Range(match.range, in: source) else { continue }
        let (evidence, ambiguous) = dateChoices(String(source[range]))
        if !ambiguous, let day = evidence.first, dates.contains(day) { matching.insert(day) }
      }
    }
    return matching.count == 1 ? matching.first : nil
  }

  /// Reads a clock time without guessing what a bare hour means.
  public static func time(_ text: String) -> String? {
    let value = spaces(text).lowercased()
    switch value {
    case "midnight": return "00:00"
    case "noon", "12 noon": return "12:00"
    default: break
    }

    if let match = value.wholeMatch(of: #/([0-9]{1,2})(?::([0-9]{2}))? ?(am|pm)/#),
       let hour = Int(match.1), (1...12).contains(hour) {
      let minute = match.2.flatMap { Int($0) } ?? 0
      guard minute < 60 else { return nil }
      return twoDigits(hour % 12 + (match.3 == "pm" ? 12 : 0)) + ":" + twoDigits(minute)
    }

    let clock = value.wholeMatch(of: #/([0-9]{1,2}):([0-9]{2})/#)
      ?? value.wholeMatch(of: #/([0-9]{2})([0-9]{2})/#)
    guard let clock, let hour = Int(clock.1), let minute = Int(clock.2),
          hour < 24 || (hour == 24 && minute == 0), minute < 60 else { return nil }
    return twoDigits(hour % 24) + ":" + twoDigits(minute)
  }

  private static func spaces(_ text: String) -> String {
    text.split(whereSeparator: \.isWhitespace).joined(separator: " ")
  }

  private static func twoDigits(_ number: Int) -> String {
    number < 10 ? "0\(number)" : String(number)
  }

  private static func ymd(_ year: String, _ month: Int, _ day: Int) -> String? {
    guard let y = Int(year), y > 0, SchemaGuard.isCalendarDate(year: y, month: month, day: day) else { return nil }
    return year + "-" + twoDigits(month) + "-" + twoDigits(day)
  }

  private static func dateChoices(_ text: String) -> (dates: [String], needsSource: Bool) {
    for pattern in DatePattern.allCases {
      guard let match = pattern.whole.firstMatch(in: text, range: NSRange(text.startIndex..., in: text)) else { continue }
      func group(_ index: Int) -> String { String(text[Range(match.range(at: index), in: text)!]) }
      func single(_ date: String?) -> ([String], Bool) { (date.map { [$0] } ?? [], false) }

      switch pattern {
      case .iso:
        return single(ymd(group(1), Int(group(2))!, Int(group(3))!))
      case .monthFirst:
        return single(ymd(group(3), monthNumber(group(1)), Int(group(2))!))
      case .dayFirst:
        return single(ymd(group(3), monthNumber(group(2)), Int(group(1))!))
      case .yearLast:
        return numericDates(group(4), Int(group(1))!, Int(group(3))!)
      case .yearFirst:
        return numericDates(group(1), Int(group(3))!, Int(group(4))!)
      }
    }
    return ([], false)
  }

  private static func numericDates(_ year: String, _ a: Int, _ b: Int) -> ([String], Bool) {
    let dates = [ymd(year, a, b), ymd(year, b, a)].compactMap { $0 }
    return (dates, a <= 12 && b <= 12)
  }

  private static func monthNumber(_ word: String) -> Int {
    let names = ["jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec"]
    return (names.firstIndex(of: String(word.lowercased().prefix(3))) ?? -1) + 1
  }

  private enum DatePattern: CaseIterable {
    case iso, monthFirst, dayFirst, yearLast, yearFirst

    private var pattern: String {
      let month = "(jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|jun(?:e)?|jul(?:y)?|aug(?:ust)?|sep(?:t(?:ember)?)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)"
      switch self {
      case .iso: return #"([0-9]{4})-([0-9]{2})-([0-9]{2})"#
      case .monthFirst: return month + #"\.? ([0-9]{1,2}),? ([0-9]{4})"#
      case .dayFirst: return #"([0-9]{1,2}) "# + month + #"\.?,? ([0-9]{4})"#
      case .yearLast: return #"([0-9]{1,2})([/.-])([0-9]{1,2})\2([0-9]{4})"#
      case .yearFirst: return #"([0-9]{4})([/.-])([0-9]{1,2})\2([0-9]{1,2})"#
      }
    }

    private static let patterns = Dictionary(uniqueKeysWithValues: allCases.map { item in
      let whole = try! NSRegularExpression(pattern: #"\A(?:"# + item.pattern + #")\z"#, options: .caseInsensitive)
      let evidence = try! NSRegularExpression(
        pattern: "(?<![A-Za-z0-9])(?:" + item.pattern + ")(?![A-Za-z0-9])", options: .caseInsensitive)
      return (item, (whole: whole, evidence: evidence))
    })

    var whole: NSRegularExpression { Self.patterns[self]!.whole }
    var evidence: NSRegularExpression { Self.patterns[self]!.evidence }
  }
}
