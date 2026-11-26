import CryptoKit
import Foundation
import HighwaterLogic
import HybridKit
import PDFKit
import UIKit

/// The policy side: the personal page (S12), the booklet and its page picker (S13), and the rule cards (S11, S14).
extension AppModel {
  // MARK: Personal page (S12)

  func savePage(_ p: PersonalPage) -> Bool {
    var x = p
    x.updatedAt = Dates.stamp()
    return commitPrivate([("personal_page", "page", x)])
  }

  // MARK: Booklet draft (S13)

  enum PageState: Equatable { case selected, leftOut, noText, personal }

  struct BookletPage: Identifiable, Equatable {
    var number: Int
    var text: String
    var state: PageState
    var id: Int { number }
  }

  struct BookletDraft {
    var url: URL
    var bytes: Int
    var sha: String
    var pages: [BookletPage]
    var selected: [BookletPage] { pages.filter { $0.state == .selected } }
    var leftOut: Int { pages.filter { $0.state == .leftOut || $0.state == .personal }.count }
    var noText: Int { pages.filter { $0.state == .noText }.count }
  }

  enum BookletError: Error, Equatable {
    case tooBig, locked, broken, scan
    var words: String {
      switch self {
      case .tooBig: S.t("booklet.too_big")
      case .locked: S.t("booklet.locked")
      case .broken: S.t("booklet.broken")
      case .scan: S.t("booklet.scan")
      }
    }
  }

  static let bookletMaxBytes = 14_000_000
  static let bookletMaxPages = 1000

  /// Reads the PDF's text with PDFKit and sorts every page: readable, no readable text, or looks personal.
  func analyzeBooklet(url: URL) -> Result<BookletDraft, BookletError> {
    guard let data = try? Data(contentsOf: url, options: .mappedIfSafe) else { return .failure(.broken) }
    if data.count > Self.bookletMaxBytes { return .failure(.tooBig) }
    guard let doc = PDFDocument(data: data) else { return .failure(.broken) }
    if doc.isLocked { return .failure(.locked) }
    if doc.pageCount > Self.bookletMaxPages { return .failure(.tooBig) }
    if doc.pageCount == 0 { return .failure(.broken) }
    let values = page?.values ?? PersonalValues()
    var pages: [BookletPage] = []
    for i in 0..<doc.pageCount {
      let text = doc.page(at: i)?.string ?? ""
      let state: PageState = !QuoteCheck.pageReadable(text) ? .noText : (PersonalScan.hit(text, values: values, kind: .page) ? .personal : .selected)
      pages.append(BookletPage(number: i + 1, text: text, state: state))
    }
    if QuoteCheck.isScan(pages.map(\.text)) { return .failure(.scan) }
    return .success(BookletDraft(url: url, bytes: data.count, sha: SHA256.hash(data: data).map { String(format: "%02x", $0) }.joined(), pages: pages))
  }

  /// A page flagged personal cannot be ticked back in place: the person reviews it first, and may only leave it out.
  func toggle(_ n: Int, in draft: inout BookletDraft) {
    guard let i = draft.pages.firstIndex(where: { $0.number == n }) else { return }
    switch draft.pages[i].state {
    case .selected: draft.pages[i].state = .leftOut
    case .leftOut: draft.pages[i].state = .selected
    case .personal, .noText: break
    }
  }

  /// The text only file that goes up: each selected page headed with its original number, no metadata, links,
  /// pictures or attachments of the original.
  func buildSendFile(_ pages: [BookletPage]) -> (data: Data, pageMap: [Int]) {
    let rect = CGRect(origin: .zero, size: T.paper.letterPage)
    var map: [Int] = []
    let fmt = UIGraphicsPDFRendererFormat()
    fmt.documentInfo = [:]
    let renderer = UIGraphicsPDFRenderer(bounds: rect, format: fmt)
    let font = UIFont.systemFont(ofSize: 10)
    let head = UIFont.boldSystemFont(ofSize: 12)
    let data = renderer.pdfData { ctx in
      for p in pages {
        let text = p.text as NSString
        var start = 0
        var first = true
        // A long page can run over more than one page of the send file; each keeps the same original number.
        repeat {
          ctx.beginPage()
          map.append(p.number)
          S.t(first ? "card.page" : "booklet.page_cont", ["n": p.number]).draw(at: CGPoint(x: 36, y: 30), withAttributes: [.font: head])
          let area = T.paper.cardArea
          let storage = NSTextStorage(string: text.substring(from: start), attributes: [.font: font])
          let layout = NSLayoutManager()
          let container = NSTextContainer(size: area.size)
          container.lineFragmentPadding = 0
          layout.addTextContainer(container)
          storage.addLayoutManager(layout)
          let glyphs = layout.glyphRange(for: container)
          layout.drawGlyphs(forGlyphRange: glyphs, at: area.origin)
          start += layout.characterRange(forGlyphRange: glyphs, actualGlyphRange: nil).length
          first = false
          if glyphs.length == 0 { break }
        } while start < text.length
      }
    }
    return (data, map)
  }

