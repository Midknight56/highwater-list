import Foundation
import HighwaterLogic
import HybridKit
import HybridKitTesting
import Testing
@testable import Highwater_List

/// HW-IOS-GAPS 9.1 and 8.3 (R15, web too-big.test.ts, Android TooBigTest): each booklet part goes up as its own PDF
/// with a page map from the file's pages to the booklet's own numbers. On the free tier a booklet over the 250,000
/// input tokens per minute quota gets HTTP 429; it fails after 1 call as too big, onto the typed manual path, with no
/// rule cards. A small booklet that meets the same 429 is only rate limited and waits to try again.
@MainActor
struct BookletFileTests {
  static let quota429 = "You exceeded your current quota, please check your plan and billing details. * Quota exceeded for metric: "
    + "generativelanguage.googleapis.com/generate_content_free_tier_input_token_count, limit: 250000, model: gemini-3.5-flash-lite, "
    + "description: Generate content input tokens per minute limit exceeded on Free Tier. Please retry in 16.917853573s."

  @Test func eachPartGoesUpAsAPdfWithItsPageMap() async throws {
    let r = Rig(steps: [.answer(PolicyExportTests.cards(), source: .inCloud, model: "gemini-4-hydrogen")])
    r.cloudOn()
    guard case var .success(draft) = r.app.analyzeBooklet(url: PolicyExportTests.booklet) else { Issue.record("booklet not read"); return }
    r.app.toggle(1, in: &draft)
    await r.app.sendBooklet(draft, request: r.app.bookletRequest(draft))
    let sent = try #require(r.fake.requests.first)
    let pdf = try #require(sent.files.first)
    #expect(pdf.mimeType == "application/pdf" && pdf.data.starts(with: Data("%PDF".utf8)))
    #expect(sent.prompt.contains("\"file_page\":1") && sent.prompt.contains("\"original_page\":2"), "page 1 was left out: \(sent.prompt.suffix(120))")
    #expect(!sent.prompt.contains("\"original_page\":1"))
  }

  /// A booklet draft of `pages` pages of `words` words each, from the walkthrough file (only its text is sent).
  func draft(_ app: AppModel, pages: Int, words: Int) throws -> AppModel.BookletDraft {
    guard case var .success(d) = app.analyzeBooklet(url: PolicyExportTests.booklet) else { throw HybridError(.other) }
    var rng = SystemRandomNumberGenerator()
    let letters = Array("abcdefghijklmnopqrstuvwxyz")
    d.pages = (1...pages).map { n in
      let text = (0..<words).map { _ in String((0..<7).map { _ in letters[Int(rng.next(upperBound: UInt(letters.count)))] }) }.joined(separator: " ")
      return AppModel.BookletPage(number: n, text: "Section \(n). " + text, state: .selected)
    }
    return d
  }

  @Test func aBookletOverTheInputQuotaFailsAfterOneCallOntoTheManualPath() async throws {
    let r = Rig(steps: [.http(429, Self.quota429), .http(429, Self.quota429), .http(429, Self.quota429)])
    r.cloudOn()
    let d = try draft(r.app, pages: 20, words: 14_000)
    #expect(r.app.buildSendFile(d.selected).data.count >= 750_000, "bytes / 3 reaches the 250,000 token quota")
    let cards = r.app.cards.count
    await r.app.sendBooklet(d, request: r.app.bookletRequest(d))
    for _ in 0..<3 { await r.app.runQueue() }
    let job = try #require(r.app.jobs.first { $0.kind == "booklet" })
    #expect(r.fake.requests.count == 1, "one call, no retry")
    #expect(job.status == .failed && job.lastError == .tooLarge, "\(job.status) \(String(describing: job.lastError))")
    #expect(r.app.cards.count == cards, "no rule cards")
    #expect(S.t("booklet.failed") == "Could not read the booklet. Add your limits by hand.")
  }

  @Test func aSmallBookletWithTheSame429IsRateLimitedAndWaits() async throws {
    // One 429 for each model on the list: the list is spent, so the job waits for the quota.
    let r = Rig(steps: Array(repeating: .http(429, Self.quota429), count: 12))
    r.cloudOn()
    let d = try draft(r.app, pages: 1, words: 200)
    await r.app.sendBooklet(d, request: r.app.bookletRequest(d))
    let job = try #require(r.app.jobs.first { $0.kind == "booklet" })
    #expect(job.lastError == .rateLimited && job.status != .failed, "\(job.status) \(String(describing: job.lastError))")
    #expect(r.fake.requests.allSatisfy { $0.files.first?.mimeType == "application/pdf" })
  }
}
