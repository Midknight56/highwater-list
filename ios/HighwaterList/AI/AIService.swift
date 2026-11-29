import Foundation
import FoundationModels
import HighwaterLogic
import HybridKit
import Observation
#if DEBUG
import HybridKitTesting
#endif

/// The signal and the cloud switch the router reads at call time. The app sets them; a lock keeps them safe to read
/// from the router's tasks.
final class AIFlags: SignalSource, CloudSwitch, @unchecked Sendable {
  private let lock = NSLock()
  private var onlineValue: Bool
  private var cloudValue: Bool

  init(online: Bool = true, cloudOn: Bool = false) {
    onlineValue = online
    cloudValue = cloudOn
  }

  var isOnline: Bool { lock.withLock { onlineValue } }
  var isCloudOn: Bool { lock.withLock { cloudValue } }

  func set(online: Bool? = nil, cloudOn: Bool? = nil) {
    lock.withLock {
      if let online { onlineValue = online }
      if let cloudOn { cloudValue = cloudOn }
    }
  }
}

/// What a model call gave back, and who wrote it.
struct Sourced<V> {
  var value: V
  var source: AnswerSource
  var model: String?
  /// False when the SDK named no side: the kit says cloud, and the screen shows "Source not reported" (R40).
  var reported = true
}

/// Why a call gave nothing the screen can use. It keeps the kit's `FailureKind`, so a queue handler can rethrow it.
struct AIFailure: Error, Equatable {
  var kind: FailureKind
  var detail: String

  init(_ kind: FailureKind, detail: String = "") {
    self.kind = kind
    self.detail = detail
  }

  static let missing = AIFailure(.deviceMissing)
  static let waitingForCloud = AIFailure(.rateLimited)
  static let offline = AIFailure(.offline)
  static let cloudOff = AIFailure(.cloudOff)
  static let badOutput = AIFailure(.badOutput)

  var isWaitingForCloud: Bool { kind == .rateLimited }
  var isModelMissing: Bool { kind == .deviceMissing || kind == .modeForbidden }
  var asError: HybridError { HybridError(kind, detail) }
}

/// The busy line for one operation. Task-local scope keeps overlapping calls on their own lines.
@MainActor @Observable
final class CredentialWaitStatus {
  @TaskLocal static var current: CredentialWaitStatus?
  private(set) var words: String?

  func show(signedIn: Bool) {
    guard !Task.isCancelled else { return }
    words = signedIn ? S.t("wait.credentials_cloud") : S.t("wait.credentials_sign_in")
  }

  func clear() { words = nil }

  func run<T>(_ operation: () async throws -> T) async rethrows -> T {
    defer { clear() }
    return try await Self.$current.withValue(self) { try await operation() }
  }
}

/// Every model call of the app, through the kit's hybrid router and nothing else (contest FAQ). Each call builds a
/// `FeatureSpec` with its mode, runs the router, and applies the plain code check before any answer is shown.
@MainActor
final class AIService {
  let backend: any ModelBackend
  let flags: AIFlags
  let config: KitConfig
  let router: HybridRouter
  let ledger: Ledger
  let prompts: Prompts
  let bounds: AnswerBounds
  private let lineMeasurement: NSRegularExpression?
  private let lineEmptyName: NSRegularExpression?
  private let deviceLineRules: AIChecks.DeviceLineRules?
  let counter = ToolCallCounter()
  let stop: [String]
  let builtinReminders: [String: [AIChecks.BuiltinReminder]]
  /// Cloud models from Remote Config, kept to the allow list (`ModelLists`).
  var heavy: [String] { config.modelList(ModelLists.heavyKey) }
  var light: [String] { config.modelList(ModelLists.lightKey) }
  /// Each cloud model once, light first: the two lists may share names.
  var modelNames: [String] {
    var seen = Set<String>()
    return (light + heavy).filter { seen.insert($0).inserted }
  }
  #if DEBUG
  /// When on, a scripted answer is pushed before each call (screens and tests run with `-fakeModel`).
  var autoScript = false
  var demoBookletQuota: FakeBackend.Step?
  #endif
  var photoRowsMax = 8

