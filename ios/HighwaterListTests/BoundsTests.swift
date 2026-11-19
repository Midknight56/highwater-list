import Foundation
import FoundationModels
import HighwaterLogic
import HybridKit
import HybridKitTesting
import Testing
@testable import Highwater_List

/// Answer limits: the cloud guide schemas carry none, and an answer out of its limits is refused whole, asked once more
/// with the limit named, then shown as the plain failed state.
@MainActor
struct BoundsTests {
  static func photoRows(_ n: Int) -> String {
    Rig.json(["items": (0..<n).map { _ in ["name": "sofa", "qty": 1, "cat": "furniture"] }])
  }

  @Test func theCloudGuideSchemasCarryNoLimits() throws {
    let types: [(String, GenerationSchema)] = [
      ("F1", PhotoItemsAnswer.generationSchema), ("F2", LineItemsAnswer.generationSchema),
      ("F4", RuleCardsAnswer.generationSchema), ("F8", PricesAnswer.generationSchema),
      ("F2 tool", AddItemTool.Arguments.generationSchema),
    ]
    for (name, schema) in types {
      let text = String(decoding: try JSONEncoder().encode(schema), as: UTF8.self)
      for word in ["\"minimum\"", "\"maximum\"", "\"maxItems\"", "\"minItems\"", "\"maxLength\"", "\"minLength\""] {
        #expect(!text.contains(word), "\(name) sends \(word) to the model")
      }
    }
  }

  @Test func tooManyPhotoRowsAreRefusedWholeThenAskedOnceMoreWithTheLimitNamed() async {
    let r = Rig(steps: [.answer(Self.photoRows(9), source: .inCloud), .answer(Self.photoRows(1), source: .inCloud)])
    guard case let .success(p) = r.app.addPhoto(data: AppModel.walkthroughRoomPhoto(), roomId: r.living.id) else { Issue.record("no photo"); return }
    r.cloudOn()
    guard case let .added(rows, _, _, _) = await r.app.readCrop(photoId: p.id, roomId: r.living.id, crop: r.app.makeCrop(photoId: p.id, crop: .whole)!) else { Issue.record("no rows"); return }
    #expect(rows.map(\.name) == ["sofa"])
    #expect(r.fake.requests.count == 2)
    #expect(r.fake.requests.last?.prompt.contains("items more than 8 items") == true)
  }

  @Test func twoAnswersOutOfLimitsEndInThePlainFailedState() async {
    let r = Rig(steps: [.answer(Self.photoRows(9), source: .inCloud), .answer(Self.photoRows(12), source: .inCloud)])
    guard case let .success(p) = r.app.addPhoto(data: AppModel.walkthroughRoomPhoto(), roomId: r.living.id) else { Issue.record("no photo"); return }
    r.cloudOn()
    guard case .failed = await r.app.readCrop(photoId: p.id, roomId: r.living.id, crop: r.app.makeCrop(photoId: p.id, crop: .whole)!) else { Issue.record("expected the failed state"); return }
    #expect(r.fake.requests.count == 2)
    #expect(r.app.items.isEmpty)
  }

  @Test func aPriceAboveItsLimitIsRefusedWhole() async {
    let bad = Rig.json(["estimates": [["n": 1, "low": 100, "high": 300_000]]])
    let good = Rig.json(["estimates": [["n": 1, "low": 100, "high": 300]]])
    let r = Rig(steps: [.answer(bad, source: .onDevice), .answer(good, source: .onDevice)])
    let item = r.add("Toaster", category: "appliances")
    guard case let .applied(kept, _, _, _) = await r.app.suggestPrices(itemIds: [item.id]) else { Issue.record("not applied"); return }
    #expect(kept == 1 && r.app.item(item.id)?.estHighMinor == 30000)
    #expect(r.fake.requests.last?.prompt.contains("high above 200000") == true)
  }

  @Test func aToolRowOutOfItsLimitIsRejectedAndTheGuidedAskRuns() async {
    let args = Rig.json(["name": "chair", "qty": 5000, "cat": "furniture", "age_years": NSNull(), "room": NSNull()])
    let good = AITests.lines([["name": "chair", "qty": 2, "cat": "furniture", "age_years": NSNull(), "room": NSNull()]])
    let r = Rig(steps: [.callTools(args, then: "done", source: .onDevice), .answer(good, source: .onDevice)])
    guard case let .added(rows, _, _, _) = await r.app.submitLine("2 chairs", roomId: r.living.id) else { Issue.record("no rows"); return }
    #expect(rows.map(\.qty) == [2])
    #expect(r.fake.requests.count == 2)
  }

  @Test func missingNullableFieldsBecomeNullAtEveryLevel() throws {
    let schema = try JSONValue(json: #"{"type":"object","required":["items"],"properties":{"items":{"type":"array","items":{"type":"object","required":["a","b"],"properties":{"a":{},"b":{}}}}}}"#)
    let filled = AnswerBounds.withNulls(try JSONValue(json: #"{"items":[{"a":1}]}"#), schema: schema)
    #expect(filled == (try JSONValue(json: #"{"items":[{"a":1,"b":null}]}"#)))
  }
}
