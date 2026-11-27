import Foundation
import Testing

@MainActor
struct ParityCountTests {
  // These paths are read by the existing HighwaterLogic and HighwaterList test suites.
  private static let existingReplays: Set<String> = [
    "ai/f1_good.json", "ai/f2_good.json", "ai/f2_room_named.json", "ai/f3_good.json",
    "ai/f6_good.json", "ai/f8_good.json", "ai/t11_input_is_data.json", "ai/t18_invented_item.json",
    "ai/t19_price_ids.json", "ai/t23_letter_digits.json", "ai/t24_note_digits.json", "ai/t25_reminders.json",
    "logic/bytes_text.json", "logic/doubles.json", "logic/due_dates.json", "logic/due_tone.json",
    "logic/letter_builtin.json", "logic/letter_check.json", "logic/limit_listed.json", "logic/limit_status.json",
    "logic/money_parse.json", "logic/normal_name.json", "logic/number_words.json", "logic/offer_flat.json",
    "logic/offer_row.json", "logic/personal_scan.json", "logic/quote_check.json", "logic/ready_check.json",
    "logic/timing_days.json", "logic/totals.json", "logic/walkthrough.csv", "sync-payloads/ios.json",
    "walkthrough/claim.json", "walkthrough/policy-wording.pdf",
  ]

  // Made by tools/make-ai-fixtures.py, replayed by no platform.
  private static let unreplayedAI: Set<String> = [
    "ai/f7_good.json", "ai/no_name_plain_row.json", "ai/t01_no_name.json", "ai/t35_chip_truth.json",
  ]

  // Written by other platforms. The iPhone writes sync-payloads/ios.json.
  private static let otherPlatformPayloads: Set<String> = [
    "sync-payloads/android.json", "sync-payloads/web.json",
  ]

  @Test func everyFixtureFileHasAReplay() throws {
    let root = Rig.sharedURL.appending(path: "fixtures")
    let files = try fixturePaths(under: root)
    let namedReplays = Self.existingReplays.union(AIReplayFixture.File.allCases.map(\.path))
      .union([SchemaFixtureReplayTests.path, SharedAIReplayTests.sweepPath]).union(ReviewFixtureReplayTests.paths)
      .union(PhoneBankReplayTests.paths)
    // JourneyTests loads each immediate JSON file in this folder.
    let journeyReplays = files.filter { $0.hasPrefix("journeys/") && $0.hasSuffix(".json") && $0.split(separator: "/").count == 2 }
    let accountedFor = namedReplays.union(journeyReplays).union(Self.unreplayedAI).union(Self.otherPlatformPayloads)
    for path in files.subtracting(accountedFor).sorted() { Issue.record("No iPhone replay for \(path)") }
    for path in accountedFor.subtracting(files).sorted() { Issue.record("Listed fixture is absent: \(path)") }
  }

  private func fixturePaths(under root: URL) throws -> Set<String> {
    var readError: Error?
    let entries = try #require(FileManager.default.enumerator(at: root, includingPropertiesForKeys: [.isRegularFileKey],
                                                             errorHandler: { _, error in readError = error; return false }))
    var paths: Set<String> = []
    let prefix = root.standardizedFileURL.path + "/"
    for case let url as URL in entries {
      if try url.resourceValues(forKeys: [.isRegularFileKey]).isRegularFile == true {
        let path = url.standardizedFileURL.path
        try #require(path.hasPrefix(prefix))
        paths.insert(String(path.dropFirst(prefix.count)))
      }
    }
    if let readError { throw readError }
    return paths
  }
}
