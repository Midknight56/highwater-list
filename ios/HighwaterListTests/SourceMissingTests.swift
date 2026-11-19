import HybridKit
import Testing

/// HW-IOS-GAPS 8.9 (R40, web source-missing.test.ts): an answer whose side is not reported never claims a device
/// success. The iPhone kit reads the side from `modelVersion` only, so a missing one counts as the cloud. Showing
/// "Source not reported" needs a kit change (HW-IOS-GAPS 9.2).
struct SourceMissingTests {
  @Test func aMissingModelVersionNeverClaimsTheDevice() {
    #expect(AnswerSource.from(modelVersion: nil) != .onDevice)
    #expect(AnswerSource.from(modelVersion: "") != .onDevice)
    #expect(AnswerSource.from(modelVersion: AnswerSource.appleModelVersion) == .onDevice)
  }
}
