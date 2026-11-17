# iPhone app log (Highwater List)

Lane ios-highwater, branch `ios-app`. Simulator HybridHighwater26. Spec: SPEC-LOSS-LIST.md. Kit: `ios/Kit` (KIT_COMMIT e40a817).

## Milestone 1: the logic package

`ios/HighwaterLogic` ports `shared/logic/*.ts` (6a to 6m and the F1 to F8 plain code checks) to Swift. Tests read the
same `shared/fixtures` as the web tests: 15 golden files in `fixtures/logic`, the walkthrough CSV (byte for byte), the
24 row walkthrough claim, the F1 to F8 fake answers in `fixtures/ai`, and the 14 logic journeys of the 48 in `fixtures/journeys`.

Test first: the tests and a stub file (every function returned a plain default) went in first. Result against the
stub: 80 failed expectations and one crash (`Index out of range` in the F7 test), so the run was red. Then the real
code replaced the stub: `swift test` gives "Test run with 58 tests in 8 suites passed".

Notes:
- `OfferCheck.flatFlag` works the exact ratio test in `Decimal` (38 digits; the largest value is 24 digits) instead of
  128 bit integers. Same inequality, no rounding.
- `PersonalScan` and `QuoteCheck` match the web code character for character where the spec is exact.
