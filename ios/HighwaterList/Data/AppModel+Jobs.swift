import Foundation
import HighwaterLogic
import HybridKit

/// The cloud jobs of S22: the booklet read and price ranges that had to wait for signal or quota. The kit's queue
/// runs them one at a time; this store keeps them on the device so they survive a restart.
actor FileJobStore: JobStore {
  enum StoreError: Error, Equatable {
    /// The file is there but could not be read: nothing is written over it until it reads.
    case unreadable(String)
  }

  private let url: URL
  private var jobs: [String: CloudJob] = [:]
  private var quotaDelays: [String: TimeInterval] = [:]
  private(set) var loadError: String?

  private static let fractionalDate = Date.ISO8601FormatStyle(includingFractionalSeconds: true)

  init(url: URL) {
    self.url = url
    (jobs, loadError) = Self.read(url)
  }

  /// Reads the file again (the Try again button). A damaged file is copied beside itself once and kept as it is.
  func load() {
    (jobs, loadError) = Self.read(url)
    quotaDelays.removeAll()
  }

  private static func read(_ url: URL) -> ([String: CloudJob], String?) {
    guard FileManager.default.fileExists(atPath: url.path) else { return ([:], nil) }
    do {
      let decoder = JSONDecoder()
      decoder.dateDecodingStrategy = .custom { decoder in
        let value = try decoder.singleValueContainer().decode(String.self)
        if let date = try? fractionalDate.parse(value) { return date }
        return try Date.ISO8601FormatStyle().parse(value)
      }
      let list = try decoder.decode([CloudJob].self, from: Data(contentsOf: url))
      return (Dictionary(list.map { ($0.id, $0) }, uniquingKeysWith: { _, last in last }), nil)
    } catch {
      let copy = url.appendingPathExtension("damaged")
      if !FileManager.default.fileExists(atPath: copy.path) { try? FileManager.default.copyItem(at: url, to: copy) }
      return ([:], String(describing: error))
    }
  }

  func all() -> [CloudJob] { jobs.values.sorted { $0.createdAt < $1.createdAt } }

  /// Keep the server delay for the current claim. The kit decides when the list is spent and otherwise uses its own backoff.
  func rememberQuotaDelay(_ delay: TimeInterval, for job: CloudJob) {
    guard let current = jobs[job.id], current.status == .running, current.claimUntil == job.claimUntil else { return }
    quotaDelays[job.id] = delay
  }

  func save(_ job: CloudJob) throws {
    if let loadError { throw StoreError.unreadable(loadError) }
    var job = job
    if let delay = quotaDelays.removeValue(forKey: job.id), job.status == .waitingQuota {
      job.nextTryAt = job.updatedAt.addingTimeInterval(delay)
    }
    jobs[job.id] = job
    try persist()
  }

  func claim(id: String, by device: String, now: Date, until: Date) throws -> Bool {
    if let loadError { throw StoreError.unreadable(loadError) }
    guard var j = jobs[id], j.isLive, j.claimUntil.map({ $0 < now }) ?? true || j.claimedBy == device else { return false }
    j.status = .running
    j.claimedBy = device
    j.claimUntil = until
    quotaDelays.removeValue(forKey: id)
    jobs[id] = j
    try persist()
    return true
  }

  /// Delete my data: the queue and its damaged copy go, even when the file did not read.
  func clearLocal() {
    jobs = [:]
    quotaDelays.removeAll()
    loadError = nil
    try? FileManager.default.removeItem(at: url)
    try? FileManager.default.removeItem(at: url.appendingPathExtension("damaged"))
  }

  private func persist() throws {
    let encoder = JSONEncoder()
    encoder.dateEncodingStrategy = .custom { date, encoder in
      var container = encoder.singleValueContainer()
      try container.encode(Self.fractionalDate.format(date))
    }
    let data = try encoder.encode(Array(jobs.values))
    try FileManager.default.createDirectory(at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
    try data.write(to: url, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])
  }
}

extension AppModel {
  var jobStore: FileJobStore { _jobStore }

  func refreshJobs() async {
    jobsUnreadable = await jobStore.loadError != nil
    jobs = await jobStore.all().filter { $0.status != .removed }
    // Each job's move to a spent quota or to failed, once (web events.ts logJobChanges). Done is logged where the answer is used.
    for j in jobs {
      let was = jobStatusSeen[j.id]
      jobStatusSeen[j.id] = j.status
      guard let was, was != j.status else { continue }
      if j.status == .waitingQuota { log("job_wait", ["kind": .word(j.kind), "reason": .word(reasonWord("job_wait", j.lastError?.rawValue))]) }
      if j.status == .failed { log("job_fail", ["kind": .word(j.kind), "reason": .word(reasonWord("job_fail", j.lastError?.rawValue))]) }
    }
    ledgerCounts = await ai.ledger.counts(waiting: (try? await queue.waitingCounts()) ?? [:])
    bytesUp = await ai.ledger.bytesUp()
  }

