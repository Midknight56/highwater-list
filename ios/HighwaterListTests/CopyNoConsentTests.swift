import Foundation
import Testing
@testable import Highwater_List

/// Save a copy carries the list and its photos, never this device's consent or preferences (row 7.7 a): a copy opened
/// later must not bring a cloud yes with it.
@MainActor
struct CopyNoConsentTests {
  @Test func aCopyHoldsNoConsentAndNoPrefs() throws {
    let r = Rig()
    r.app.answerEligibility(adult: true, country: "US")
    r.app.consent.cloudHelpOn = true
    r.app.saveConsent()
    r.app.savePrefs()
    let url = try #require(r.app.makeArchive())
    let text = try String(contentsOf: url, encoding: .utf8)
    for word in ["consent/", "prefs/", "cloud_help_on", "\"adult\"", "current_country"] { #expect(!text.contains(word), "the copy holds \(word)") }
    #expect(text.contains(r.living.id), "the list itself is in the copy")
  }

  /// Format 2, the same file as web buildCopy() and Android: the records, the personal page and each photo with its
  /// original, display and thumbnail bytes, so a copy moves between platforms.
  @Test func aCopyIsFormatTwoWithThePhotoBytes() throws {
    let r = Rig()
    guard case let .success(p) = r.app.addPhoto(data: AppModel.walkthroughRoomPhoto(), roomId: r.living.id) else { Issue.record("no photo"); return }
    let url = try #require(r.app.makeArchive())
    let root = try #require(try JSONSerialization.jsonObject(with: Data(contentsOf: url)) as? [String: Any])
    #expect(Set(root.keys) == ["format", "version", "app_version", "made_on", "claim", "rooms", "items", "cards", "personal", "photos"])
    #expect(root["format"] as? String == "highwater-list-copy" && root["version"] as? Int == 2 && root["made_on"] as? String == r.app.today())
    #expect((root["rooms"] as? [[String: Any]])?.contains { $0["id"] as? String == r.living.id } == true)
    let photos = try #require(root["photos"] as? [[String: Any]])
    #expect(photos.count == 1)
    let meta = try #require(photos.first?["meta"] as? [String: Any])
    #expect(meta["original_file"] as? String == p.originalFile && meta["id"] as? String == p.id)
    let original = try #require((photos.first?["original"] as? String).flatMap { Data(base64Encoded: $0) })
    #expect(original == (try Data(contentsOf: r.app.photoURL(p.originalFile))))
    for k in ["display", "thumb"] { #expect((photos.first?[k] as? String).flatMap { Data(base64Encoded: $0) }?.isEmpty == false, "\(k) bytes") }
  }
}
