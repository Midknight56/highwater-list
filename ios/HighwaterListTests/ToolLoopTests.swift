import HighwaterLogic
import HybridKit
import Testing
@testable import Highwater_List

/// "I had about a dozen books": the device model offered books x 12 again and again, each refused, until the 90 s limit
/// (iPhone 16 Plus, 28 Nov: 92 s, 5 of 5). The tool must end the read after a few refusals.
struct ToolLoopTests {
  @Test func repeatedRefusalsEndTheToolRead() async throws {
    let line = "I had about a dozen books"
    let sink = ProposalSink()
    let tool = AddItemTool(line: line, rooms: [], sink: sink, counter: ToolCallCounter(), emptyName: nil)
    let books = AddItemTool.Arguments(name: "books", qty: 12, cat: "books_media_software", age_years: nil, room: nil)
    var refusals = 0
    var stopped = false
    for _ in 1...10 {
      do {
        let reply = try await tool.call(arguments: books)
        #expect(reply.hasPrefix("rejected"))
        refusals += 1
      } catch {
        stopped = true
        break
      }
    }
    #expect(stopped)
    #expect(refusals < ProposalSink.refusalLimit)
    #expect(await sink.rows.isEmpty)
  }
}
