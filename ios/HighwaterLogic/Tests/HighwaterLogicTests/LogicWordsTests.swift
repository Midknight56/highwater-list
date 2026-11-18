import Foundation
import HighwaterLogic
import Testing

/// The logic package writes no sentence of its own: its words come from `shared/tables/strings.en.json` through `LogicWords`.
struct LogicWordsTests {
  static let sources = URL(fileURLWithPath: #filePath).deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent().appending(path: "Sources/HighwaterLogic")

  /// Sentences that used to be typed in these files.
  static let typed: [String: [String]] = [
    "DueDates.swift": ["days left", "Due today", "days late", "Needs a date", "Needs a start date", "Read the rule"],
    "Letter.swift": ["Policy number", "Claim number", "Sincerely", "Dear Claims Team", "the date my policy sets"],
    "Csv.swift": ["Total documented", "Total estimated", "Replacement cost", "Brand or model", "Age (years)", "What happened"],
    "Bytes.swift": [" bytes\""],
  ]

  @Test func noSentenceIsTypedInTheLogicFiles() throws {
    var found: [String] = []
    for (file, words) in Self.typed {
      let text = try String(contentsOf: Self.sources.appending(path: file), encoding: .utf8)
      let code = text.components(separatedBy: "\n").filter { !$0.trimmingCharacters(in: .whitespaces).hasPrefix("//") }.joined(separator: "\n")
      for w in words where code.contains(w) { found.append("\(file): \(w)") }
    }
    #expect(found.isEmpty, "\(found)")
  }

  @Test func theDueWordsReadTheTable() {
    _ = sharedURL
    #expect(DueDates.leftWords(5) == "5 days left")
    #expect(DueDates.leftWords(1) == "1 day left")
    #expect(DueDates.leftWords(0) == "Due today")
    #expect(DueDates.leftWords(-1) == "1 day late")
    #expect(DueDates.leftWords(-3) == "3 days late")
    #expect(DueDates.dueFor(.init(dateMode: "exact_date", start: nil, days: nil, exactDueDate: nil), today: "2026-01-01").words == "Needs a date")
    #expect(DueDates.dueFor(.init(dateMode: "calendar_days", start: nil, days: nil, exactDueDate: nil), today: "2026-01-01").words == "Needs a start date")
    #expect(DueDates.dueFor(.init(dateMode: "quote_only", start: nil, days: nil, exactDueDate: nil), today: "2026-01-01").words == "Read the rule")
  }

  @Test func byteWordsAndTheCsvHeaderReadTheTable() {
    _ = sharedURL
    #expect(Bytes.text(12) == "12 bytes")
    #expect(Csv.columns.count == 17)
    #expect(Csv.columns[8] == "Replacement cost each")
  }
}
