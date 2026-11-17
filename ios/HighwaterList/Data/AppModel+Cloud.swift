import Foundation
import HighwaterLogic
import HybridKit

/// The checks before anything goes to the cloud (16.A2) and the words of S21.
extension AppModel {
  var cloudCountries: [String] {
    let any = (try? JSONSerialization.jsonObject(with: Data(contentsOf: shared.appending(path: "rules/cloud-regions.json")))) as? [String: Any]
    return (any?["codes"] as? [String]) ?? []
  }

  /// The checks that do not depend on the exact payload. A cached true and compiled defaults can never grant
  /// permission: only a Remote Config fetch made in this session does (G? lead ruling 17 Nov), so `remoteFresh` is
  /// false until the lead wires Remote Config.
  var cloudHelpPassesGlobal: Bool {
    consent.cloudHelpOn && consent.adult == "yes" && remoteFresh
      && (consent.currentCountry.map { cloudCountries.contains($0) } ?? false)
  }

  enum CloudBlock: Equatable {
    case helpOff, needsAge, needsCountry, notOffered(String), noFreshConfig, personal, offline, noText
    var words: String {
      switch self {
      case .helpOff: "Cloud help is off"
      case .needsAge: "Cloud help needs an age check first"
      case .needsCountry: "Pick your country to use cloud help"
      case let .notOffered(c): "Not offered in \(AppModel.countryName(c))"
      case .noFreshConfig: "Cloud help is not ready yet. Try again with signal."
      case .personal: "This line has personal details. It stays on this device."
      case .offline: "0 bars"
      case .noText: "Nothing to send"
      }
    }
  }

  static func countryName(_ code: String) -> String {
    Locale(identifier: "en_US").localizedString(forRegionCode: code) ?? code
  }

  /// Every check of 16.A2 for this exact text, in order. nil means it may go.
  func cloudBlock(text: String, kind: PersonalScan.Kind = .text) -> CloudBlock? {
    if !consent.cloudHelpOn { return .helpOff }
    if consent.adult != "yes" { return .needsAge }
    guard let country = consent.currentCountry else { return .needsCountry }
    if !remoteFresh { return .noFreshConfig }
    if !cloudCountries.contains(country) { return .notOffered(country) }
    if PersonalScan.hit(text, values: page?.values ?? PersonalValues(), kind: kind) { return .personal }
    return nil
  }

  /// True when the first try of a text feature may use the cloud: all checks pass and the person said yes to
  /// text sends of this feature.
  func cloudTextAllowed(_ feature: String, text: String) -> Bool {
    cloudBlock(text: text) == nil && consent.textFeatures.contains(feature)
  }

  func grantText(_ feature: String) {
    if !consent.textFeatures.contains(feature) { consent.textFeatures.append(feature) }
    saveConsent()
  }

  func revokeTextSkips() {
    consent.textFeatures = []
    saveConsent()
  }

  func setCloudHelp(_ on: Bool) {
    consent.cloudHelpOn = on
    saveConsent()
    log("cloud_switch", ["on": .word(on ? "1" : "0")])
    if !on {
      // Work not yet sent is cancelled (5a).
      for j in jobs where j.isLive { cancelJob(j.id) }
    }
  }

  func setSync(_ on: Bool) {
    consent.syncOn = on
    saveConsent()
    log("sync_switch", ["on": .word(on ? "1" : "0")])
  }

  func answerEligibility(adult: Bool, country: String?) {
    consent.adult = adult ? "yes" : "no"
    consent.currentCountry = country
    saveConsent()
  }

  /// Why the cloud switch cannot do work right now, for the line under it on S19.
  var cloudReason: String? {
    if !consent.cloudHelpOn { return nil }
    if consent.adult == "no" { return "Cloud help is for people 18 or older." }
    if let c = consent.currentCountry, !cloudCountries.contains(c) { return "Not offered in \(Self.countryName(c))" }
    if !remoteFresh { return "Cloud help starts when the app can check its settings." }
    return nil
  }

  // MARK: S21 requests

  /// The sheet of S21: the exact payload, its size, and what the person may do.
  struct SendRequest: Identifiable {
    enum Kind { case text, photo, pdf }
    var id = UUID()
    var feature: String
    var title: String
    var modelName: String
    var payload: CloudPayload
    var kind: Kind
    var checkLine: String?
    var needsEligibility: Bool
    var needsCrop = false
  }

  func sendRequest(feature: String, title: String, text: String, kind: SendRequest.Kind = .text, attachments: [CloudPayload.Attachment] = [], heavy: Bool = false) -> SendRequest {
    SendRequest(feature: feature, title: title, modelName: (heavy ? ai.heavy : ai.light).first ?? "", payload: CloudPayload(feature: feature, text: text, attachments: attachments),
                kind: kind, checkLine: nil, needsEligibility: consent.adult != "yes" || consent.currentCountry == nil)
  }

  /// Does this feature's text send still need the sheet? Photos and PDFs: every time. Text: the first time.
  func needsSheet(_ req: SendRequest) -> Bool {
    req.kind != .text || !consent.textFeatures.contains(req.feature)
  }

  /// After "Send": the payload joins the log of the last 50, and its content bytes join the byte total.
  func recordSend(_ req: SendRequest) {
    let rec = PayloadLogRec(attemptId: Dates.newId(), feature: req.feature, at: Dates.stamp(), payloadSha256: Self.sha(req.payload.text),
                            contentBytes: req.payload.bytes, displayText: req.payload.text)
    var put: [(kind: String, id: String, value: any Encodable)] = [("payload_log", rec.attemptId, rec)]
    let extra = privateStore.all("payload_log", as: PayloadLogRec.self).sorted { $0.at > $1.at }.dropFirst(49)
    commitPrivate(put)
    try? privateStore.remove(extra.map { ("payload_log", $0.attemptId) })
    put = []
    reload()
    log("preview_send", [:])
  }

  func notNow(_ req: SendRequest) { log("preview_not_now", [:]) }

  static func sha(_ s: String) -> String {
    var h = ""
    for b in Data(s.utf8).sha256Bytes { h += String(format: "%02x", b) }
    return h
  }

  var modelPayloadBytes: Int { payloads.reduce(0) { $0 + $1.contentBytes } }
}

import CryptoKit

extension Data {
  var sha256Bytes: [UInt8] { Array(SHA256.hash(data: self)) }
}
