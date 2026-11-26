import Foundation
import HighwaterLogic
import HybridKit
import HybridKitTesting
import Testing
@testable import Highwater_List

@MainActor
enum SharedAIJobReplay {
  static func quota(_ f: AIReplayFixture, isBooklet: Bool) async throws {
    let models = try #require(f.input["list"]?.arrayValue).map { try #require($0.stringValue) }
    let key = isBooklet ? ModelLists.heavyKey : ModelLists.lightKey
    let clock = FakeClock()
    let config = DictionaryConfigSource([key: models.joined(separator: ",")])
    let r = Rig(steps: try f.answers.map { try $0.step() }, availability: .deviceNotEligible,
                configSource: config, clock: clock)
    r.cloudOn()
    try #require(r.app.config.modelList(key) == models)
    let expectedState = try #require(f.expect["state"]?.stringValue)
    if isBooklet {
      let draft = try r.app.analyzeBooklet(url: PolicyExportTests.booklet).get()
      await r.app.sendBooklet(draft, request: r.app.bookletRequest(draft))
      let job = try #require(r.app.jobs.first)
      let expectedDelay = try #require(f.expect["next_try_after_ms"]?.numberValue)
      let prefix = try #require(f.expect["words"]?.stringValue)
      let delay = Int((job.nextTryAt.timeIntervalSince(clock.now()) * 1000).rounded())
      #expect(job.status.rawValue == expectedState)
      #expect(Double(delay) == expectedDelay, "next retry in \(delay) ms")
      #expect(r.app.jobState(job) == "\(prefix) \(Dates.nextTry(job.nextTryAt)).")
      let reopened = FileJobStore(url: r.folder.appending(path: "jobs.json"))
      let saved = try #require(await reopened.all().first)
      #expect(saved.status == .waitingQuota)
      #expect(abs(saved.nextTryAt.timeIntervalSince(job.nextTryAt)) < 0.0011)
      clock.advance(expectedDelay / 1000 - 1)
      await r.app.runQueue()
      #expect(r.fake.requests.count == 1)
      return
    }

    let item = r.add("kettle", category: "appliances")
    await r.app.queuePrices(itemIds: [item.id], request: r.app.sendRequest(feature: "F8_price", text: item.name))
    var job = try #require(r.app.jobs.first)
    #expect(job.status == .waiting)
    #expect(job.attempts == 1)
    #expect(job.modelIndex == 0)
    #expect((15...20).contains(job.nextTryAt.timeIntervalSince(clock.now())))
    clock.advance(job.nextTryAt.timeIntervalSince(clock.now()))
    await r.app.runQueue()
    job = try #require(r.app.jobs.first)
    #expect(job.status == .waiting)
    #expect(job.attempts == 2)
    #expect(job.modelIndex == 1)
    clock.advance(job.nextTryAt.timeIntervalSince(clock.now()))
    await r.app.runQueue()
    job = try #require(r.app.jobs.first)
    #expect(job.status.rawValue == expectedState)
    #expect(Double(job.modelIndex) == f.expect["model_index"]?.numberValue)
    #expect(r.fake.requests.compactMap { $0.route.cloudModel } == [models[0], models[0], models[1]])
    await r.app.applyFinishedJobs()
    let answer = try JSONValue(json: #require(f.answers.last?.text))
    let estimate = try #require(answer["estimates"]?.arrayValue?.first)
    let priced = try #require(r.app.item(item.id))
    #expect(priced.priceState == .estimate)
    #expect(priced.estLowMinor.map(Double.init) == estimate["low"]?.numberValue.map { $0 * 100 })
    #expect(priced.estHighMinor.map(Double.init) == estimate["high"]?.numberValue.map { $0 * 100 })
  }

  static func stalePrices(_ f: AIReplayFixture) async throws {
    let rows = try #require(f.input["rows"]?.arrayValue)
    let currency = try #require(f.input["currency"]?.stringValue)
    let country = try #require(f.input["country"]?.stringValue)
    let rename = try #require(f.input["before_answer"]?["rename"]?.numberValue)
    let delete = try #require(f.input["before_answer"]?["delete"]?.numberValue)
    let steps = try f.answers.map { try $0.step() }
    let r = Rig(steps: steps, availability: .deviceNotEligible, online: false, claim: false)
    #expect(r.app.startClaim(lossDate: "2026-10-28", cause: "hurricane", currency: currency, places: 2, home: "house"))
    var claim = try #require(r.app.claim)
    claim.country = country
    #expect(r.app.commit([("claim", AppModel.claimId, claim)]))
    r.cloudOn(text: ["F8_price"])
    var ids: [Double: String] = [:]
    var ordered: [String] = []
    for row in rows {
      let n = try #require(row["n"]?.numberValue)
      let name = try #require(row["name"]?.stringValue)
      let qty = try #require(row["qty"]?.numberValue)
      let item = r.add(name, qty: Int(qty), category: "appliances")
      ids[n] = item.id
      ordered.append(item.id)
    }
    let request = r.app.sendRequest(feature: "F8_price", text: r.app.items.map(\.name).joined(separator: ", "))
    await r.app.queuePrices(itemIds: ordered, request: request)
    #expect(r.fake.requests.isEmpty)
    let renamedID = try #require(ids[rename])
    var renamed = try #require(r.app.item(renamedID))
    renamed.name = "big \(renamed.name)"
    #expect(r.app.saveItem(renamed))
    let deletedID = try #require(ids[delete])
    let deleted = try #require(r.app.item(deletedID))
    r.app.deleteItem(deleted)

    r.app.setOnline(true)
    await r.app.runQueue()
    await r.app.applyFinishedJobs()
    let job = try #require(r.app.jobs.first)
    #expect(job.status == .done)
    let priced = ids.keys.sorted().filter { n in ids[n].flatMap(r.app.item)?.priceState == .estimate }
    #expect(priced == f.expect["priced"]?.arrayValue?.compactMap(\.numberValue))
    #expect(r.app.item(renamedID)?.priceState == PriceState.none)
    #expect(r.app.item(deleted.id) == nil)
    let text = try #require(f.answers.first?.text)
    let estimates = try #require(JSONValue(json: text)["estimates"]?.arrayValue)
    for n in priced {
      let estimate = try #require(estimates.first { $0["n"]?.numberValue == n })
      let item = try #require(ids[n].flatMap(r.app.item))
      #expect(item.estLowMinor.map(Double.init) == estimate["low"]?.numberValue.map { $0 * 100 })
      #expect(item.estHighMinor.map(Double.init) == estimate["high"]?.numberValue.map { $0 * 100 })
    }
    // Android and iPhone show these words when the direct price screen skips changed rows.
    let skipped = estimates.count - priced.count
    #expect(PricesScreen.appliedWords(kept: priced.count, noPrice: 0, changed: skipped) == f.expect["words"]?.stringValue)
  }
}