  init(backend: any ModelBackend, flags: AIFlags, config: KitConfig, shared: URL, ledger: Ledger = Ledger(), clock: any HybridKit.Clock = SystemClock(),
       credentialClock: any HybridKit.Clock = SystemClock(), currentUid: @escaping @MainActor @Sendable () -> String? = { nil }) {
    self.backend = backend
    self.flags = flags
    self.config = config
    self.ledger = ledger
    prompts = Prompts(shared: shared)
    bounds = AnswerBounds(guards: Schemas.load(shared: shared))
    lineMeasurement = AIChecks.measurementPattern(shared: shared)
    lineEmptyName = AIChecks.emptyNamePattern(shared: shared)
    deviceLineRules = AIChecks.DeviceLineRules.load(shared: shared)
    router = HybridRouter(backend: backend, signal: flags, cloudSwitch: flags, ledger: ledger, clock: clock, toolCounter: counter,
                          credentialClock: credentialClock, onCredentialWait: { _ in
                            await CredentialWaitStatus.current?.show(signedIn: currentUid() != nil)
                          })
    let stopFile = (try? JSONSerialization.jsonObject(with: Data(contentsOf: shared.appending(path: "tables/stop_words.json")))) as? [String: Any]
    stop = (stopFile?["photo_stop"] as? [String]) ?? []
    let reminders = (try? JSONSerialization.jsonObject(with: Data(contentsOf: shared.appending(path: "tables/room_reminders.json")))) as? [String: Any]
    var table: [String: [AIChecks.BuiltinReminder]] = [:]
    for (kind, list) in (reminders?["rooms"] as? [String: Any]) ?? [:] {
      if let data = try? JSONSerialization.data(withJSONObject: list),
         let rows = try? JSONDecoder().decode([AIChecks.BuiltinReminder].self, from: data) { table[kind] = rows }
    }
    builtinReminders = table
  }

  var gate: ModelGate { router.gate }

  /// The built in reminders for a room kind.
  func builtin(for kind: String) -> [AIChecks.BuiltinReminder] { builtinReminders[kind] ?? builtinReminders["other"] ?? [] }

  // MARK: Specs

  /// F2, F3, F6, F7: device only until the person said yes to text sends, then device first with the cloud behind it.
  func textSpec(_ id: String, cloudText: Bool) -> FeatureSpec {
    FeatureSpec(id: id, mode: cloudText ? .preferOnDevice : .onlyOnDevice, allowedModes: [.onlyOnDevice, .preferOnDevice], cloudModels: light)
  }

  #if DEBUG
  private func script(_ steps: [FakeBackend.Step]) {
    guard autoScript, let fake = backend as? FakeBackend else { return }
    for s in steps { fake.push(s) }
  }
  #endif

  // MARK: F2 typed line

  struct LineOutcome {
    var rows: [AIChecks.CheckedLine]
    var source: AnswerSource
    var reported = true
    var model: String?
    /// Rows that passed the schema and failed a content check. They are shown, never dropped unseen.
    var left: [AIChecks.LeftRow]
    var dropped: Int { left.count }
    /// The plain code row when no model gave a usable answer (the whole line is kept as `original_words`).
    var plain: AIChecks.PlainRow?
    var failure: AIFailure?
  }

