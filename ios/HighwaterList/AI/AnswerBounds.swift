import Foundation
import FoundationModels
import HybridKit

/// The limits of an answer (most rows, number ranges, name length) are checked here, after the answer, against the
/// shared schema. The cloud model refuses a guide schema that holds limits ("too many states"), so the types the
/// model is guided by carry none. One value out of its limits refuses the whole answer: the router then asks once
/// more with the broken limit named, and after that the feature shows its plain failed state.
nonisolated struct AnswerBounds: Sendable {
  let guards: [String: SchemaGuard]

  func check(json: String, _ file: String) -> CheckResult {
    guard let g = guards[file], let value = try? JSONValue(json: json) else { return .fail(rule: "answer in the given shape") }
    let issues = g.validate(Self.withNulls(value, schema: g.schema))
    if issues.isEmpty { return .pass }
    return .fail(rule: "keep to the limits: " + issues.prefix(3).map { Self.words($0) }.joined(separator: "; "))
  }

  func check<T: Generable>(_ answer: T, _ file: String) -> CheckResult { check(json: answer.generatedContent.jsonString, file) }

  /// The schemas list every nullable field under `required`, and Swift leaves a nil out: at every level of the answer
  /// a missing required key becomes null before the check.
  static func withNulls(_ value: JSONValue, schema: JSONValue) -> JSONValue {
    switch value {
    case var .object(o):
      for key in (schema["required"]?.arrayValue ?? []).compactMap(\.stringValue) where o[key] == nil { o[key] = .null }
      for (key, v) in o { if let sub = schema["properties"]?[key] { o[key] = withNulls(v, schema: sub) } }
      return .object(o)
    case let .array(a):
      guard let sub = schema["items"] else { return value }
      return .array(a.map { withNulls($0, schema: sub) })
    default:
      return value
    }
  }

  /// "/items/2/qty: above 99" reads as "qty above 99".
  static func words(_ issue: SchemaIssue) -> String {
    let field = issue.path.split(separator: "/").last { Int($0) == nil }.map(String.init) ?? "answer"
    return "\(field) \(issue.message)"
  }
}

nonisolated extension CheckResult {
  /// The first check that fails decides; limits come first.
  func then(_ next: @autoclosure () -> CheckResult) -> CheckResult { self == .pass ? next() : self }
}
