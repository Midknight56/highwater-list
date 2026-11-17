import Foundation
import HighwaterLogic
import HybridKit

/// The cloud jobs of S22: the booklet read and price ranges that had to wait for signal or quota. The kit's queue
/// runs them one at a time; this store keeps them on the device so they survive a restart.
actor FileJobStore: JobStore {
  private let url: URL
  private var jobs: [String: CloudJob] = [:]

  init(url: URL) {
    self.url = url
    if let data = try? Data(contentsOf: url) {
      let decoder = JSONDecoder()
      decoder.dateDecodingStrategy = .iso8601
      if let list = try? decoder.decode([CloudJob].self, from: data) { for j in list { jobs[j.id] = j } }
    }
  }

  func all() -> [CloudJob] { jobs.values.sorted { $0.createdAt < $1.createdAt } }

  func save(_ job: CloudJob) {
    jobs[job.id] = job
    persist()
  }

  func claim(id: String, by device: String, now: Date, until: Date) -> Bool {
    guard var j = jobs[id], j.isLive, j.claimUntil.map({ $0 < now }) ?? true || j.claimedBy == device else { return false }
    j.status = .running
    j.claimedBy = device
    j.claimUntil = until
    jobs[id] = j
    persist()
    return true
  }

  func clear() {
    jobs = [:]
    persist()
  }

  private func persist() {
    let encoder = JSONEncoder()
    encoder.dateEncodingStrategy = .iso8601
    guard let data = try? encoder.encode(Array(jobs.values)) else { return }
    try? FileManager.default.createDirectory(at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
    try? data.write(to: url, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])
  }
}

extension AppModel {
  var jobStore: FileJobStore { _jobStore }

  func refreshJobs() async {
    jobs = await jobStore.all().filter { $0.status != .removed }
    ledgerCounts = await ai.ledger.counts(waiting: (try? await queue.waitingCounts()) ?? [:])
    bytesUp = await ai.ledger.bytesUp()
  }

  func enqueue(kind: String, feature: String, target: String?, payload: String, payloadRef: String? = nil) async {
    _ = try? await queue.enqueue(kind: kind, feature: feature, target: target, payload: payload, payloadRef: payloadRef)
    await refreshJobs()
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
    Task {
      try? await queue.remove(id: id)
      await refreshJobs()
    }
  }

  /// A failed job is retried as a new job with the same payload (S22).
  func retryJob(_ job: CloudJob) async {
    try? await queue.remove(id: job.id)
    await enqueue(kind: job.kind, feature: job.feature, target: job.target, payload: job.payload, payloadRef: job.payloadRef)
  }

  /// "Waiting for the cloud. Next try 3:00 PM." The time is the server's retry time, or the top of the next hour.
  func nextTryWords(_ job: CloudJob) -> String {
    S.t("ledger.next_try", ["time": Dates.clock(job.nextTryAt)])
  }

  func jobState(_ j: CloudJob) -> String {
    if j.deviceId != prefs.deviceId { return S.t("ledger.on_phone") }
    return switch j.status {
    case .waiting: online ? "Waiting to run" : S.t("wait.signal")
    case .running: "Running"
    case .waitingQuota: "Waiting for the cloud. \(nextTryWords(j))"
    case .done: S.t("common.done")
    case .failed: "Failed"
    case .removed: "Cancelled"
    }
  }

  func jobTitle(_ kind: String) -> String {
    switch kind {
    case "booklet": "Policy booklet"
    case "prices": "Price ranges"
    default: "Photo read"
    }
  }
}