  func readLine(_ line: String, rooms: [AIChecks.RoomRef], cloudText: Bool, request: Prompts.Line? = nil) async -> LineOutcome {
    let plain = { (why: AIFailure?) in
      LineOutcome(rows: [], source: .byApp, model: nil, left: [], plain: AIChecks.plainRow(line), failure: why)
    }
    if !gate.isReady && !cloudText { return plain(.missing) }
    let request = request ?? prompts.line(line, roomNames: rooms.map(\.name))
    let spec = textSpec("F2_line", cloudText: cloudText)
    let sink = ProposalSink(bounds: bounds)
    let emptyName = lineEmptyName
    let tool = AddItemTool(line: line, rooms: rooms, sink: sink, counter: counter, emptyName: emptyName)
    #if DEBUG
    script(DemoScript.f2(line: line, invented: Launch.demoLeftOut))
    #endif
    // The proven iPhone route: the device model calls add_item once for each item.
    let first = await router.run(spec, prompt: request.tool, tools: [tool])
    CredentialWaitStatus.current?.clear()
    var source = first.answer?.source ?? .byApp
    var reported = first.answer?.sourceReported ?? true
    var model = first.answer?.modelName
    var rows = await sink.rows
    var left = await sink.left
    let taken = await sink.taken
    let hadInvalidRow = await sink.hadInvalidRow
    var emptySuccess = false
    var needsQtyReview = false
    var failure: AIFailure?
    if case let .failed(kind, _) = first { failure = AIFailure(kind) }
    // The tool ended the read after repeated refusals: a bad answer, so the guided ask below still runs.
    if failure != nil, await sink.refusals >= ProposalSink.refusalLimit { failure = .badOutput }
    let measurement = lineMeasurement
    // Too many rows in all breaks a limit too: the whole tool answer is refused and the guided ask below runs.
    if case .fail = bounds.check(json: ProposalSink.json(taken), "f2_line_items.schema.json") {
      rows = []
      left = []
      failure = .badOutput
    } else {
      emptySuccess = first.answer != nil && !taken.isEmpty && rows.isEmpty && left.isEmpty && !hadInvalidRow
      if source == .onDevice, let rules = deviceLineRules {
        if rules.reportsNoLoss(line) {
          // The tool pass must have produced structured rows before it can settle the read.
          emptySuccess = !hadInvalidRow && (!taken.isEmpty || !left.isEmpty)
          rows = []
          left = []
        } else {
          let lossWords = rows.filter { rules.isLossWord($0.row.name) }
          rows.removeAll { rules.isLossWord($0.row.name) }
          left.removeAll { rules.isLossWord($0.name) }
          if !lossWords.isEmpty && rows.isEmpty && left.isEmpty && !hadInvalidRow { emptySuccess = true }
          for index in left.indices {
            let row = left[index]
            guard row.why == .age || row.why == .qty,
                  rules.hasConflictingCount(line: line, name: row.name, qty: row.qty) else { continue }
            left[index].why = .qty
            needsQtyReview = true
          }
          rows.removeAll { checked in
            let row = checked.row
            guard rules.hasConflictingCount(line: line, name: row.name, qty: row.qty) else { return false }
            left.append(.init(name: row.name, qty: row.qty, ageYears: row.ageYears, why: .qty))
            needsQtyReview = true
            return true
          }
        }
      }
      if let measurement {
        rows = AIChecks.joinMeasurements(line: line, rows: rows, left: &left, matching: measurement)
      }
    }
    if rows.isEmpty, !emptySuccess, !needsQtyReview, failure == nil || failure == .badOutput {
      // No row accepted: ask once more with guided generation (5c F2).
      let bounds = bounds
      let deviceRules = deviceLineRules
      let check: @Sendable ([AIChecks.LineRow], AIChecks.DeviceLineRules?) -> AIChecks.F2Result = { items, rules in
        AIChecks.checkF2(line: line, items: items, rooms: rooms, measurement: measurement, emptyName: emptyName, deviceRules: rules)
      }
      let second = await router.run(spec, prompt: request.guided, generating: LineItemsAnswer.self) { answer in
        bounds.check(answer, "f2_line_items.schema.json").then({
          let items = answer.items.map(Self.lineRow)
          if case .ok = check(items, nil) { return .pass }
          // The guided check runs before the router returns the reported source.
          if let deviceRules, case .ok = check(items, deviceRules) { return .pass }
          return .fail(rule: "use only words, counts and ages the line states")
        }())
      }
      CredentialWaitStatus.current?.clear()
      switch second {
      case let .answer(a):
        let checked = check(a.value.items.map(Self.lineRow), a.source == .onDevice ? deviceRules : nil)
        guard case let .ok(good, _, omitted) = checked else { return plain(.badOutput) }
        rows = good
        emptySuccess = good.isEmpty && omitted.isEmpty
        needsQtyReview = good.isEmpty && !omitted.isEmpty
        // What the tool pass refused stays listed beside what the guided answer left out.
        for r in omitted where !left.contains(r) { left.append(r) }
        source = a.source
        reported = a.sourceReported
        model = a.modelName
        failure = nil
      case let .failed(kind, _):
        failure = AIFailure(kind)
      }
    }
    if rows.isEmpty, !emptySuccess, !needsQtyReview { return plain(failure ?? .badOutput) }
    if emptySuccess { left = [] }
    return LineOutcome(rows: rows, source: source, reported: reported, model: model, left: left, plain: nil, failure: nil)
  }

