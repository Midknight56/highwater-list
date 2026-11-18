import Foundation
import FoundationModels
import HybridKit
import HybridKitTesting
import Testing
@testable import Highwater_List

/// T09: each `@Generable` type against the shared JSON Schema for the same shape.
@MainActor
struct ParityTests {
  static let shared = Rig.sharedURL

  /// A nullable field is listed under `required` in the shared files (the web and Android make an omitted one an
  /// explicit null), and is an optional property in Swift. So before the comparison a property whose type includes
  /// "null" is taken out of `required`. A shared `enum` has no `type` word (it only lists strings), which a Swift
  /// `anyOf` guide writes as `type: string`; that one line is not a difference of values.
  static func nullableOptional(_ v: JSONValue) -> JSONValue {
    switch v {
    case var .object(o):
      if case let .object(props)? = o["properties"], case let .array(req)? = o["required"] {
        let nullable = Set(props.compactMap { key, p -> String? in
          p["type"]?.arrayValue?.contains(.string("null")) == true ? key : nil
        })
        o["required"] = .array(req.filter { !nullable.contains($0.stringValue ?? "") })
      }
      return .object(o.mapValues(nullableOptional))
    case let .array(a): return .array(a.map(nullableOptional))
    default: return v
    }
  }

  static func differences<T: Generable>(_ type: T.Type, _ file: String) throws -> [String] {
    let guards = Schemas.load(shared: shared)
    let schema = nullableOptional(try #require(guards[file]).schema)
    let found = try SchemaParity.differences(type, shared: schema, resolve: { guards[URL(fileURLWithPath: $0).lastPathComponent]?.schema })
    // Limits live in the shared file only: the cloud refuses a guide schema with limits, so `AnswerBounds` checks them
    // after the answer (BoundsTests). A limit Swift has and the shared file lacks still fails.
    let limit = /\/(minimum|maximum|minItems|maxItems|minLength|maxLength): shared has .*, Swift has none$/
    return found.filter { !$0.hasSuffix("/type: Swift has \"string\", shared has none") && $0.firstMatch(of: limit) == nil }
  }

  @Test func f1() throws { let d = try Self.differences(PhotoItemsAnswer.self, "f1_photo_items.schema.json"); #expect(d.isEmpty, "\(d)") }
  @Test func f2() throws { let d = try Self.differences(LineItemsAnswer.self, "f2_line_items.schema.json"); #expect(d.isEmpty, "\(d)") }
  @Test func f4() throws { let d = try Self.differences(RuleCardsAnswer.self, "f4_rule_cards.schema.json"); #expect(d.isEmpty, "\(d)") }
  @Test func f7() throws { let d = try Self.differences(RoomPromptsAnswer.self, "f7_room_prompts.schema.json"); #expect(d.isEmpty, "\(d)") }
  @Test func f8() throws { let d = try Self.differences(PricesAnswer.self, "f8_prices.schema.json"); #expect(d.isEmpty, "\(d)") }

  /// The kit guard does not read `if`, `then` or `propertyNames`. The app reads `if` and `then` itself (LocalStore).
  /// No shared file uses `propertyNames` any more, so it fails here like any other word the guard does not know.
  @Test func everySharedFileUsesOnlyWordsTheGuardKnowsOrTheAppReads() throws {
    for (name, g) in Schemas.load(shared: Self.shared) {
      let unknown = SchemaGuard.unknownKeywords(in: g.schema).filter { !$0.hasSuffix("/if") && !$0.hasSuffix("/then") }
      #expect(unknown.isEmpty, "\(name) \(unknown)")
    }
  }

  @Test func thePromptsAreCopiedIntoTheApp() {
    let p = Prompts(shared: Self.shared)
    #expect(p.f2(line: "sofa").contains("Line: sofa"))
    #expect(p.f2Tool(line: "sofa \"x\"", rooms: ["Kitchen"]).contains("[\"Kitchen\"]"))
    #expect(p.f8(country: nil, currency: "USD", rows: ["1|toaster|appliances"]).contains("ordinary store, in USD"))
  }
}
