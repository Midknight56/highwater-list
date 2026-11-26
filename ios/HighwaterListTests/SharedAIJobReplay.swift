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
    let kind = try #require(f.input["job"]?.stringValue)
    let feature = isBooklet ? "F4_booklet" : "F8_price"
    let key = isBooklet ? ModelLists.heavyKey : ModelLists.lightKey
    let backend = FakeBackend(try f.answers.map { try $0.step() }, availability: .deviceNotEligible)
    let signal = AIFlags(online: true, cloudOn: true)
    let clock = FakeClock()
    let store = MemoryJobStore()
    // AppModel's production config uses the full allow list. Supply the fixture's fetched list to both layers.
    let config = KitConfig(defaults: [:], allowList: Set(ModelLists.allow(shared: Rig.sharedURL)),
                           source: DictionaryConfigSource([key: models.joined(separator: ",")]),
                           store: UserDefaultsStore(UserDefaults(suiteName: "hw-replay-\(UUID())")!))
    try #require(config.modelList(key) == models)
    let ai = AIService(backend: backend, flags: signal, config: config, shared: Rig.sharedURL, clock: clock)
    let queue = CloudQueue(store: store, policy: AppModel.queuePolicy, clock: clock, signal: signal, cloudSwitch: signal,
                           deviceId: "phone", models: { _ in config.modelList(key) }, hasStandingYes: { _ in true }, random: { 0 })
    let pdf = isBooklet ? try Data(contentsOf: Rig.sharedURL.appending(path: "fixtures/walkthrough/policy-wording.pdf")) : Data()
    // The production handlers forward AIFailure.asError from AIService to the queue.
    await queue.register(kind: kind) { _, _ in
      if isBooklet {
        switch await ai.readBookletPart(pageMap: "[1,2,3]", pdf: pdf) {
        case let .failure(error): throw error.asError
        case .success: return "read"
        }
      }
      switch await ai.prices(rows: [(1, "kettle", "appliances")], country: "United States", currency: "USD", places: 2, cloud: true) {
      case let .failure(error): throw error.asError
      case let .success(prices):
        return await MainActor.run { Rig.json(prices.ranges.map { ["n": $0.key, "range": $0.value] }) }
      }
    }

    try await queue.enqueue(kind: kind, feature: feature, payload: "{}")
    try await queue.runDue()
    var job = try #require(await store.all().first)
    let expectedState = try #require(f.expect["state"]?.stringValue)
    if isBooklet {
      let expectedDelay = try #require(f.expect["next_try_after_ms"]?.numberValue)
      let prefix = try #require(f.expect["words"]?.stringValue)
      let delay = Int((job.nextTryAt.timeIntervalSince(clock.now()) * 1000).rounded())
      let words = Rig().app.jobState(job)
      #expect(job.status.rawValue == expectedState)
      #expect(Double(delay) == expectedDelay, "next retry in \(delay) ms")
      #expect(words == "\(prefix) \(Dates.clock(job.nextTryAt)).")
      return
    }

    #expect(job.status == .waiting)
    #expect(job.attempts == 1)
    #expect(job.modelIndex == 0)
    #expect((15...20).contains(job.nextTryAt.timeIntervalSince(clock.now())))
    for _ in 0..<2 where job.isLive {
      clock.advance(job.nextTryAt.timeIntervalSince(clock.now()))
      try await queue.runDue()
      job = try #require(await store.all().first)
    }
    #expect(job.status.rawValue == expectedState)
    #expect(Double(job.modelIndex) == f.expect["model_index"]?.numberValue)
    #expect(backend.requests.compactMap { $0.route.cloudModel } == [models[0], models[0], models[1]])
    let answer = try JSONValue(json: #require(f.answers.last?.text))
    let estimates = try #require(answer["estimates"]?.arrayValue)
    let expectedRanges = try estimates.map { entry in
      let n = try #require(entry["n"])
      let low = try #require(entry["low"]?.numberValue)
      let high = try #require(entry["high"]?.numberValue)
      return JSONValue.object(["n": n, "range": .array([.number(low * 100), .number(high * 100)])])
    }
    let ranges = try job.result.map { try JSONValue(json: $0) }
    #expect(ranges == .array(expectedRanges))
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
