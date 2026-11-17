import Foundation
import Testing
@testable import HighwaterLogic

@Suite struct SentencesTests {
  @Test func countFormTakesOneOnlyForExactlyOne() {
    let t = "{n} {n|item|items}"
    #expect(Sentences.fill(t, ["n": "0"]) == "0 items")
    #expect(Sentences.fill(t, ["n": "1"]) == "1 item")
    #expect(Sentences.fill(t, ["n": "2"]) == "2 items")
  }

  @Test func wordsAfterTheCountFollowTheSameRule() {
    let t = "{n} {n|item has|items have} no age"
    #expect(Sentences.fill(t, ["n": "1"]) == "1 item has no age")
    #expect(Sentences.fill(t, ["n": "0"]) == "0 items have no age")
    #expect(Sentences.fill(t, ["n": "2"]) == "2 items have no age")
  }

  @Test func countFormsFillBeforePlainNames() {
    // The value of {name} must not be read as a form, even when it looks like one.
    #expect(Sentences.fill("Delete {name}? {n} {n|item|items}", ["name": "{n|a|b}", "n": "2"]) == "Delete {n|a|b}? 2 items")
  }

  @Test func aMissingValueLeavesTheGapInView() {
    #expect(Sentences.fill("{n} {n|item|items} in {room}", ["room": "Kitchen"]) == "{n} {n|item|items} in Kitchen")
  }

  @Test func theSharedFileGivesTheSameWordsAsTheWeb() throws {
    let words = WordTable(url: sharedURL.appending(path: "tables/strings.en.json"))
    #expect(words.table.count > 300)
    #expect(words.text("list.items", ["n": "0"]) == "0 items")
    #expect(words.text("list.items", ["n": "1"]) == "1 item")
    #expect(words.text("list.items", ["n": "2"]) == "2 items")
    #expect(words.text("send.no_age", ["n": "1"]) == "1 item has no age")
    #expect(words.text("policy.left", ["date": "June 3", "days": "1"]) == "June 3, 1 day left")
    #expect(words.text("policy.left", ["date": "June 3", "days": "5"]) == "June 3, 5 days left")
    #expect(words.text("common.cancel") == "Cancel")
    #expect(words.text("no.such.key") == "no.such.key")
  }

  @Test func noStringInTheFilePutsABareCountBeforeAPluralNoun() {
    let nouns = ["items", "pairs", "rules", "parts", "days", "changes", "photos", "pages", "links", "rows", "cards", "jobs"]
    let re = try! NSRegularExpression(pattern: "\\{\\w+\\}\\s+(\(nouns.joined(separator: "|")))\\b")
    let words = WordTable(url: sharedURL.appending(path: "tables/strings.en.json"))
    let bad = words.table.filter { re.firstMatch(in: $0.value, range: NSRange($0.value.startIndex..., in: $0.value)) != nil }.map(\.key)
    #expect(bad.isEmpty, "bare counts: \(bad)")
  }
}