  nonisolated static func lineRow(_ a: LineRowAnswer) -> AIChecks.LineRow {
    AIChecks.LineRow(name: a.name, qty: a.qty, cat: a.cat, ageYears: a.age_years, room: a.room)
  }

  // MARK: F3 damage note

  func writeNote(name: String, state: String?, words: String, cloudText: Bool) async -> Result<Sourced<String>, AIFailure> {
    if !gate.isReady && !cloudText { return .failure(.missing) }
    #if DEBUG
    script(DemoScript.f3(name: name, state: state, words: words))
    #endif
    let rules = prompts.noteRules
    let out = await router.run(textSpec("F3_note", cloudText: cloudText), prompt: prompts.f3(name: name, state: state, words: words)) { text in
      switch AIChecks.checkF3Candidate(plainAnswer(text), notes: words, itemName: name, rules: rules) {
      case .ok: .pass
      case .failed("damage"): .fail(rule: "do not add a claim about damage")
      case let .failed(rule): .fail(rule: "the note broke the \(rule) rule")
      }
    }
    switch out {
    case let .answer(a):
      if case let .ok(clean) = AIChecks.checkF3(plainAnswer(a.value), notes: words, itemName: name, rules: rules, deviceContext: a.source == .onDevice) { return .success(Sourced(value: clean, source: a.source, model: a.modelName, reported: a.sourceReported)) }
      return .failure(.badOutput)
    case let .failed(kind, _): return .failure(AIFailure(kind))
    }
  }

  // MARK: F6 cover letter

  func writeLetterOpening(cause: String, cloudText: Bool) async -> Result<Sourced<String>, AIFailure> {
    if !gate.isReady && !cloudText { return .failure(.missing) }
    guard let rules = prompts.openingRules, let prompt = prompts.f6(cause: cause) else { return .failure(.badOutput) }
    #if DEBUG
    script(DemoScript.f6(prompt: prompt))
    #endif
    let out = await router.run(textSpec("F6_letter", cloudText: cloudText), prompt: prompt) { text in
      switch rules.checkLetterOpening(text, cause: cause) {
      case .ok: .pass
      case let .rejected(reason): .reject(reason: reason, rule: "return only the requested opening sentence")
      }
    }
    switch out {
    case let .answer(a):
      return .success(Sourced(value: a.value.trimmingCharacters(in: .whitespacesAndNewlines),
                              source: a.source, model: a.modelName, reported: a.sourceReported))
    case let .failed(kind, _): return .failure(AIFailure(kind))
    }
  }

  // MARK: F7 what else was here

  struct Pills {
    var pills: [AIChecks.Pill]
    var source: AnswerSource?
    var model: String?
    var reported = true
  }