  /// Parts of at most 20 selected pages with one page of overlap (5c F4).
  static func parts(of pages: [Int], size: Int = 20) -> [[Int]] {
    guard pages.count > size else { return [pages] }
    var out: [[Int]] = []
    var i = 0
    while i < pages.count {
      out.append(Array(pages[i..<min(i + size, pages.count)]))
      if i + size >= pages.count { break }
      i += size - 1
    }
    return out
  }

  func bookletRequest(_ draft: BookletDraft) -> SendRequest {
    let file = buildSendFile(draft.selected)
    return sendRequest(feature: "F4_booklet", text: "", kind: .pdf,
                       attachments: [.init(kind: "pdf", name: S.t("up.pages", ["n": draft.selected.count]), bytes: file.data.count)], heavy: true)
  }

  /// "Send": a job with its own folder. The job holds small JSON; the page texts stay in `work/<id>/pages.json`.
  func sendBooklet(_ draft: BookletDraft, request: SendRequest, onQueued: (String?) -> Void = { _ in }) async {
    recordSend(request)
    let sourceId = Dates.newId()
    let source = PolicySource(id: sourceId, sourceSha256: draft.sha, file: "policies/\(sourceId)/source.pdf", originalPages: draft.pages.count,
                              sentPages: draft.selected.map(\.number), excludedPages: draft.pages.filter { $0.state != .selected }.map(\.number), status: "queued")
    let dir = photoURL("policies/\(sourceId)")
    try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
    try? FileManager.default.copyItem(at: draft.url, to: dir.appending(path: "source.pdf"))
    commit([("policy_source", sourceId, source)])
    let jobId = Dates.newId()
    let work = photoURL("work/\(jobId)")
    try? FileManager.default.createDirectory(at: work, withIntermediateDirectories: true)
    let sent = draft.selected.map { ["page": $0.number, "text": $0.text] as [String: Any] }
    try? JSONSerialization.data(withJSONObject: sent).write(to: work.appending(path: "pages.json"), options: .atomic)
    let payload = try! String(data: JSONSerialization.data(withJSONObject: ["source_id": sourceId, "pages": draft.selected.map(\.number), "work": jobId, "left_out": draft.leftOut, "unreadable": draft.noText]), encoding: .utf8)!
    await registerHandlers()
    let job = await enqueue(kind: "booklet", feature: "F4_booklet", target: sourceId, payload: payload, payloadRef: "work/\(jobId)", approved: true)
    onQueued(job?.id)
    log("booklet_start", ["pages": .number(draft.selected.count), "kept": .number(0), "dropped": .number(0), "state": .word("waiting_quota")]) // theme-ok: a log count, not a design value
    await runQueue()
    await applyFinishedJobs()
  }

  /// The handlers the kit queue calls. They run the router and throw the kit's typed failure, so the queue can wait,
  /// step down the model list or fail the job by its own rules.
  func registerHandlers() async {
    if handlersReady { return }
    handlersReady = true
    await queue.register(kind: "booklet") { [weak self] job, model in
      guard let self else { throw HybridError(.other) }
      return try await self.withJobCredentialWait(job) { try await self.runBookletJob(job, model: model) }
    }
    await queue.register(kind: "prices") { [weak self] job, model in
      guard let self else { throw HybridError(.other) }
      return try await self.withJobCredentialWait(job) { try await self.runPricesJob(job, model: model) }
    }
  }

