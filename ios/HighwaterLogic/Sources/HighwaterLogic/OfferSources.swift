import Foundation

/// The pages the offer check cites, and the words it shows under each flag, read from
/// `shared/rules/offer-sources.json` (the web reads the same file).
public struct OfferSources: Sendable, Equatable {
  public struct Source: Sendable, Equatable, Decodable {
    public var id: String
    public var title: String
    public var url: String
  }

  private struct File: Decodable {
    var sources: [Source]
    var quotes: [String: String]
  }

  public let sources: [Source]
  public let quotes: [String: String]

  public init(sources: [Source], quotes: [String: String]) {
    self.sources = sources
    self.quotes = quotes
  }

  public init(url: URL) {
    let file = (try? Data(contentsOf: url)).flatMap { try? JSONDecoder().decode(File.self, from: $0) }
    self.init(sources: file?.sources ?? [], quotes: file?.quotes ?? [:])
  }

  /// The quote for a flag with the title of the page it comes from: "words (Title)". Empty when the file has no
  /// such quote, so no flag shows words the file does not hold.
  public func cited(_ key: String) -> String {
    guard let quote = quotes[key], let source = sources.first else { return "" }
    return "\(quote) (\(source.title))"
  }
}