  func suggest(roomKind: String, onList: [String], shown: [String], cloudText: Bool) async -> Pills {
    let table = builtin(for: roomKind)
    if !gate.isReady && !cloudText {
      return Pills(pills: AIChecks.builtinPills(onList: onList, shown: shown, builtin: table), source: nil, model: nil)
    }
    #if DEBUG
    script(DemoScript.f7(builtin: table, onList: onList, shown: shown))
    #endif
    let out = await router.run(textSpec("F7_room", cloudText: cloudText), prompt: prompts.f7(roomKind: roomKind, names: onList.suffix(40).map { String($0.prefix(30)) }),
                               generating: RoomPromptsAnswer.self)
    switch out {
    case let .answer(a):
      let pills = AIChecks.checkF7(a.value.suggestions, onList: onList, shown: shown, builtin: table)
      return Pills(pills: pills, source: a.source, model: a.modelName, reported: a.sourceReported)
    case .failed:
      return Pills(pills: AIChecks.builtinPills(onList: onList, shown: shown, builtin: table), source: nil, model: nil)
    }
  }

  // MARK: F8 price ranges

  struct PriceRows {
    var ranges: [Int: [Int]]
    var noPrice: [Int]
    var source: AnswerSource
    var reported = true
    var model: String?
  }

  /// `rows` are `n|name|category` lines with `n` from 1. A cloud batch is up to 20 rows, a device batch 5.
  func priceRanges(rows: [(n: Int, name: String, category: String)], country: String?, currency: String, places: Int,
                   cloud: Bool, queuedModel: String? = nil) async -> Result<PriceRows, AIFailure> {
    // Each queued attempt uses the model selected by the queue so it can count 429s for that model.
    let mode: InferenceMode = queuedModel != nil ? .onlyInCloud : (cloud ? .preferInCloud : .onlyOnDevice)
    let spec = FeatureSpec(id: "F8_price", mode: mode,
                           allowedModes: queuedModel == nil ? [.onlyOnDevice, .preferInCloud] : [.onlyInCloud],
                           cloudModels: queuedModel.map { [$0] } ?? light)
    if !cloud && !gate.isReady { return .failure(.missing) }
    let limit = cloud ? 20 : 5
    var ranges: [Int: [Int]] = [:]
    var noPrice: [Int] = []
    var last: (AnswerSource, String?) = (.onDevice, nil)
    var reported = true
    for chunk in stride(from: 0, to: rows.count, by: limit).map({ Array(rows[$0..<min($0 + limit, rows.count)]) }) {
      // A cloud batch of 20 that falls back to the device is split into batches of 5 by the caller (5c F8).
      let sent = chunk.map(\.n)
      let lines = chunk.map { "\($0.n)|\($0.name)|\($0.category)" }
      #if DEBUG
      script(DemoScript.f8(rows: chunk, source: cloud ? .inCloud : .onDevice))
      #endif
      let bounds = bounds
      let out = await router.run(spec, prompt: prompts.f8(country: country, currency: currency, rows: lines), generating: PricesAnswer.self) { answer in
        if case let .fail(rule) = bounds.check(answer, "f8_prices.schema.json") { return .fail(rule: rule) }
        let entries = answer.estimates.map { AIChecks.PriceEntry(n: $0.n, low: $0.low, high: $0.high) }
        if case .ids = AIChecks.checkF8(sent: sent, estimates: entries, places: places) { return .fail(rule: "give one entry for each item, with the same n") }
        return .pass
      }
      CredentialWaitStatus.current?.clear()
      switch out {
      case let .answer(a):
        let entries = a.value.estimates.map { AIChecks.PriceEntry(n: $0.n, low: $0.low, high: $0.high) }
        if case let .ok(r, none) = AIChecks.checkF8(sent: sent, estimates: entries, places: places) {
          ranges.merge(r) { $1 }
          noPrice += none
        }
        last = (a.source, a.modelName)
        reported = reported && a.sourceReported
      case let .failed(kind, detail): return .failure(AIFailure(kind, detail: queuedModel == nil ? "" : detail))
      }
    }
    return .success(PriceRows(ranges: ranges, noPrice: noPrice, source: last.0, reported: reported, model: last.1))
  }

  // MARK: F1 photo to rows (iPhone: cloud only, for one reviewed crop)