  private func runBookletJob(_ job: CloudJob, model: String) async throws -> String {
    let info = (try? JSONSerialization.jsonObject(with: Data(job.payload.utf8))) as? [String: Any] ?? [:]
    let pages = (info["pages"] as? [Int]) ?? []
    // The selected pages' text, saved when the job was queued; each part goes up as its own PDF (web jobs.ts parts).
    let saved = (info["work"] as? String).flatMap { try? Data(contentsOf: photoURL("work/\($0)/pages.json")) }
      .flatMap { (try? JSONSerialization.jsonObject(with: $0)) as? [[String: Any]] } ?? []
    let text = Dictionary(saved.compactMap { p in (p["page"] as? Int).map { ($0, p["text"] as? String ?? "") } }, uniquingKeysWith: { a, _ in a })
    var all: [[String: Any]] = []
    var unreadable = 0
    for part in Self.parts(of: pages) {
      let file = buildSendFile(part.map { BookletPage(number: $0, text: text[$0] ?? "", state: .selected) })
      // The model gives the page in the sent file; the map turns it back into the booklet's own page number.
      let pairs = file.pageMap.enumerated().map { ["file_page": $0.offset + 1, "original_page": $0.element] }
      let map = (try? String(data: JSONSerialization.data(withJSONObject: pairs), encoding: .utf8)) ?? "[]"
      try confirm(sendFor: job.payload)
      switch await ai.readBookletPart(pageMap: map, pdf: file.data, model: model) {
      case let .success(r):
        for c in r.cards {
          let page = file.pageMap.indices.contains(c.page - 1) ? file.pageMap[c.page - 1] : c.page
          all.append(["kind": c.kind, "title": c.title, "quote": c.quote, "page": page, "amount_text": c.amount_text as Any? ?? NSNull(),
                      "timing_text": c.timing_text as Any? ?? NSNull(), "model": r.model as Any? ?? NSNull()])
        }
      case let .failure(f):
        if all.isEmpty { throw await queueError(f, for: job) }
        unreadable += 1
      }
    }
    return String(data: try JSONSerialization.data(withJSONObject: ["cards": all, "unreadable_parts": unreadable]), encoding: .utf8)!
  }

  private func queueError(_ failure: AIFailure, for job: CloudJob) async -> HybridError {
    let error = failure.asError
    if failure.isWaitingForCloud, let delay = FailureClassifier.retryAfter(error), delay.isFinite {
      await jobStore.rememberQuotaDelay(delay, for: job)
    }
    return error
  }

  private func runPricesJob(_ job: CloudJob, model: String) async throws -> String {
    let info = (try? JSONSerialization.jsonObject(with: Data(job.payload.utf8))) as? [String: Any] ?? [:]
    let rows = ((info["rows"] as? [[String: Any]]) ?? []).enumerated().map { (n: $0.offset + 1, name: $0.element["name"] as? String ?? "", category: $0.element["category"] as? String ?? "other") }
    try confirm(sendFor: job.payload)
    let result = await ai.priceRanges(rows: rows, country: claim?.country.map(Self.countryName), currency: currency, places: places,
                                      cloud: true, queuedModel: model)
    switch result {
    case let .success(p):
      let ranges = p.ranges.map { ["n": $0.key, "low": $0.value[0], "high": $0.value[1]] }
      return String(data: try JSONSerialization.data(withJSONObject: ["ranges": ranges, "source": p.source == .inCloud ? "cloud" : "device"]), encoding: .utf8)!
    case let .failure(f): throw await queueError(f, for: job)
    }
  }

  /// Applies every finished job once. A newer booklet's cards are never replaced by an older job's result.
  func applyFinishedJobs() async {
    await refreshJobs()
    let before = Set(defaults.stringArray(forKey: "highwater.appliedJobs") ?? [])
    var applied = before
    for j in jobs where j.status == .done && !applied.contains(j.id) {
      guard let result = j.result else { continue }
      if j.kind == "booklet" { applyBooklet(job: j, result: result) }
      if j.kind == "prices" { applyPricesJob(job: j, result: result) }
      applied.insert(j.id)
    }
    // Written only when a job was applied: the start's call never puts a key back after Delete my data.
    if applied != before { defaults.set(Array(applied), forKey: "highwater.appliedJobs") }
  }

