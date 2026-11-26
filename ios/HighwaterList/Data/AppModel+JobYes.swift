import Foundation
import HybridKit

/// The saved yes that lets a queued job send with no Send of its own (kit `hasStandingYes`). Only the price ranges
/// have one, while F8_price is in text_features; the booklet asks every time. A lock keeps it safe to read from the
/// queue's tasks.
nonisolated final class StandingYes: @unchecked Sendable {
  private let lock = NSLock()
  private var features: Set<String> = []

  func has(_ feature: String) -> Bool { lock.withLock { features.contains(feature) } }
  func set(_ value: Set<String>) { lock.withLock { features = value } }
}

/// 16.A2 (row 7.11), as web `jobs.ts` and Android: every send checks consent again, right before it goes. A Send
/// records a grant for the job's exact content; Cloud help off takes every grant back.
extension AppModel {
  /// The prompt each grant is tied to: a new prompt version needs a new Send.
  static let promptVersion = 1

  /// The features a saved yes covers with no Send of its own. Never the booklet.
  static let standingFeatures: Set<String> = ["F8_price"]

  func standingYes(_ feature: String) -> Bool {
    Self.standingFeatures.contains(feature) && consent.textFeatures.contains(feature)
  }

  func refreshStandingYes() {
    standing.set(Set(Self.standingFeatures.filter { consent.textFeatures.contains($0) }))
  }

  /// The hash a Send covers: the reviewed content, not the work id (a retry of the same content keeps its yes).
  static func payloadSha(_ payload: String) -> String? {
    guard var o = (try? JSONSerialization.jsonObject(with: Data(payload.utf8))) as? [String: Any] else { return nil }
    o["work"] = nil
    guard let data = try? JSONSerialization.data(withJSONObject: o, options: [.sortedKeys]) else { return nil }
    return sha(String(decoding: data, as: UTF8.self))
  }

  static func workId(_ payload: String) -> String? {
    ((try? JSONSerialization.jsonObject(with: Data(payload.utf8))) as? [String: Any])?["work"] as? String
  }

  /// Records the Send for this job's exact content.
  func grantJob(_ payload: String) {
    guard let work = Self.workId(payload), let sha = Self.payloadSha(payload) else { return }
    consent.fileGrants.removeAll { $0.workId == work }
    consent.fileGrants.append(.init(workId: work, payloadSha256: sha, promptVersion: Self.promptVersion, grantedAt: Dates.stamp()))
    saveConsent()
  }

  /// The grant for this content, while it still stands (Cloud help never turned off since, the same prompt).
  func grantFor(_ payload: String) -> Consent.FileGrant? {
    guard let sha = Self.payloadSha(payload) else { return nil }
    return consent.fileGrants.first { $0.payloadSha256 == sha && $0.promptVersion == Self.promptVersion }
  }

  /// Right before each send: an open cloud and this job's own Send. Else the job fails with nothing sent.
  func confirm(sendFor payload: String) throws {
    guard flags.isCloudOn, let work = Self.workId(payload), let sha = Self.payloadSha(payload),
          consent.fileGrants.contains(where: { $0.workId == work && $0.payloadSha256 == sha && $0.promptVersion == Self.promptVersion })
    else { throw HybridError(.forbidden) }
  }
}
