# Highwater List iOS and iPad proof report

`RealModelProofTests` captures the main screen and crops the attachment to the first app window. It converts the window frame from points to pixels using the screen scale. This captures the centered phone-sized window on iPad and uses the original screen capture when the window fills the display on iPhone. The optional `REAL_PROOF_DIR` PNG exports use the same capture as the named XCTest attachments.

Shared setup skips the device-line and cloud-call proofs before launch on simulators by default. Set `TEST_RUNNER_PHONE_FAKE=1` in the `xcodebuild` environment to pass `PHONE_FAKE=1` to the test runner and bypass the simulator skip. Both scenarios still use live backends and require `FIRAAppCheckDebugToken`.

## Verification

- XcodeGen generated `ios/HighwaterList.xcodeproj`. The proof source passed Swift 6 type checking against the iOS device and simulator SDKs in Xcode 27.2. The compiler emits a deprecation warning for `UIScreen.main`, which provides the screen scale to the UI test runner.
- The `build-for-testing` attempt used `/Users/adrian/projects/build-ip-highwater-list` for DerivedData. Xcode could not write SwiftPM manifest diagnostics to the shared user cache, so compilation stopped during package resolution. See `build.log` in that directory.
- CoreSimulator was unavailable in this session. The simulator paths and on-device crop still need runtime verification.
