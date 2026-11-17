import Foundation
import HighwaterLogic
import Testing

struct MoneyTests {
  @Test func parseGolden() {
    for c in cases("money_parse") {
      let input = c.input as! [String: Any]
      let r = Money.parse(input["text"] as! String, places: int(input["places"])!)
      var got: Int?
      if case let .success(v) = r { got = v }
      #expect(got == int(c.expect), "\(c.name)")
    }
  }

  @Test func capsAreTheSpecNumbers() {
    #expect(Money.unitMax == 99_999_999)
    #expect(Money.lineMax == 99_899_999_001)
    #expect(Money.claimMax == 199_799_998_002_000)
    #expect(Money.claimMax < 9_007_199_254_740_992)
  }

  @Test func plainAmountHasExactDecimals() {
    #expect(Money.plainAmount(45000, places: 2) == "450.00")
    #expect(Money.plainAmount(5, places: 2) == "0.05")
    #expect(Money.plainAmount(1250, places: 3) == "1.250")
    #expect(Money.plainAmount(77, places: 0) == "77")
  }

  @Test func majorToMinor() {
    #expect(Money.majorToMinor(20, places: 2) == 2000)
    #expect(Money.majorToMinor(0, places: 2) == nil)
    #expect(Money.majorToMinor(100_000_000, places: 0) == nil)
  }

  @Test func formatKeepsPlacesAndCurrency() {
    let usd = Money.format(329_000, currency: "USD", places: 2, locale: Locale(identifier: "en_US"))
    #expect(usd == "$3,290.00")
    let yen = Money.format(24, currency: "JPY", places: 0, locale: Locale(identifier: "en_US"))
    #expect(yen.contains("24"))
  }
}
