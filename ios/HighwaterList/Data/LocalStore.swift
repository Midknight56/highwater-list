import Foundation
import HybridKit

/// Every schema file in `shared/schemas`, its `local` and `ai` folders, one guard each, keyed by file name.
/// `$ref` between files resolves by file name, so `../enums.json#/$defs/uuid` finds `enums.json`.
enum Schemas {
  static func load(shared: URL) -> [String: SchemaGuard] {
    var all: [String: JSONValue] = [:]
    for folder in ["schemas", "schemas/local", "schemas/ai"] {
      let dir = shared.appending(path: folder)
      let files = (try? FileManager.default.contentsOfDirectory(at: dir, includingPropertiesForKeys: nil)) ?? []
      for file in files where file.pathExtension == "json" {
        if let data = try? Data(contentsOf: file), let value = try? JSONValue(data: data) { all[file.lastPathComponent] = value }
      }
    }
    let frozen = all
    // Schemas in `local/` and `ai/` name enums.json as "../enums.json"; a reference resolves by its file name.
    let resolve: @Sendable (String) -> JSONValue? = { frozen[URL(fileURLWithPath: $0).lastPathComponent] }
    return all.mapValues { SchemaGuard(schema: $0, resolve: resolve) }
  }
}

/// A JSON file in the owner's folder (`Application Support/local/`), kept out of phone backups. Each record
/// is checked against its schema before it is written, and a save writes the whole file atomically. Only after the
/// write does the screen say "Saved here".
final class LocalStore {
  enum StoreError: Error, Equatable {
    case schema(String, [String])
    case disk(String)
    /// The file is there but could not be read: nothing is written over it until it reads.
    case unreadable(String)
  }

  let url: URL
  private(set) var records: [String: JSONValue] = [:]
  private let guards: [String: SchemaGuard]
  /// Set when the file is there but could not be read or is damaged. Saves are refused until `load()` reads it, so a
  /// damaged file is never written over with an empty store (lane B, 18 Nov). Delete my data may still clear it.
  private(set) var loadError: String?

  init(file: String, folder: URL? = nil, guards: [String: SchemaGuard]) {
    let base = folder ?? FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appending(path: "local")
    url = base.appending(path: file)
    self.guards = guards
    load()
  }

  /// Reads the file. No file yet is an empty store; a file that cannot be read keeps `loadError`.
  func load() {
    guard FileManager.default.fileExists(atPath: url.path) else {
      records = [:]
      loadError = nil
      return
    }
    do {
      guard let object = try JSONValue(data: Data(contentsOf: url)).objectValue else { throw StoreError.unreadable("not an object") }
      records = object
      loadError = nil
    } catch {
      loadError = String(describing: error)
      // A copy beside it first, so the damaged bytes survive whatever comes next. The first copy is kept.
      let copy = url.appendingPathExtension("damaged")
      if !FileManager.default.fileExists(atPath: copy.path) { try? FileManager.default.copyItem(at: url, to: copy) }
    }
  }

  func all<T: Decodable>(_ kind: String, as type: T.Type) -> [T] {
    records.filter { $0.key.hasPrefix(kind + "/") }.values.compactMap { decode($0, as: type) }
  }

  func get<T: Decodable>(_ kind: String, _ id: String, as type: T.Type) -> T? {
    records["\(kind)/\(id)"].flatMap { decode($0, as: type) }
  }

  /// Checks every record against its schema, then writes them all in one file write.
  func put(_ items: [(kind: String, id: String, value: any Encodable)]) throws {
    if let loadError { throw StoreError.unreadable(loadError) }
    var next = records
    for item in items {
      var json = try encode(item.value)
      if let guardFor = guards["\(item.kind).schema.json"] {
        json = Self.withNulls(json, schema: guardFor.schema)
        let issues = guardFor.validate(json) + Self.conditionalIssues(json, schema: guardFor.schema, guardFor: guardFor)
        if !issues.isEmpty { throw StoreError.schema(item.kind, issues.map(\.description)) }
      }
      next["\(item.kind)/\(item.id)"] = json
    }
    try write(next)
    records = next
  }

  func remove(_ kind: String, _ id: String) throws {
    try remove([(kind, id)])
  }

  func remove(_ items: [(kind: String, id: String)]) throws {
    if let loadError { throw StoreError.unreadable(loadError) }
    var next = records
    for item in items { next.removeValue(forKey: "\(item.kind)/\(item.id)") }
    try write(next)
    records = next
  }