  /// `approved`: the person pressed Send for this content, so its grant is recorded with the job.
  @discardableResult
  func enqueue(kind: String, feature: String, target: String?, payload: String, payloadRef: String? = nil, approved: Bool = false) async -> CloudJob? {
    if approved { grantJob(payload) }
    let job = try? await queue.enqueue(kind: kind, feature: feature, target: target, payload: payload, payloadRef: payloadRef, approved: approved)
    await refreshJobs()
    return job
  }

  func withJobCredentialWait<T>(_ job: CloudJob, operation: () async throws -> T) async rethrows -> T {
    let status = CredentialWaitStatus()
    jobCredentialWaits[job.id] = status
    defer {
      if jobCredentialWaits[job.id] === status { jobCredentialWaits[job.id] = nil }
    }
    return try await status.run(operation)
  }

  func runQueue() async {
    _ = try? await queue.runDue()
    await refreshJobs()
  }

  func tryNow(_ id: String) async {
    try? await queue.runNow(id: id)
    await runQueue()
  }

  func cancelJob(_ id: String) {
    let p: [String: TelemetryValue] = ["action": .word("cancel"), "kind": .word(jobs.first { $0.id == id }?.kind ?? "")]
    log("job_action_start", p)
    Task {
      let ok = (try? await queue.remove(id: id)) != nil
      log("job_action_end", p.merging(["result": .word(ok ? "success" : "failed")]) { $1 })
      await refreshJobs()
    }
  }

  /// A failed job is retried as a new job with the same payload (S22), only while the Send for that content stands.
  func retryJob(_ job: CloudJob) async {
    let p: [String: TelemetryValue] = ["action": .word("retry"), "kind": .word(job.kind)]
    // R10: a job held after a lapsed run is sent again as itself, so a send that did reach the cloud is not doubled.
    if jobNote(job) != nil {
      log("job_action_start", p)
      try? await queue.runNow(id: job.id)
      await refreshJobs()
      log("job_action_end", p.merging(["result": .word("success")]) { $1 })
      return
    }
    guard grantFor(job.payload) != nil else { return }
    log("job_action_start", p)
    try? await queue.remove(id: job.id)
    let ok = (try? await queue.enqueue(kind: job.kind, feature: job.feature, target: job.target, payload: job.payload, payloadRef: job.payloadRef, approved: true)) != nil
    await refreshJobs()
    log("job_action_end", p.merging(["result": .word(ok ? "success" : "failed")]) { $1 })
  }

  func jobState(_ j: CloudJob) -> String {
    if j.deviceId != prefs.deviceId { return S.t("ledger.on_phone") }
    if j.isLive, let words = jobCredentialWaits[j.id]?.words { return words }
    return switch j.status {
    case .waiting: online ? S.t("ledger.waiting") : S.t("wait.signal")
    case .running: S.t("common.reading")
    case .waitingQuota: S.t("wait.cloud", ["time": Dates.nextTry(j.nextTryAt)])
    case .done: S.t("common.done")
    case .failed: S.t("ledger.failed")
    case .removed: S.t("ledger.cancelled")
    case .blocked: S.t("ledger.blocked")
    // Highwater queues no source version, so the kit never marks a job superseded here.
    case .superseded: S.t("common.done")
    }
  }

  func canTryNow(_ j: CloudJob) -> Bool { j.isLive || j.status == .blocked || jobNote(j) != nil }

  /// R10: the words for a job held after a lapsed run. It may have reached the cloud, so it waits for Try now.
  func jobNote(_ j: CloudJob) -> String? { j.status == .failed && j.uncertain == true ? S.t("job.uncertain") : nil }

  static func jobErrorWords(_ error: FailureKind) -> String {
    switch error {
    case .rateLimited, .serverBusy: S.cloudBusy
    case .offline: S.t("wait.signal")
    case .appCheck, .unauthenticated: S.t("ledger.blocked")
    case .tooLarge, .contextTooLong: S.requestTooLarge
    case .timeout: S.requestTimedOut
    case .cloudOff: S.t("err.cloud_help_off")
    case .deviceMissing: S.t("gate.missing")
    case .deviceCheckFailed: S.t("gate.check_failed")
    case .deviceBusy: S.t("device.busy")
    case .deviceQuota: S.t("device.quota")
    case .declined: S.t("ledger.cancelled")
    case .badOutput: S.t("gate.no_answer")
    case .forbidden, .badRequest, .guardrail, .modeForbidden: S.t("err.cloud_refused")
    case .background, .other: S.t("ledger.failed")
    }
  }

  func jobTitle(_ kind: String) -> String {
    switch kind {
    case "booklet": S.t("up.feature_F4_booklet")
    case "prices": S.t("up.feature_F8_price")
    default: S.t("up.feature_F1_photo")
    }
  }
}
