import Foundation
import FoundationModels
import HybridKit
import Testing
@testable import Highwater_List

@MainActor
struct SchemaFixtureReplayTests {
  static let path = "schema-cases/ai-schema-cases.json"

  struct Example: Sendable, CustomTestStringConvertible {
    let name: String
    let schema: String
    let value: JSONValue
    let accepts: Bool

    var testDescription: String { name }
  }

  static func examples(shared: URL) throws -> [Example] {
    let root = try JSONValue(data: Data(contentsOf: shared.appending(path: "fixtures/\(path)")))
    let cases = try #require(root["cases"]?.objectValue)
    return try cases.keys.sorted().flatMap { name in
      let group = try #require(cases[name])
      let schema = try #require(group["schema"]?.stringValue)
      return try ["accept", "reject"].flatMap { verdict in
        try #require(group[verdict]?.arrayValue).enumerated().map { index, value in
          Example(name: "\(name) \(verdict)[\(index)]", schema: schema, value: value, accepts: verdict == "accept")
        }
      }
    }
  }

  @Test func coversEverySharedAISchema() throws {
    let folder = Rig.sharedURL.appending(path: "schemas/ai")
    let schemas = try FileManager.default.contentsOfDirectory(atPath: folder.path)
      .filter { $0.hasSuffix(".schema.json") }.map { "ai/\($0)" }
    #expect(Set(try Self.examples(shared: Rig.sharedURL).map(\.schema)) == Set(schemas))
  }

  @Test(arguments: try await MainActor.run { try examples(shared: Rig.sharedURL) })
  func validates(_ example: Example) throws {
    let file = URL(fileURLWithPath: example.schema).lastPathComponent
    let guards = Schemas.load(shared: Rig.sharedURL)
    let guardForFile = try #require(guards[file])
    // Web checks the original JSON. Also exercise the iPhone's native decoding and the checks it runs afterward.
    let issues = guardForFile.validate(example.value)
    #expect(issues.isEmpty == example.accepts, "\(example.name) shared guard: \(issues)")
    let bounds = AnswerBounds(guards: guards)
    let json = example.value.serialized()
    let result: String
    switch file {
    case "f1_photo_items.schema.json":
      result = verdict(PhotoItemsAnswer.self, json: json, bounds: bounds, file: file)
    case "f2_line_items.schema.json":
      result = verdict(LineItemsAnswer.self, json: json, bounds: bounds, file: file)
    case "f4_rule_cards.schema.json":
      result = verdict(RuleCardsAnswer.self, json: json, bounds: bounds, file: file)
    case "f7_room_prompts.schema.json":
      result = verdict(RoomPromptsAnswer.self, json: json, bounds: nil, file: file)
    case "f8_prices.schema.json":
      result = verdict(PricesAnswer.self, json: json, bounds: bounds, file: file)
    case "f5_personal_page.schema.json":
      result = "no F5 model-answer path (S12 is typed only)"
    default:
      result = "no iPhone decoder for \(file)"
    }
    #expect(result == (example.accepts ? "accept" : "reject"), "\(example.name): \(result)")
  }

  private func verdict<T: Generable>(_ type: T.Type, json: String, bounds: AnswerBounds?, file: String) -> String {
    guard let answer = try? T(GeneratedContent(json: json)) else { return "reject" }
    if let bounds, bounds.check(answer, file) != .pass { return "reject" }
    return "accept"
  }
}