  /// Checks one record against its shared schema and writes nothing: a saved copy is checked before any of it lands.
  func passes(_ schema: String, _ json: JSONValue) -> Bool {
    guard let g = guards[schema] else { return false }
    let v = Self.withNulls(json, schema: g.schema)
    return (g.validate(v) + Self.conditionalIssues(v, schema: g.schema, guardFor: g)).isEmpty
  }

  /// One record as it came (an account copy), checked like any put.
  func put(json value: JSONValue, kind: String, id: String) throws {
    if let loadError { throw StoreError.unreadable(loadError) }
    var json = value
    if let g = guards["\(kind).schema.json"] {
      json = Self.withNulls(json, schema: g.schema)
      let issues = g.validate(json) + Self.conditionalIssues(json, schema: g.schema, guardFor: g)
      if !issues.isEmpty { throw StoreError.schema(kind, issues.map(\.description)) }
    }
    var next = records
    next["\(kind)/\(id)"] = json
    try write(next)
    records = next
  }

  /// Opening an older list: every record of these kinds goes and the new ones come in, each checked, in one file write.
  func replace(kinds: [String], with items: [(kind: String, id: String, value: JSONValue)]) throws {
    if let loadError { throw StoreError.unreadable(loadError) }
    var next = records.filter { r in !kinds.contains { r.key.hasPrefix($0 + "/") } }
    for item in items {
      var json = item.value
      if let g = guards["\(item.kind).schema.json"] {
        json = Self.withNulls(json, schema: g.schema)
        let issues = g.validate(json) + Self.conditionalIssues(json, schema: g.schema, guardFor: g)
        if !issues.isEmpty { throw StoreError.schema(item.kind, issues.map(\.description)) }
      }
      next["\(item.kind)/\(item.id)"] = json
    }
    try write(next)
    records = next
  }

  /// Delete my data: the file and any damaged copy of it go.
  func clear() throws {
    loadError = nil
    records = [:]
    for file in [url, url.appendingPathExtension("damaged")] where FileManager.default.fileExists(atPath: file.path) {
      try FileManager.default.removeItem(at: file)
    }
  }

  /// The schemas list every nullable field under `required`, and Swift leaves a nil out; a missing key becomes null.
  static func withNulls(_ value: JSONValue, schema: JSONValue) -> JSONValue {
    guard case var .object(o) = value, let required = schema["required"]?.arrayValue else { return value }
    for key in required.compactMap(\.stringValue) where o[key] == nil { o[key] = .null }
    return .object(o)
  }

  /// The kit's guard does not read `if` and `then` yet (kit gap, logged). The shared item and rule card schemas hold their
  /// money and scope rules there (a typed price is checked, an estimate is never checked, a kept row has a damage
  /// state, a rule in use has its scope confirmed), so this reads each `allOf` entry: when its `if` matches the record,
  /// the record must also pass its `then`.
  static func conditionalIssues(_ value: JSONValue, schema: JSONValue, guardFor: SchemaGuard) -> [SchemaIssue] {
    guard let all = schema["allOf"]?.arrayValue else { return [] }
    var out: [SchemaIssue] = []
    for rule in all {
      guard let cond = rule["if"], let then = rule["then"] else { continue }
      let matches = SchemaGuard(schema: cond, resolve: guardFor.resolve).validate(value).isEmpty
      if !matches { continue }
      out += SchemaGuard(schema: then, resolve: guardFor.resolve).validate(value)
    }
    return out
  }

  private func write(_ next: [String: JSONValue]) throws {
    do {
      try FileManager.default.createDirectory(at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
      try Data(JSONValue.object(next).serialized().utf8).write(to: url, options: [.atomic, .completeFileProtection])
      var folder = url.deletingLastPathComponent()
      var values = URLResourceValues()
      values.isExcludedFromBackup = true
      try folder.setResourceValues(values)
    } catch {
      throw StoreError.disk(String(describing: error))
    }
  }

  private func encode(_ value: any Encodable) throws -> JSONValue {
    let encoder = JSONEncoder()
    encoder.outputFormatting = .sortedKeys
    return try JSONValue(data: encoder.encode(value))
  }

  private func decode<T: Decodable>(_ value: JSONValue, as type: T.Type) -> T? {
    try? JSONDecoder().decode(type, from: Data(value.serialized().utf8))
  }
}