  /// The quote check: a card is kept only when its quote is in the booklet's own words.
  private func applyBooklet(job: CloudJob, result: String) {
    // R25: a booklet sent after this one is in use; this late result adds no card and keeps the newer result line.
    if jobs.contains(where: { $0.kind == "booklet" && $0.id != job.id && $0.status != .removed && $0.createdAt > job.createdAt }) { return }
    guard let root = (try? JSONSerialization.jsonObject(with: Data(result.utf8))) as? [String: Any],
          let cards = root["cards"] as? [[String: Any]],
          let info = (try? JSONSerialization.jsonObject(with: Data(job.payload.utf8))) as? [String: Any],
          let sourceId = info["source_id"] as? String, let work = info["work"] as? String,
          let pagesData = try? Data(contentsOf: photoURL("work/\(work)/pages.json")),
          let pagesJSON = (try? JSONSerialization.jsonObject(with: pagesData)) as? [[String: Any]] else { return }
    let pages = pagesJSON.map { SentPage(page: $0["page"] as! Int, text: $0["text"] as! String) }
    let source = sources.first { $0.id == sourceId }
    var kept = 0
    var put: [(kind: String, id: String, value: any Encodable)] = []
    let now = Dates.stamp()
    // Every rule the check leaves out is kept with its reason, so S11 can show it (a valid rule is never dropped unseen).
    let raw = cards.map { c in
      AIChecks.RawCard(kind: c["kind"] as? String ?? "duty", title: c["title"] as? String ?? "Rule", quote: c["quote"] as? String ?? "",
                       amountText: c["amount_text"] as? String, timingText: c["timing_text"] as? String)
    }
    let checked = AIChecks.checkCards(raw, pages: pages)
    let dropped = checked.dropped
    for k in checked.kept {
      let c = cards[k.index]
      let quote = raw[k.index].quote
      let amountText = raw[k.index].amountText
      let timingText = raw[k.index].timingText
      let page = k.page
      let endPage = k.endPage
      let kind = c["kind"] as? String ?? "duty"
      var amount: Int?
      if let t = amountText, case let .success(v) = Money.parse(t, places: places, max: 199_799_998_002_000) { amount = v }
      var days: Int?
      var mode: String?
      if kind == "deadline" {
        let t = timingText.map(QuoteCheck.timingDays)
        days = t?.days
        mode = t?.dateMode ?? "quote_only"
      }
      let model = (c["model"] as? String).flatMap { $0.range(of: "^[a-z0-9.-]{3,60}$", options: .regularExpression) != nil ? $0 : nil }
      let card = RuleCard(id: Dates.newId(), kind: kind, title: String((c["title"] as? String ?? "Rule").prefix(80)), quote: quote, page: page, endPage: endPage,
                          origin: "cloud", sourceId: sourceId, sourceSha256: source?.sourceSha256, quoteSha256: Self.sha(QuoteCheck.norm(quote)),
                          amountText: amountText, timingText: timingText, amountMinor: amount, scope: "quote_only", scopeConfirmed: false,
                          dateMode: mode, days: days, model: model, createdAt: now, updatedAt: now)
      put.append(("rule_card", card.id, card))
      kept += 1
    }
    if var s = source {
      s.status = kept == 0 ? "failed" : ((root["unreadable_parts"] as? Int ?? 0) > 0 ? "partial" : "complete")
      put.append(("policy_source", s.id, s))
    }
    commit(put)
    let counts = (info["left_out"] as? Int).flatMap { left in (info["unreadable"] as? Int).map { (read: pages.count, left: left, bad: $0) } }
    lastBooklet = BookletOutcome(kept: kept, dropped: dropped, left: checked.left, sourceId: sourceId, unreadableParts: root["unreadable_parts"] as? Int ?? 0, pages: counts)
    log("booklet_end", ["pages": .number(pages.count), "kept": .number(kept), "dropped": .number(dropped), "state": .word(kept == 0 ? "failed" : "done")])
    log(kept == 0 ? "job_fail" : "job_done", ["kind": .word("booklet"), "reason": .word(kept == 0 ? "check_failed" : "unknown")])
  }

  /// T39: a queued range lands only on a row whose name, category and price state did not change since the ask (web
  /// jobs.ts rowHash). A job saved before price_state was in its rows still never overwrites a checked price.
  static func stillAsked(_ now: Item, _ asked: [String: Any]) -> Bool {
    guard now.priceState != .confirmed, now.name == asked["name"] as? String else { return false }
    if let c = asked["category"] as? String, c != now.category { return false }
    if let p = asked["price_state"] as? String, p != now.priceState.rawValue { return false }
    return true
  }

