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

## Milestone 2: the app, every screen of section 3, and the app tests

`ios/HighwaterList` (xcodegen, `project.yml`, product "Highwater List", iPhone only, signed `-`). All 24 screens of spec
section 3 are built by hand, in palette A (High Water), with Atkinson Hyperlegible Next and JetBrains Mono bundled (SIL OFL,
licence files in `ios/HighwaterList/Resources/Fonts`). Palettes B and C are one flag away (`-palette B`).

- Data: `LocalStore` (a JSON file per owner, schema checked before every write, kept out of backups), photos saved
  original first with their hash, the kit `SchemaGuard` on every record.
- AI: all eight calls go through the kit `HybridRouter` on the kit `FakeBackend` (`AI/AIService.swift`). F2 uses the
  `add_item` tool and a proposal sink actor, with the guided answer as the second try. Answers come from `DemoScript`
  (built from the input) so screens and tests run with no model and no network.
- Jobs: booklet read and price ranges run through the kit `CloudQueue` with a file job store.
- Tests: 64 app tests in the simulator (`HighwaterListTests`), 58 logic tests (`swift test`). Both green.

Faults the tests found while writing them (all fixed): the kit guard could not resolve `../enums.json` in `local/` and
`ai/` schemas (every photo, consent and prefs save failed); the letter did not fill its slots in the composed text;
a kept row needs a damage state (the schema says so, the form did not).

Kit and shared gaps, for the lead (not edited here):
1. `SchemaGuard` does not read `if`/`then` (item and rule card money and scope rules live there). `LocalStore.conditionalIssues`
   reads them in the app; a test proves 11 cases. `propertyNames` (work schema only) is unread and unused here.
2. `SchemaParity` compares `required` strictly, so a nullable field fails; the parity test takes nullable fields out of
   `required` first and ignores the one `type: string` line a shared enum lacks.
3. `ModelRequest` has no image or PDF attachment, so F1 (the reviewed crop) and F4 (the booklet part) send the prompt
   only. The screens, the checks and the sheet already carry the exact file; the kit needs an attachment field.
4. `KitConfig`, Remote Config, sign in and Firestore are not wired (lead, last). Until then `remoteFresh` is false and
   the cloud stays off; `-fakeCloud` turns on the scripted cloud for pictures.
5. Link Google and Sign in with Apple are shown as disabled buttons with one line saying they come with the cloud account.
6. The app links `HybridKitTesting` (for `FakeBackend`). The lead swaps the backend for `FirebaseBackend` and can drop it.

## Milestone 3: pictures, the icon, planted faults, done

- Pictures: 33 captures from the simulator in `docs/ios-screens/` (S01 to S24, each screen at least once, plus model missing,
  model downloading, offline, 320 wide at text scale 1.3, and palettes B and C). Made with `-seed -fakeCloud -screen <id>`
  (`-demo` drives S5, S6 and S13 by itself).
- Icon: drawn in code (`UI/Pictures.swift` AppMark, rendered by `-renderIcon`), in `Assets.xcassets/AppIcon.appiconset`.
  The PNG still carries an alpha channel; strip it before a store upload.
- Tests: 59 logic tests (`swift test`) and 64 app tests (simulator), both green on the final tree.
- Found by looking at the pictures and fixed: the seed was failing the schema rules (so rows and cards were missing from
  pictures), the ledger header wrapped, a button and the status chip clipped at 320 wide with large text, the built in
  letter ran two sentences together ("so far is X.A further"; `Letter.builtinBody` now puts the space in, with a logic
  test; the shared template text is unchanged, so the web letter still has the missing space, lead please look).

Three planted faults, each turned a test red (the file was put back after, and the suite is green again):

| Fault planted | Test that went red |
| --- | --- |
| `AppModel+AI.swift`: the personal details scan of a typed line removed | `AITests.aPersonalLineNeverReachesTheCloud` (the note and the device only route) |
| `LocalStore.swift`: the `if`/`then` rules of the schemas switched off | `DataTests.theRulesInsideIfAndThenAreEnforced` (6 issues) |
| `AppModel+Policy.swift`: the quote check on rule cards skipped | `PolicyExportTests.aQuoteThatIsNotInTheBookletIsDroppedAndCounted` (2 issues) |
| (logic) `Totals.swift`: rows that are not confirmed counted | `TotalsTests.totalsGolden` |

Not done, for the lead (the brief says so): Firebase config, App Check tokens, Remote Config fetch, sign in, Firestore sync,
the real `FirebaseBackend`, kit changes (see the gaps above), and the film. The fonts' licence files sit in
`ios/HighwaterList/Resources/Fonts`; `NOTICE` at the repo root is not mine to edit.

DONE
