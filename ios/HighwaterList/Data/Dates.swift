import Foundation
import HighwaterLogic

enum Dates {
  /// UTC time with milliseconds and a Z, the form every schema requires.
  static func stamp(_ now: Date = Date()) -> String {
    let f = ISO8601DateFormatter()
    f.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
    f.timeZone = TimeZone(identifier: "UTC")
    return f.string(from: now)
  }

  static func today(_ now: Date = Date()) -> String { DueDates.today(now: now) }

  /// A date for a field hint, built from today so no year is typed in the code: `offset` days from today, as YYYY-MM-DD.
  static func example(daysFromToday offset: Int, now: Date = Date()) -> String { DueDates.addDays(today(now), offset) }

  static func newId() -> String { UUID().uuidString.lowercased() }

  /// The locale's long date for a calendar date: "28 October 2026" in en-GB, "October 28, 2026" in en-US.
  static func long(_ iso: String, locale: Locale = .current) -> String {
    guard DueDates.isRealDate(iso) else { return iso }
    var c = DateComponents()
    let p = iso.split(separator: "-").compactMap { Int($0) }
    c.year = p[0]; c.month = p[1]; c.day = p[2]
    var cal = Calendar(identifier: .gregorian)
    cal.timeZone = TimeZone(identifier: "UTC")!
    guard let d = cal.date(from: c) else { return iso }
    let f = DateFormatter()
    f.locale = locale
    f.timeZone = TimeZone(identifier: "UTC")
    f.dateStyle = .long
    f.timeStyle = .none
    return f.string(from: d)
  }

  static func medium(_ iso: String, locale: Locale = .current) -> String {
    guard DueDates.isRealDate(iso) else { return iso }
    let p = iso.split(separator: "-").compactMap { Int($0) }
    var c = DateComponents()
    c.year = p[0]; c.month = p[1]; c.day = p[2]
    var cal = Calendar(identifier: .gregorian)
    cal.timeZone = TimeZone(identifier: "UTC")!
    guard let d = cal.date(from: c) else { return iso }
    let f = DateFormatter()
    f.locale = locale
    f.timeZone = TimeZone(identifier: "UTC")
    f.dateStyle = .medium
    f.timeStyle = .none
    return f.string(from: d)
  }

  /// A time of day in the device's local time with AM or PM: "3:00 PM".
  static func clock(_ date: Date, locale: Locale = Locale(identifier: "en_US"), timeZone: TimeZone = .current) -> String {
    let f = DateFormatter()
    f.locale = locale
    f.timeZone = timeZone
    f.dateFormat = "h:mm a"
    return f.string(from: date)
  }

  /// A retry time with its short weekday when it falls on another local calendar day.
  static func nextTry(_ date: Date, now: Date = Date(), calendar: Calendar = .current, locale: Locale = Locale(identifier: "en_US")) -> String {
    let time = clock(date, locale: locale, timeZone: calendar.timeZone)
    guard !calendar.isDate(date, inSameDayAs: now) else { return time }
    let weekday = DateFormatter()
    weekday.locale = locale
    weekday.timeZone = calendar.timeZone
    weekday.dateFormat = "EEE"
    return "\(weekday.string(from: date)) \(time)"
  }

  /// A stored UTC time as the person's own: "Nov 17, 2026 at 5:48 PM".
  static func localStamp(_ stamp: String, locale: Locale = Locale(identifier: "en_US")) -> String {
    let f = ISO8601DateFormatter()
    f.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
    guard let d = f.date(from: stamp) else { return stamp }
    let out = DateFormatter()
    out.locale = locale
    out.dateStyle = .medium
    out.timeStyle = .short
    return out.string(from: d)
  }
}
