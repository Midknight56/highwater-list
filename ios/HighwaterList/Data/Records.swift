import Foundation
import HighwaterLogic

/// Records that stay on the device. Keys are the schemas' snake case words.

struct PersonalPage: Codable, Equatable {
  var schemaVersion = 1
  var insuredName = ""
  var address = ""
  var policyNumber = ""
  var claimNumber = ""
  var contentsLimitMinor: Int?
  var deductibleMinor: Int?
  var periodStart: String?
  var periodEnd: String?
  var updatedAt: String

  enum CodingKeys: String, CodingKey {
    case schemaVersion = "schema_version"
    case insuredName = "insured_name"
    case address
    case policyNumber = "policy_number"
    case claimNumber = "claim_number"
    case contentsLimitMinor = "contents_limit_minor"
    case deductibleMinor = "deductible_minor"
    case periodStart = "period_start"
    case periodEnd = "period_end"
    case updatedAt = "updated_at"
  }

  var values: PersonalValues {
    PersonalValues(insuredName: insuredName, address: address, policyNumber: policyNumber, claimNumber: claimNumber)
  }
}

struct LetterRec: Codable, Equatable {
  var schemaVersion = 1
  var body: String
  var asks: [String]
  var origin: String
  var model: String?
  var edited: Bool
  var updatedAt: String

  enum CodingKeys: String, CodingKey {
    case schemaVersion = "schema_version"
    case body, asks, origin, model, edited
    case updatedAt = "updated_at"
  }
}

struct Prefs: Codable, Equatable {
  var schemaVersion = 1
  var deviceId: String
  var tourDone = false
  var lastRoomId: String?
  var shownPrompts: [String: [String]] = [:]
  var paper: String?
  var privateDevice = "unknown"

  enum CodingKeys: String, CodingKey {
    case schemaVersion = "schema_version"
    case deviceId = "device_id"
    case tourDone = "tour_done"
    case lastRoomId = "last_room_id"
    case shownPrompts = "shown_prompts"
    case paper
    case privateDevice = "private_device"
  }
}

struct Consent: Codable, Equatable {
  struct FileGrant: Codable, Equatable {
    var workId: String
    var payloadSha256: String
    var promptVersion: Int
    var grantedAt: String

    enum CodingKeys: String, CodingKey {
      case workId = "work_id"
      case payloadSha256 = "payload_sha256"
      case promptVersion = "prompt_version"
      case grantedAt = "granted_at"
    }
  }

  var schemaVersion = 1
  var ownerKey: String
  var syncOn = false
  var cloudHelpOn = false
  var adult = "unknown"
  var currentCountry: String?
  var textFeatures: [String] = []
  var fileGrants: [FileGrant] = []
  var updatedAt: String

  enum CodingKeys: String, CodingKey {
    case schemaVersion = "schema_version"
    case ownerKey = "owner_key"
    case syncOn = "sync_on"
    case cloudHelpOn = "cloud_help_on"
    case adult
    case currentCountry = "current_country"
    case textFeatures = "text_features"
    case fileGrants = "file_grants"
    case updatedAt = "updated_at"
  }
}

/// One photo: the untouched original is saved first, then the display copy and the thumbnail.
struct PhotoRec: Codable, Equatable, Identifiable {
  var id: String
  var schemaVersion = 1
  var roomId: String
  var originalFile: String
  var originalMime: String
  var originalBytes: Int
  var originalSha256: String
  var file: String
  var thumbFile: String
  var width: Int
  var height: Int
  var takenAt: String
  var sharedCrop = false

  enum CodingKeys: String, CodingKey {
    case id
    case schemaVersion = "schema_version"
    case roomId = "room_id"
    case originalFile = "original_file"
    case originalMime = "original_mime"
    case originalBytes = "original_bytes"
    case originalSha256 = "original_sha256"
    case file
    case thumbFile = "thumb_file"
    case width, height
    case takenAt = "taken_at"
    case sharedCrop = "shared_crop"
  }
}

struct PolicySource: Codable, Equatable, Identifiable {
  var schemaVersion = 1
  var id: String
  var sourceSha256: String
  var file: String
  var originalPages: Int
  var sentPages: [Int]
  var excludedPages: [Int]
  var status: String

  enum CodingKeys: String, CodingKey {
    case schemaVersion = "schema_version"
    case id
    case sourceSha256 = "source_sha256"
    case file
    case originalPages = "original_pages"
    case sentPages = "sent_pages"
    case excludedPages = "excluded_pages"
    case status
  }
}

/// A line of the last 50 payloads shown on S21 (schema `payload_log`).
struct PayloadLogRec: Codable, Equatable, Identifiable {
  static let kind = "payload_log"
  // The shared payload log schema limits feature IDs to F1 through F8.
  static let modelTestKind = "model_test_payload_log"
  var schemaVersion = 1
  var attemptId: String
  var feature: String
  var at: String
  var promptVersion = 1
  var payloadSha256: String
  var contentBytes: Int
  var displayText: String

  var id: String { attemptId }
  var recordKind: String { feature == AIService.modelTestFeature ? Self.modelTestKind : Self.kind }

  var featureTitle: String {
    // Older versions recorded the fixed kitchen test prompt under Prices.
    if feature == "F8_price", displayText == S.t("gate.test_prompt") {
      return S.featureTitle(AIService.modelTestFeature)
    }
    return S.featureTitle(feature)
  }

  enum CodingKeys: String, CodingKey {
    case schemaVersion = "schema_version"
    case attemptId = "attempt_id"
    case feature, at
    case promptVersion = "prompt_version"
    case payloadSha256 = "payload_sha256"
    case contentBytes = "content_bytes"
    case displayText = "display_text"
  }
}
