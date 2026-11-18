import Foundation

/// Launch flags for screen tests. `-screen S7` opens a screen; `-seed` (debug builds only) fills an empty install
/// with the walkthrough claim; `-offline` shows "0 bars"; `-fakeCloud` turns on the scripted cloud for pictures.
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
  /// `-fresh` starts from an empty store (a new folder), so a picture shows first run.
  static var fresh: Bool { args.contains("-fresh") }
  /// `-modelMissing` shows the missing model states; `-modelDownloading` the download bar.
  static var modelMissing: Bool { args.contains("-modelMissing") }
  static var modelDownloading: Bool { args.contains("-modelDownloading") }
  /// `-demo` drives a screen by itself for pictures: S5 adds a sample photo, S6 reads a typed line, S13 opens the sample booklet.
  static var demo: Bool { args.contains("-demo") }
  /// `-demoLeftOut` makes the scripted S6 answer hold one more row, an invented one, so the left out line shows.
  static var demoLeftOut: Bool { args.contains("-demoLeftOut") }
  /// `-demoLeftRules` gives S11 a booklet result with two rules left out, for pictures and tests.
  static var demoLeftRules: Bool { args.contains("-demoLeftRules") }
  /// `-demoMerge` merges the first pair of doubles when S8 opens, so the undo line can be photographed.
  static var demoMerge: Bool { args.contains("-demoMerge") }
  static let demoUndoSeconds: TimeInterval = 600  // theme-ok: a debug time, not a design value
  /// `-demoLeftSheet` opens the left out sheet by itself on S6 and S11, for pictures.
  static var demoLeftSheet: Bool { args.contains("-demoLeftSheet") }
  static var textScale: Double? { value("-textScale").flatMap(Double.init) }
}
