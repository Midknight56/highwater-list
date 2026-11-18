import Foundation

/// Spec 6d. Dates with no time of day, so a clock change cannot move them.
public enum DueDates {
  public enum Tone: String, Sendable { case normal, amber, flare }

  public struct Input: Codable, Sendable, Equatable {
    /// The start is the loss date or the card's start date, already chosen by `counts_from`.
    public var dateMode: String?
    public var start: String?
    public var days: Int?
    public var exactDueDate: String?

    public init(dateMode: String?, start: String?, days: Int?, exactDueDate: String?) {
      self.dateMode = dateMode
      self.start = start
      self.days = days
      self.exactDueDate = exactDueDate
    }

    enum CodingKeys: String, CodingKey {
      case dateMode = "date_mode"
      case start, days
      case exactDueDate = "exact_due_date"
    }
  }

  public struct Due: Sendable, Equatable {
    public var due: String?
    public var left: Int?
    public var words: String
  }

  /// A UTC calendar with no time zone shifts: a date is a day number.
  private static let calendar: Calendar = {
    var c = Calendar(identifier: .gregorian)
    c.timeZone = TimeZone(identifier: "UTC")!
    return c
  }()

  private static func parts(_ iso: String) -> (Int, Int, Int)? {
    let p = iso.split(separator: "-", omittingEmptySubsequences: false)
    guard p.count == 3, p[0].count == 4, p[1].count == 2, p[2].count == 2,
          let y = Int(p[0]), let m = Int(p[1]), let d = Int(p[2]) else { return nil }
    return (y, m, d)
  }

  /// Days since 1970-01-01 (civil date arithmetic, no time of day).
  public static func dayNumber(_ iso: String) -> Int {
    guard let (y0, m, d) = parts(iso) else { return 0 }
    let y = m <= 2 ? y0 - 1 : y0
    let era = (y >= 0 ? y : y - 399) / 400
    let yoe = y - era * 400
    let doy = (153 * (m + (m > 2 ? -3 : 9)) + 2) / 5 + d - 1
    let doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
    return era * 146_097 + doe - 719_468
  }

  public static func isoFromDay(_ n: Int) -> String {
    let z = n + 719_468
    let era = (z >= 0 ? z : z - 146_096) / 146_097
    let doe = z - era * 146_097
    let yoe = (doe - doe / 1460 + doe / 36_524 - doe / 146_096) / 365
    let y = yoe + era * 400
    let doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
    let mp = (5 * doy + 2) / 153
    let d = doy - (153 * mp + 2) / 5 + 1
    let m = mp < 10 ? mp + 3 : mp - 9
    return String(format: "%04d-%02d-%02d", m <= 2 ? y + 1 : y, m, d)
  }

  public static func isRealDate(_ iso: String?) -> Bool {
    guard let iso, parts(iso) != nil else { return false }
    return isoFromDay(dayNumber(iso)) == iso
  }

  public static func addDays(_ iso: String, _ days: Int) -> String { isoFromDay(dayNumber(iso) + days) }

  public static func leftWords(_ left: Int) -> String {
    if left > 0 { return LogicWords.t("policy.days_left", ["n": String(left)]) }
    if left == 0 { return LogicWords.t("policy.due_today") }
    return LogicWords.t("policy.days_late", ["n": String(-left)])
  }

  public static func tone(_ left: Int) -> Tone {
    if left <= 3 { return .flare }
    if left <= 14 { return .amber }
    return .normal
  }

  public static func dueFor(_ c: Input, today: String) -> Due {
    if c.dateMode == "exact_date" {
      guard isRealDate(c.exactDueDate), let due = c.exactDueDate else { return Due(due: nil, left: nil, words: LogicWords.t("policy.needs_date")) }
      let left = dayNumber(due) - dayNumber(today)
      return Due(due: due, left: left, words: leftWords(left))
    }
    if c.dateMode == "calendar_days" {
      guard isRealDate(c.start), let start = c.start, let days = c.days else {
        return Due(due: nil, left: nil, words: LogicWords.t("policy.needs_start"))
      }
      let due = addDays(start, days)
      let left = dayNumber(due) - dayNumber(today)
      return Due(due: due, left: left, words: leftWords(left))
    }
    return Due(due: nil, left: nil, words: LogicWords.t("policy.read_rule"))
  }

  /// The start date a deadline card counts from (counts_from loss_date uses the claim's loss date).
  public static func startFor(countsFrom: String?, startDate: String?, lossDate: String) -> String? {
    countsFrom == "loss_date" ? lossDate : startDate
  }

  /// Today's local calendar date, no time of day.
  public static func today(now: Date = Date(), calendar: Calendar = .current) -> String {
    let c = calendar.dateComponents([.year, .month, .day], from: now)
    return String(format: "%04d-%02d-%02d", c.year!, c.month!, c.day!)
  }
}