  private func applyPricesJob(job: CloudJob, result: String) {
    guard let root = (try? JSONSerialization.jsonObject(with: Data(result.utf8))) as? [String: Any],
          let ranges = root["ranges"] as? [[String: Any]],
          let info = (try? JSONSerialization.jsonObject(with: Data(job.payload.utf8))) as? [String: Any],
          let rows = info["rows"] as? [[String: Any]] else { return }
    var put: [(kind: String, id: String, value: any Encodable)] = []
    for r in ranges {
      guard let n = r["n"] as? Int, n >= 1, n <= rows.count, let id = rows[n - 1]["id"] as? String, var i = item(id),
            Self.stillAsked(i, rows[n - 1]) else { continue }
      i.priceState = .estimate
      i.estLowMinor = r["low"] as? Int
      i.estHighMinor = r["high"] as? Int
      i.unitPriceMinor = nil
      i.priceOrigin = "cloud_estimate"
      i.priceChecked = false
      i.revision += 1
      i.updatedAt = Dates.stamp()
      put.append(("item", i.id, i))
    }
    commit(put)
    log("job_done", ["kind": .word("prices"), "reason": .word("unknown")])
  }

  /// Prices that need a job: offline with no device model, after the S21 yes.
  func queuePrices(itemIds: [String], request: SendRequest) async {
    recordSend(request)
    let rows = itemIds.compactMap(item).map { ["id": $0.id, "name": $0.name, "category": $0.category, "price_state": $0.priceState.rawValue] }
    let payload = try! String(data: JSONSerialization.data(withJSONObject: ["rows": rows, "work": Dates.newId()]), encoding: .utf8)!
    await registerHandlers()
    await enqueue(kind: "prices", feature: "F8_price", target: "prices-" + itemIds.sorted().joined(separator: ",").prefix(60), payload: payload, approved: true)
    await runQueue()
    await applyFinishedJobs()
  }

  // MARK: Rule cards (S11, S14)

  func card(_ id: String) -> RuleCard? { cards.first { $0.id == id } }

  /// "Add a limit by hand" and "Add a date by hand": a card with no quote, marked "Typed by you".
  @discardableResult
  func addTypedCard(kind: String, title: String, amountMinor: Int? = nil, task: String? = nil, exactDate: String? = nil) -> RuleCard? {
    let t = title.trimmingCharacters(in: .whitespacesAndNewlines)
    guard !t.isEmpty else { return nil }
    let now = Dates.stamp()
    let isDate = kind == "deadline"
    let c = RuleCard(id: Dates.newId(), kind: kind, title: String(t.prefix(80)), origin: "typed", amountMinor: amountMinor, scope: "quote_only",
                     deadlineTask: isDate ? (task ?? "other") : nil, dateMode: isDate ? "exact_date" : nil, exactDueDate: exactDate, createdAt: now, updatedAt: now)
    return commit([("rule_card", c.id, c)]) ? c : nil
  }

  /// R41: a typed amount on a card read from the booklet. The quote, its hashes and the booklet's own amount words stay
  /// as they were; the amount is a separate value, marked as the person's edit the moment it differs (web card-edit,
  /// Android CardEditTest). Before this, each key saved the amount first, so Use this rule never saw a difference.
  @discardableResult
  func editCardAmount(_ c: RuleCard, text: String) -> Bool {
    var x = c
    x.amountMinor = Money.parseOrNil(text, places: places, max: 199_799_998_002_000)
    if c.origin == "cloud", x.amountMinor != c.amountMinor { x.edited = true }
    return saveCard(x)
  }

  @discardableResult
  func saveCard(_ c: RuleCard) -> Bool {
    var x = c
    x.revision += 1
    x.updatedAt = Dates.stamp()
    return commit([("rule_card", x.id, x)])
  }

  /// "Use this rule" is enabled only after the person read the quote, confirmed the amount or the date rule, chose the
  /// items or Whole claim, and ticked "This rule applies to these items and this loss." (6c, S14).
  func canUse(_ c: RuleCard, ticked: Bool) -> Bool {
    guard ticked else { return false }
    switch c.kind {
    case "sub_limit": return c.amountMinor != nil && c.scope != "quote_only" && (c.scope == "whole_claim" || !c.itemIds.isEmpty)
    case "deadline":
      return c.dateMode == "exact_date" ? DueDates.isRealDate(c.exactDueDate) : (c.dateMode == "calendar_days" && c.days != nil && DueDates.isRealDate(DueDates.startFor(countsFrom: c.countsFrom, startDate: c.startDate, lossDate: claim?.lossDate ?? "")))
    default: return true
    }
  }

  /// The reason under a greyed Use this rule.
  func ruleWhyKey(_ c: RuleCard, read: Bool, ticked: Bool) -> String? {
    if !read { return "card.why_read" }
    if !ticked { return "card.why_tick" }
    if c.kind == "sub_limit" { return "card.why_limit" }
    if c.kind == "deadline" { return ruleNoMath(c) ? "card.no_math" : "card.why_date" }
    return nil
  }

