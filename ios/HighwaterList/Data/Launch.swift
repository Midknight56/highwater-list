import Foundation

#if DEBUG
/// Launch flags for screen tests, in debug builds only. `-screen S7` opens a screen; `-seed` fills an empty install
/// with the walkthrough claim; `-offline` shows "0 bars"; `-fakeCloud` turns on the scripted cloud for pictures;
/// `-fakeModel` swaps the real model for the scripted one, and every demo flag below needs it to show answers.
enum Launch {
  private static var args: [String] { ProcessInfo.processInfo.arguments }

  static func value(_ flag: String) -> String? {
    guard let i = args.firstIndex(of: flag), i + 1 < args.count else { return nil }
    return args[i + 1]
  }

  static var screen: String? { value("-screen") }
  static var seed: Bool { args.contains("-seed") }
  static var offline: Bool { args.contains("-offline") }
  static var fakeCloud: Bool { args.contains("-fakeCloud") }
  /// `-cloudConsent` (with `-seed`) gives the walkthrough claim the person's cloud yes, age and country, and nothing else:
  /// the cloud still turns on only after a real Remote Config fetch.
  static var cloudConsent: Bool { args.contains("-cloudConsent") }
  /// `-fakeModel` is the one way a scripted model runs. Without it a debug build uses the real backend too.
  static var fakeModel: Bool { args.contains("-fakeModel") }
  static var markedAnswer: Bool { args.contains("-markedAnswer") }
  /// `-noLetter` (with `-seed`) leaves the letter unwritten, so the greyed export of the letter can be tested.
  static var noLetter: Bool { args.contains("-noLetter") }
  /// `-fresh` starts from an empty store (a new folder), so a picture shows first run.
  static var fresh: Bool { args.contains("-fresh") }
  /// `-modelMissing` shows the missing model states; `-modelDownloading` the download bar.
  static var modelMissing: Bool { args.contains("-modelMissing") }
  static var modelDownloading: Bool { args.contains("-modelDownloading") }
  /// `-demo` drives a screen by itself for pictures: S5 adds the walkthrough photo, S6 reads a typed line, S13 opens the walkthrough booklet.
  static var demo: Bool { args.contains("-demo") }
  /// `-demoLeftOut` makes the scripted S6 answer hold one more row, an invented one, so the left out line shows.
  static var demoLeftOut: Bool { args.contains("-demoLeftOut") }
  /// `-demoLeftRules` gives S11 a booklet result with two rules left out, for pictures and tests.
  static var demoLeftRules: Bool { args.contains("-demoLeftRules") }
  /// `-demoBookletQuota` replays the walkthrough booklet's 429 for the wait screen test.
  static var demoBookletQuota: Bool { args.contains("-demoBookletQuota") }
  /// `-demoMerge` merges the first pair of doubles when S8 opens, so the undo line can be photographed.
  static var demoMerge: Bool { args.contains("-demoMerge") }
  static let demoUndoSeconds: TimeInterval = 600  // theme-ok: a debug time, not a design value
  /// `-demoLeftSheet` opens the left out sheet by itself on S6 and S11, for pictures.
  static var demoLeftSheet: Bool { args.contains("-demoLeftSheet") }
  static var textScale: Double? { value("-textScale").flatMap(Double.init) }
}
#else
/// A release build reads no launch flag: every one answers "not set".
enum Launch {
  static func value(_ flag: String) -> String? { nil }
  static var screen: String? { nil }
  static var offline: Bool { false }
  static var fresh: Bool { false }
  static var textScale: Double? { nil }
}
#endif