  func readPhotoCrop(roomKind: String, crop: Data, cloudAllowed: Bool) async -> Result<Sourced<[AIChecks.PhotoRow]>, AIFailure> {
    if !cloudAllowed { return .failure(.cloudOff) }
    let spec = FeatureSpec(id: "F1_photo", mode: .onlyInCloud, cloudModels: light)
    #if DEBUG
    script(DemoScript.f1(roomKind: roomKind))
    #endif
    let bounds = bounds
    let out = await router.run(spec, prompt: prompts.f1(max: photoRowsMax, roomKind: roomKind), files: [FilePart(mimeType: "image/jpeg", data: crop)],
                               generating: PhotoItemsAnswer.self) {
      bounds.check($0, "f1_photo_items.schema.json")
    }
    switch out {
    case let .answer(a):
      let rows = a.value.items.map { AIChecks.PhotoRow(name: $0.name, qty: $0.qty, cat: $0.cat) }
      return .success(Sourced(value: AIChecks.checkF1(rows, stop: stop, max: photoRowsMax), source: a.source, model: a.modelName))
    case let .failed(kind, _): return .failure(AIFailure(kind))
    }
  }

  // MARK: F4 booklet part (cloud only, as a job)

  struct BookletRead {
    var cards: [RuleCardAnswer]
    var moreMayRemain: Bool
    var model: String?
  }

  func readBookletPart(pageMap: String, pdf: Data, model: String) async -> Result<BookletRead, AIFailure> {
    let spec = FeatureSpec(id: "F4_booklet", mode: .onlyInCloud, cloudModels: [model])
    #if DEBUG
    script(demoBookletQuota.map { [$0] } ?? DemoScript.f4())
    #endif
    let bounds = bounds
    let out = await router.run(spec, prompt: prompts.f4(pageMap: pageMap), files: [FilePart(mimeType: "application/pdf", data: pdf)],
                               generating: RuleCardsAnswer.self) {
      bounds.check($0, "f4_rule_cards.schema.json")
    }
    CredentialWaitStatus.current?.clear()
    switch out {
    case let .answer(a): return .success(BookletRead(cards: a.value.cards, moreMayRemain: a.value.more_possible, model: a.modelName))
    case let .failed(kind, detail): return .failure(AIFailure(kind, detail: detail))
    }
  }

  // MARK: S20 try it

  nonisolated static let modelTestFeature = "model_test"

  /// A full sentence request, ONLY_ON_DEVICE, never to the cloud (a one word request drifted 3 times in 10).
  func tryDevice() async -> Result<(text: String, ms: Int, source: AnswerSource, model: String?, reported: Bool), AIFailure> {
    let spec = FeatureSpec(id: Self.modelTestFeature, mode: .onlyOnDevice)
    #if DEBUG
    let answer = Launch.markedAnswer ? "1. **Circle**" : "A kettle, a toaster and a set of plates are three things people keep in a kitchen."
    script([.answer(answer, source: .onDevice)])
    #endif
    let out = await router.run(spec, prompt: S.t("gate.test_prompt"))
    switch out {
    case let .answer(a): return .success((a.value, a.milliseconds, a.source, a.modelName, a.sourceReported))
    case let .failed(kind, _): return .failure(AIFailure(kind))
    }
  }

  func tryCloud() async -> Result<(text: String, ms: Int, source: AnswerSource, model: String?, reported: Bool), AIFailure> {
    let spec = FeatureSpec(id: Self.modelTestFeature, mode: .onlyInCloud, cloudModels: light)
    #if DEBUG
    script([.answer("A kettle, a toaster and a set of plates are three things people keep in a kitchen.", source: .inCloud, model: light.first)])
    #endif
    let out = await router.run(spec, prompt: S.t("gate.test_prompt"))
    switch out {
    case let .answer(a): return .success((a.value, a.milliseconds, a.source, a.modelName, a.sourceReported))
    case let .failed(kind, _): return .failure(AIFailure(kind))
    }
  }
}