  /// The card shows "the app does no date math".
  func ruleNoMath(_ c: RuleCard) -> Bool { c.kind == "deadline" && c.dateMode == "quote_only" }

  /// "What is due" shows Other while nothing is picked: a deadline saves what it shows.
  private func shownTask(_ c: RuleCard) -> RuleCard {
    var x = c
    if x.kind == "deadline", x.deadlineTask == nil { x.deadlineTask = "other" }
    return x
  }

  func useRule(_ c: RuleCard) {
    var x = shownTask(c)
    x.inUse = true
    x.scopeConfirmed = true
    act("rule_change", ["action": "activate", "kind": c.kind]) { saveCard(x) }
    // A limit that is used names its scope (web S14Card.tsx).
    if c.kind == "sub_limit" {
      let scope: TelemetryValue = .word(c.scope == "whole_claim" ? "whole_claim" : "selected_items")
      log("limit_scope_start", ["scope": scope])
      log("limit_scope_end", ["scope": scope, "ok": .word("1")])
    }
    log("rule_use", ["kind": .word(c.kind)])
  }

  func notMine(_ c: RuleCard) {
    var x = shownTask(c)
    x.inUse = false
    x.scopeConfirmed = false
    act("rule_change", ["action": "deactivate", "kind": c.kind]) { saveCard(x) }
    log("rule_not_mine", ["kind": .word(c.kind)])
  }

  func deleteCard(_ c: RuleCard) { commit(remove: [("rule_card", c.id)]) }

  /// The words of one limit row, the same lines the web reads: over by, at the limit, under by, nothing listed.
  func limitWords(label: String, status: LimitStatus, listed: Int, limit: Int) -> String {
    switch status.kind {
    case .nothing: S.t("policy.nothing", ["label": label])
    case .over: S.t("policy.over", ["label": label, "listed": money(listed), "limit": money(limit), "over": money(status.diff)])
    case .at: S.t("policy.at", ["label": label, "listed": money(listed)])
    case .under: S.t("policy.under", ["label": label, "listed": money(listed), "limit": money(limit), "under": money(status.diff)])
    }
  }

  /// A sub limit row: "Jewelry, 3 items: $2,400 listed, limit $1,500, over by $900". A rule with no amount shows its title.
  func limitWords(_ l: LimitLine) -> String {
    guard let r = l.result, let amount = l.card.amountMinor else { return l.card.displayTitle }
    let text = limitWords(label: S.t("policy.limit_label", ["label": l.card.displayTitle, "n": r.covered]), status: r.status, listed: r.listed, limit: amount)
    return r.missing > 0 ? "\(text) \(S.t("policy.missing", ["n": r.missing]))" : text
  }
}

extension RuleCard {
  var displayTitle: String { origin == "cloud" ? plainAnswer(title) : title }
}

struct BookletOutcome: Equatable {
  var kept: Int
  var dropped: Int
  /// The rules the quote check left out, each with its reason. S11 lists them.
  var left: [AIChecks.LeftCard] = []
  var sourceId: String
  var unreadableParts: Int
  /// Pages read, left out and unreadable, when the job record has them.
  var pages: (read: Int, left: Int, bad: Int)?

  static func == (a: BookletOutcome, b: BookletOutcome) -> Bool {
    a.kept == b.kept && a.dropped == b.dropped && a.left == b.left && a.sourceId == b.sourceId && a.unreadableParts == b.unreadableParts && a.pages?.read == b.pages?.read && a.pages?.left == b.pages?.left && a.pages?.bad == b.pages?.bad
  }

  /// The sheet behind the result line: each rule left out, why, and its quoted words.
  var leftEntries: [LeftOutEntry] {
    left.map { c in
      let why: String = switch c.why {
      case .quote: S.t("booklet.why_quote")
      case .amount: S.t("booklet.why_amount")
      case .timing: S.t("booklet.why_timing")
      }
      return LeftOutEntry(title: c.title, reason: why, quote: c.quote)
    }
  }

  var words: String {
    if kept == 0 { return S.t("booklet.failed") }
    let found = unreadableParts > 0 ? S.t("booklet.partly", ["n": kept, "p": unreadableParts]) : S.t("policy.rules_found", ["n": kept, "d": dropped])
    guard let pages else { return found }
    return "\(found) \(S.t("booklet.pages_line", ["read": pages.read, "left": pages.left, "bad": pages.bad]))"
  }
}
