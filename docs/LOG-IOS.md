# iPhone app log (Highwater List)

iPhone lane, branch `ios-app`. Simulator HybridHighwater26. Kit: `ios/Kit` (KIT_COMMIT 67e26f7).

## Milestone 1: the logic package

`ios/HighwaterLogic` ports `shared/logic/*.ts` and the plain code checks to Swift. Tests read the
same `shared/fixtures` as the web tests: 15 golden files in `fixtures/logic`, the walkthrough CSV (byte for byte), the
24 row walkthrough claim, the F1 to F8 test answers in `fixtures/ai`, and the 14 logic journeys of the 48 in `fixtures/journeys`.

Test first: the tests and a stub file (every function returned a plain default) went in first. Result against the
stub: 80 failed expectations and one crash (`Index out of range` in the F7 test), so the run was red. Then the real
code replaced the stub: `swift test` gives "Test run with 58 tests in 8 suites passed".

Notes:
- `OfferCheck.flatFlag` works the exact ratio test in `Decimal` (38 digits; the largest value is 24 digits) instead of
  128 bit integers. Same inequality, no rounding.
- `PersonalScan` and `QuoteCheck` match the web code character for character where the rule is exact.

## Milestone 2: the app, every screen, and the app tests

`ios/HighwaterList` (xcodegen, `project.yml`, product "Highwater List", iPhone only, signed `-`). All 24 screens are built by hand, in palette A (High Water), with Atkinson Hyperlegible Next and JetBrains Mono bundled (SIL OFL,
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

## Milestone 4: theme lane (17 Nov)

Ruling: every colour, size, radius, spacing value and icon lives in the theme files, and the redesign is a theme swap.

- Theme check (`tools/ios-theme-check.sh`, run as in the brief): 171 hits before, `PASS` now. The owner tightened the check
  twice while I worked (it now also reads `systemImage:`, `.number(0)`, and any `size:`, `width:`, `height:` with a digit);
  the tree passes the last version.
- Palette B and C, the `-palette` flag and the palette fields only they used are gone. Palette A is the only theme and matches
  `web/src/ui/tokens.css` (a test reads that file and compares all 16 colours).
- Theme files: `UI/Theme.swift` now holds `T.space`, `T.size`, `T.radius`, `T.stroke`, `T.fade`, `T.glyph` (icon fonts), the
  money fonts by role, and `T.paper` (PDF ink and page sizes). `UI/Icon.swift` holds `T.icon` (every symbol name and the
  category icons). `UI/Pictures.swift` holds `SamplePhoto` (the seeded room photo and its colours).
- Three `// theme-ok` lines, each a log count (`.number(0)`), not a design value.
- Words: `Data/Words.swift` (`S.t(key, vars)`) reads `shared/tables/strings.en.json`. The brief says `shared/rules/`; the file
  is in `shared/tables/`. 396 words in views and the model now go through it, including the count forms for items, pairs
  and the Send checklist. `counted()` moved there from the theme file.
- Count forms: `Sentences.fill` in the logic package (forms first, then plain names, same as `shared/logic/fill.ts`).
  Tests for 0, 1 and 2 ("0 items", "1 item", "2 items"), for the real file, and for a bare count before a plural noun.
- Offer sources: `OfferSources` reads `shared/rules/offer-sources.json`. The offer check flags show the file's quotes with
  the page title. The About screen takes its words from the strings file and lists the sources from the file.
- `work.schema.json` without `propertyNames`: a new app test shows the store accepts a good work record and refuses a bad
  hash, a wrong feature, a wrong phase, a high attempt count, a wrong file path, an extra field and a missing field. The old
  parity exemption for `propertyNames` is removed, so a shared file that brings it back fails the test.
- Tests: 67 logic tests (`swift test`) and 69 app tests (simulator `EF1FE33D`), all green. Internal names gate: PASS.

Planted faults:

| Fault planted | Result |
| --- | --- |
| `Color(hex: 0xFF0000)` put into `S12Page.swift` | theme check `FAIL (1 hard coded values ...)`, then `PASS` after it was taken out |
| count form rule changed to "1 or less" in `Sentences.swift` | `countFormTakesOneOnlyForExactlyOne`, `wordsAfterTheCountFollowTheSameRule`, `theSharedFileGivesTheSameWordsAsTheWeb` red, green after |

Pictures: all 31 retaken in `docs/ios-screens/` (the tool script, plus the tour cards, setup, model missing, model
downloading, offline and 320 wide at text scale 1.3). 20 are byte for byte the same as before the change. I looked at the
other 11 next to their old versions: same look, nothing clipped, nothing behind the tab bar. Differences that are not from the
theme: the About screen (new words and the sources link), the rule card (a different seeded card each run, same layout), the
photo date line, the model states (retaken at width 360 on the room screen, the old ones were at another width). The two
palette pictures were removed.

For the lead:

- Some words in Swift differ from the strings file and were left as they are, so no behaviour changed: the limit rows
  (`limitWords`, "Jewelry, 3 items: ..." against the file's `policy.over` and `policy.under`), the booklet outcome line
  (the file's `booklet.partly` drops the "dropped" count), and the PDF text. Web and iPhone wording differ there.
- The Send checklist lines "has no condition" and "has no photo" and the held back line have no key in the file.
- The tour card 2 line for a device model says "This iPhone ..." in Swift and "This device ..." in the file; the Swift
  text is kept.

DONE

## Answer limits (17 Nov, evening)

- The cloud model refuses a guide schema with limits (HTTP 400 "too many states"). The four answer types that can reach
  the cloud (F1 photo rows, F2 line rows and the add_item tool, F4 rule cards, F8 prices) now carry no ranges and no
  most counts. F7 runs on the device only and keeps its guide.
- `AnswerBounds` checks each answer against its shared schema in `shared/schemas/ai/`, limits kept. One value out of
  its limits refuses the whole answer; the router asks once more with the limit named, then the feature shows its plain
  failed state. A tool row out of its limits is rejected to the model, and too many rows in all refuse the tool answer,
  so the guided ask runs.
- `BoundsTests`: the guide schemas hold no limit words; 9 photo rows are refused and the retry names "more than 8 items";
  two bad answers end in the failed state; a price above its limit is refused; a tool row with qty 5000 is rejected;
  nested nulls are filled before the check. With the F1 check taken out and a most count put back, 3 of them failed.
- The parity test now ignores a limit the shared file has and Swift lacks, since those live in the answer check.
- Tests: logic 68, app 75, all green.
