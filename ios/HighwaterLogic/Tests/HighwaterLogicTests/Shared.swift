import Foundation
import HighwaterLogic

/// The repo's `shared/` folder, found from this file's place in the tree. The first use also loads the shared words, which
/// the logic reads for due dates, the letter, the CSV and byte counts (the app loads them from its bundle).
let sharedURL: URL = {
  let url = URL(fileURLWithPath: #filePath)
    .deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent()
    .deletingLastPathComponent().deletingLastPathComponent().appending(path: "shared")
  LogicWords.table = WordTable(url: url.appending(path: "tables/strings.en.json"))
  return url
}()

func jsonAny(_ path: String) -> Any {
  let data = try! Data(contentsOf: sharedURL.appending(path: path))
  return try! JSONSerialization.jsonObject(with: data)
}

func json(_ path: String) -> [String: Any] { jsonAny(path) as! [String: Any] }

struct Case {
  var name: String
  var input: Any
  var expect: Any
}

/// The cases of one golden file in `shared/fixtures/logic/`.
func cases(_ file: String) -> [Case] {
  (json("fixtures/logic/\(file).json")["cases"] as! [[String: Any]]).map {
    Case(name: $0["name"] as! String, input: $0["input"] as Any, expect: $0["expect"] as Any)
  }
}

func decode<T: Decodable>(_ any: Any, as type: T.Type = T.self) -> T {
  let data = try! JSONSerialization.data(withJSONObject: any, options: [.fragmentsAllowed])
  return try! JSONDecoder().decode(type, from: data)
}

func int(_ any: Any?) -> Int? {
  if any is NSNull || any == nil { return nil }
  return (any as! NSNumber).intValue
}

func str(_ any: Any?) -> String? {
  if any is NSNull || any == nil { return nil }
  return any as? String
}

/// Equal JSON values: numbers by value, null by null.
func same(_ a: Any?, _ b: Any?) -> Bool {
  switch (a, b) {
  case (nil, nil), (is NSNull, is NSNull), (nil, is NSNull), (is NSNull, nil): return true
  case let (x as [String: Any], y as [String: Any]):
    return x.count == y.count && x.allSatisfy { same($0.value, y[$0.key]) }
  case let (x as [Any], y as [Any]):
    return x.count == y.count && zip(x, y).allSatisfy { same($0, $1) }
  case let (x as NSNumber, y as NSNumber): return x == y
  case let (x as String, y as String): return x == y
  default: return false
  }
}

let labels: Labels = decode(json("tables/labels.json"))
