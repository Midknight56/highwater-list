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

## Words from the shared file (17 Nov, words lane)

What changed:

- Every user facing line the shared file has a key for now goes through `S.t`, with the same keys as the web. The 68 new keys
  are read from the file already (it ships as a folder). Now used: `policy.at`, `policy.nothing`,
  `policy.limit_label`, `policy.missing`, `policy.under` (with "under by"), `booklet.pages_line`, `card.task_*`,
  `card.from_*`, `send.doubles`, `send.no_condition`, `send.no_photo`, `send.optional`, `send.export_kinds`,
  `export.paper_*`, `offer.held_back`, `up.feature_F1_photo` to `up.feature_F8_price`
  (the title of the S21 send sheet and the job names), `country.*` (`AppModel.countryName`), `pdf.*`, `delete.*`.
  Not used on the iPhone yet: `nav.tabs` (the tab bar has no label), `up.part` (no part counter), `letter.add_it`
  (no such button) and `delete.failed` (the iPhone delete is a local two step alert).
- Limit rows: one function, `limitWords(label:status:listed:limit:)`, gives over by, at the limit, under by and nothing
  listed with the file's words for the contents limit and for each sub limit. A sub limit with no amount shows its title.
- Offer screen: `offer.held_back` in place of "Held back X" plus `offer.ask`.
- Jobs: states use `ledger.waiting`, `common.reading`, `wait.cloud`, `wait.signal`, `common.done`. The booklet outcome
  line adds `booklet.pages_line` (pages read, left out, unreadable are kept in the job record).
- PDF: the contents list now has the web's 12 columns (Brand or model and What happened are their own columns), the app
  name as the title, `pdf.total_documented` and `pdf.total_estimated`, `pdf.group_row`, `pdf.each_estimate` in place of the
  star and its footnote, and `pdf.page` and `pdf.made_with` in the foot. Column widths and a wrapping header were
  checked on a rendered Letter page (one page for the walkthrough claim, nothing clipped). The letter PDF is unchanged.
- Default room names come from `labels.json`. A send request takes its title from its feature name.

Tests:

- `StringsOnlyTests` (app): scans `Screens`, `UI` and `Data` (not the seed or demo files) for a sentence in a string
  literal. A line ending `// words-ok` is skipped. It also fails on a key the code asks for that is not in the file, and
  on a missing `country.*` or `up.feature_*` key. **Red before the port: 247 lines. Green after: 0.**
- `WordsTests` (app, 4 tests): limit rows, held back line, country names, send titles, room names, job and booklet lines.
- `HighwaterListUITests` (new target, `UnfilledWordsTests`): launches `-seed -fakeCloud -screen <id>` for each of the 23
  screen flags of the picture script and fails on any element label with "{". **Red once**: `setup.example` put on the List
  screen with its `{amount}` unfilled, the test named `Example: {amount}` on 17 screens. Taken out, then green (252 seconds).
- Logic 68, app 82, UI 1. All green. Theme check PASS. The four gates PASS (internal names, model, public text, secrets).

Pictures: all 31 retaken (23 by the tool script, the other 8 with `-fresh -tourCard`, `-fresh -screen S2`, `-width 360`
for the two model states, `-width 320 -textScale 1.3`, `-offline`). Each changed one looked at next to its old version:
nothing clipped, nothing behind the tab bar, no "{". Words that read differently now:

| Screen | Before | Now |
| --- | --- | --- |
| S1 card 2 | This iPhone can read your notes itself. | This device can read your photos and notes itself. |
| S2 | title Your list, button Look at a walkthrough claim | Your claim, Walkthrough claim |
| S3 | Photos stay on this device line is the same; the due line | Proof of loss due 40 days left (Dec 27, 2026) |
| S7 | Brand or model (optional), Damage note, Price checked | Brand or model, What happened to it, I checked this price |
| S10 | X to Y. Suggested range. Check a store price. | Suggested range X to Y. Check a store price. |
| S11 | Contents limit X: Y listed, under by Z; Not in use yet. Tap to review. | Contents limit: Y listed, limit X, under by Z; Use this rule |
| S12 | Policy start (year, month, day), Policy end (year, month, day) | Policy start, Policy end |
| S13 | Policy booklet, Review what goes up, Pick a different file, 3 selected | Booklet, Make the send file, Pick the PDF, Selected: 3 |
| S15 | A draft is saved, PDF, CSV or both, 1 item has no condition | Used the standard letter., PDF, CSV, a "Good to add, not needed to send" line over the two optional lines |
| S16 | Your letter, Edit the words | Letter, Edit |
| S17 | Make the files | Make files |
| S19 | Ask again before text sends; cloud reason lines | Ask before each text send; Needs a fresh settings check online |
| S20 | Cloud help is not ready yet. Try again with signal. | Needs a fresh settings check online |
| S21 | Read your line; N KB of photos never sent | Typed line; N KB never sent |
| Offer | Held back X plus Ask the insurer what explains the difference | Held back X. You can ask for it when you replace the item and send the receipt. |

For the lead:

- Lines with no key. Each ends `// words-ok: no key` in the code. 110 lines, file, line, the words (a few are
  words the model reads, a log style text or a picture fill in, and say so in the marker):

| File | Line | Words |
| --- | --- | --- |
| `Data/AppModel+AI.swift` | 67 | Type a line first |
| `Data/AppModel+AI.swift` | 243 | Whole photo / Left half / Right half / Top half / Bottom half |
| `Data/AppModel+AI.swift` | 284 | Crop {} x {} pixels |
| `Data/AppModel+AI.swift` | 290 | Pick a room first |
| `Data/AppModel+AI.swift` | 303 | Nothing listed. Type the items. |
| `Data/AppModel+Claim.swift` | 26 | Pick 0 to 3 decimal places |
| `Data/AppModel+Claim.swift` | 139 | The name is up to 80 letters |
| `Data/AppModel+Claim.swift` | 143 | The note is up to 200 letters |
| `Data/AppModel+Claim.swift` | 148 | Use up to {} decimal places |
| `Data/AppModel+Cloud.swift` | 31 | Nothing to send |
| `Data/AppModel+Jobs.swift` | 95 | (see line) |
| `Data/AppModel+Jobs.swift` | 96 | (see line) |
| `Data/AppModel+Letter.swift` | 65 | Cause: \(claim?.cause ??  |
| `Data/AppModel+Policy.swift` | 102 | Page {} / Page {} (continued) |
| `Screens/ItemEditing.swift` | 57 | All rows are settled. |
| `Screens/S01Tour.swift` | 38 | Card {} of 3 |
| `Screens/S03List.swift` | 23 | Opens what was sent |
| `Screens/S03List.swift` | 102 | Spare room / The name is up to 40 letters |
| `Screens/S04Room.swift` | 16 | About {})) |
| `Screens/S04Room.swift` | 105 | Move up |
| `Screens/S04Room.swift` | 106 | Move down |
| `Screens/S04Room.swift` | 114 | ). Rename or delete. |
| `Screens/S04Room.swift` | 195 | Pick one |
| `Screens/S04Room.swift` | 197 | Pick one to go on. |
| `Screens/S05Photo.swift` | 54 | The photo you added |
| `Screens/S05Photo.swift` | 65 | Check each row |
| `Screens/S05Photo.swift` | 97 | This device has no camera. Pick a photo instead. |
| `Screens/S05Photo.swift` | 100 | The button that loads a built in photo (its words hold a word the public text gate bars) |
| `Screens/S05Photo.swift` | 123 | Part of the photo |
| `Screens/S05Photo.swift` | 124 | Review crop |
| `Screens/S05Photo.swift` | 125 | Could not make the crop. |
| `Screens/S06Line.swift` | 21 | What was here? / A line is up to 300 letters |
| `Screens/S06Line.swift` | 27 | (see line) |
| `Screens/S06Line.swift` | 45 | Check each row |
| `Screens/S06Line.swift` | 51 | microwave 2 years, 2 bar stools |
| `Screens/S07Item.swift` | 44 | New item |
| `Screens/S07Item.swift` | 46 | Brand and model |
| `Screens/S07Item.swift` | 75 | Fix the marked fields to save. |
| `Screens/S07Item.swift` | 223 | Use up to {} decimal places |
| `Screens/S09WhatElse.swift` | 39 | No more ideas for this room. |
| `Screens/S10Prices.swift` | 95 | {} prices suggested. No price found for {}. Type those. / {} prices suggested. Check each one. |
| `Screens/S11Policy.swift` | 109 | No dates yet. |
| `Screens/S11Policy.swift` | 168 | This rule is gone. |
| `Screens/S11Policy.swift` | 244 | Read the quote first. |
| `Screens/S11Policy.swift` | 245 | Tick the box to say it applies. |
| `Screens/S11Policy.swift` | 246 | Confirm the amount and pick the items or Whole claim. |
| `Screens/S11Policy.swift` | 247 | Pick what is due and how it counts. |
| `Screens/S11Policy.swift` | 255 | The booklet wrote: {} |
| `Screens/S11Policy.swift` | 265 | Pick the items this rule covers. A category is only a shortcut. |
| `Screens/S11Policy.swift` | 307 | The booklet wrote: {} |
| `Screens/S11Policy.swift` | 321 | Type a real date |
| `Screens/S11Policy.swift` | 323 | Read the rule. The app does no date math for this one. |
| `Screens/S12Page.swift` | 26 | Name on the policy |
| `Screens/S12Page.swift` | 28 | (see line) |
| `Screens/S12Page.swift` | 29 | If you have one |
| `Screens/S12Page.swift` | 59 | Use a number with up to {} decimal places |
| `Screens/S12Page.swift` | 66 | Type a real date |
| `Screens/S12Page.swift` | 67 | Type a real date |
| `Screens/S12Page.swift` | 69 | Too long |
| `Screens/S13Booklet.swift` | 21 | Saved. It will be read when the cloud has room, or when signal returns. |
| `Screens/S13Booklet.swift` | 26 | Pick the wording booklet only. Up to 14 MB and 1,000 pages. |
| `Screens/S13Booklet.swift` | 29 | The button that opens the built in booklet (its words hold a word the public text gate bars) |
| `Screens/S15Send.swift` | 51 | Not ready yet |
| `Screens/S15Send.swift` | 160 | Words (the {{SLOTS}} refill from your list) |
| `Screens/S15Send.swift` | 182 | Hide it |
| `Screens/S17Export.swift` | 29 | Write the letter first. |
| `Screens/S17Export.swift` | 130 | Paid in full |
| `Screens/S19More.swift` | 48 | Not ready |
| `Screens/S19More.swift` | 51 | Off. No model call leaves this device. |
| `Screens/S19More.swift` | 54 | Models: {}.joined(separator:  |
| `Screens/S19More.swift` | 62 | Off keeps rows on this device. Nothing is written to your account. |
| `Screens/S19More.swift` | 65 | Which side answered |
| `Screens/S19More.swift` | 71 | The walkthrough loads only into an empty list. |
| `Screens/S19More.swift` | 89 | This is the last step. |
| `Screens/S19More.swift` | 124 | Two questions first. Your answers stay on this device. |
| `Screens/S19More.swift` | 151 | The claim, \(counted(app.rooms.count,  / )), job status |
| `Screens/S19More.swift` | 172 | You have signal. / No signal. Everything on this device keeps working. |
| `Screens/S19More.swift` | 193 | Money: {}, {} decimal places |
| `Screens/S19More.swift` | 223 | Sign in |
| `Screens/S19More.swift` | 229 | Link Google and Sign in with Apple are added when the cloud account is set up. Until then your list is saved o |
| `Screens/S19More.swift` | 231 | Sign in with Apple |
| `Screens/S19More.swift` | 233 | Deletion: none in progress |
| `Screens/S19More.swift` | 255 | The copy holds your list and also private data: |
| `Screens/S19More.swift` | 258 | Your personal policy page: \(app.page == nil ?  |
| `Screens/S19More.swift` | 259 | Your letter: \(app.letter == nil ?  |
| `Screens/S19More.swift` | 260 | Original photos: {}, {} |
| `Screens/S19More.swift` | 294 | Proof of loss / Jewelry limit |
| `Screens/S19More.swift` | 308 | Type a real date |
| `Screens/S20Gate.swift` | 25 | Model: Apple Foundation Models |
| `Screens/S20Gate.swift` | 30 | Open Settings |
| `Screens/S20Gate.swift` | 32 | Check again |
| `Screens/S20Gate.swift` | 66 | The model did not answer. |
| `Screens/S21WhatGoesUp.swift` | 33 | The text, exactly as sent |
| `Screens/S21WhatGoesUp.swift` | 72 | The exact picture / The exact file |
| `Screens/S21WhatGoesUp.swift` | 89 | Before the first send |
| `Screens/S21WhatGoesUp.swift` | 158 | Last {} sends |
| `Screens/S21WhatGoesUp.swift` | 160 | Nothing has gone up. |
| `Screens/S21WhatGoesUp.swift` | 180 | Sync my list is on. / Sync my list is off. Nothing is written to your account. |
| `Screens/S21WhatGoesUp.swift` | 186 | Rule cards |
| `Screens/S22Ledger.swift` | 31 | {}: {} on this device, {} in the cloud, {} waiting, {} rejected by checks |
| `Screens/S22Ledger.swift` | 33 | An answer with no reported source counts in none of the columns. |
| `Screens/S22Ledger.swift` | 58 | Last error: {} |
| `Screens/S22Ledger.swift` | 84 | What it does not do |
| `Screens/S22Ledger.swift` | 85 | Where your data lives |
| `Screens/S22Ledger.swift` | 86 | The cloud |
| `Screens/S24Photo.swift` | 22 | The original photo. Pinch to zoom. |
| `Screens/S24Photo.swift` | 44 | No items yet. |
| `UI/Chrome.swift` | 30 | Highwater List |
| `UI/Chrome.swift` | 36 | Sync: {}. Opens the ledger. |
| `UI/Chrome.swift` | 146 | Getting the on device model |

- Where the web's key and the iPhone's meaning differ, the web's wording was used: `list.due` reads "Proof of loss due 40 days
  left" because the shared `words` already hold "40 days left" (the web shows the same); `up.kept_total` drops "of photos";
  the job state "Failed" and "Cancelled" kept their own words because the web maps them to `export.failed` and
  `common.cancel`, which read wrong as a job state.
- Words in `ios/HighwaterLogic` are outside the scan: `DueDates.words` ("Needs a date", "Read the rule", "N days left"),
  the offer cut text and the ready check. They are user facing and not in the file, or in the file under another name.
- `AppModel.lastError` ("Not saved. ...") is for logs and tests, no screen shows it.

## Lane ios hw left: rows and rules left out are shown (17 Nov)

Port of the web change on main 4a66da0. A row or rule that passes the schema and fails a content check is listed with
its reason, never dropped unseen.

### What changed

| Part | Change |
| --- | --- |
| Logic `AIChecks.swift` | `checkF2` returns `left` (`name`, `qty`, `ageYears`, `why` of name, qty or age) beside the rows. New `checkCards` returns `kept` and `left` (`kind`, `title`, `quote`, `why` of quote, amount or timing). Same order as the web: quote, then amount, then timing. An empty amount or timing text is no check, as on the web. |
| S6 typed line | `LineOutcome.dropped` is now the real count and `LineOutcome.left` holds the rows. The tool path (`ProposalSink`) lists rows it refused, once each. The guided path adds its own. `LineResult.added` carries `left`. S6 shows a tappable line (`line.left_out`) that opens a sheet (`line.left_title`) with each row and its reason (`line.why_name`, `line.why_qty`, `line.why_age`, `line.no_name`). |
| S11 booklet | `applyBooklet` uses `checkCards`. `BookletOutcome.left` keeps the rules. The result line is a button when there is a rule left out, also when every rule failed. It opens `booklet.left_title` with each rule, its reason (`booklet.why_quote`, `booklet.why_amount`, `booklet.why_timing`) and its quoted words. |
| Toast check | The app has two lines like a toast. The S6 "Put in" undo sits inside its own sheet: it shows. The merge undo ("Merged. Undo") was drawn on the list only, so it hid behind the S8 sheet where the merge happens. Fixed: `MergeUndoLine` shows on the list and at the top of the S8 sheet. |
| Words | Every new line goes through `S.t` with the keys above. No new keys, no change in `shared/`. |
| Debug launch flags | `-demoLeftOut`, `-demoLeftRules`, `-demoLeftSheet`, `-demoMerge`. They are for pictures and UI tests, like `-demo`. |

`booklet_result.left` on iPhone is `AppModel.lastBooklet.left`. The iPhone keeps `lastBooklet` in memory only, as before, so the list of rules left out is gone after a restart, like the result line.

### Tests, each shown red on the old code

| Test | Red on the old code |
| --- | --- |
| Logic `f2ARowLeftOutIsListedWithItsReason`, `f2OneInventedNameOneUnstatedNumberAndOneGoodRow`, `f2NothingLeftOutWhenEveryRowPasses`, `f2InputIsData`, `f2InventedCountOrAgeIsRejected` | Old source: build fails, `AIChecks.LeftRow` and the `left` value do not exist. |
| Logic `cardsLeftOutAreListedWithQuoteAmountOrTiming`, `aCardThatFailsQuoteAndAmountIsLeftOutForItsQuote` | Old source: build fails, `type 'AIChecks' has no member 'checkCards'`. |
| App `aRowThatFailsAContentCheckIsCountedAndListedBesideTheGoodRow`, `theLeftOutLineAndItsSheetReadTheSharedWords`, `aRowTheToolPassRefusedIsListedToo` | With the pass through put back to `left: []` (the old `dropped: 0` behaviour): all three fail. |
| App `aRuleLeftOutIsKeptWithItsReasonAndTheSheetListsIt`, `anAmountOrATimeLimitThatIsNotInTheQuotedWordsIsListedWithThatReason`, `whenEveryRuleFailsTheCheckTheRulesAreStillListed` | With `BookletOutcome.left` put back to `[]`: all three fail. |
| UI `testTheTypedLineShowsTheLeftOutRowAndItsReason` | `left: []` in `readLine`: "no left out line". |
| UI `testTheBookletResultOpensTheRulesLeftOut` | Result line back to plain text: fails. |
| UI `testTheMergeUndoLineShowsInsideTheDoublesSheet` | `MergeUndoLine` taken out of S8: "the undo line is hidden behind the sheet". |

One test of mine was too weak at first: a button behind a sheet is still in the accessibility tree, so the merge test now needs a button that can be tapped. A second finding: the merge test needs `-fresh`, because the first run merges the only pair and saves it, and later runs on the same simulator find no pair.

### Done bar

| Check | Result |
| --- | --- |
| `cd ios/HighwaterLogic && swift test` | PASS, 73 tests |
| App tests on EF1FE33D | PASS, 89 tests (includes `StringsOnlyTests`) |
| UI tests on EF1FE33D | PASS, 4 tests (3 new, plus `UnfilledWordsTests` over every main screen) |
| `ios-theme-check.sh` | PASS |
| `internal_names`, `model`, `public_text`, `secrets` gates | PASS, PASS, PASS, PASS |

### Pictures (looked at each one, `docs/ios-screens/`)

| File | What it shows |
| --- | --- |
| `S06-left-out.png` | S6 with the line "1 item left out. It was not in your words." and the rows under it. |
| `S06-left-out-sheet.png` | The sheet "Left out" with "diamond ring" and "This name is not in your words." |
| `S11-left-rules.png` | S11 with the result line "2 rules found, 2 dropped." as a button with a chevron. |
| `S11-left-rules-sheet.png` | The sheet "Rules left out" with two rules, each with its reason and quoted words. |
| `toast-before-S8-merge.png` | Before: S8 after a merge, no undo line in the sheet. |
| `toast-after-S8-merge.png` | After: "Merged. sofas" with Undo at the top of the sheet. |

Nothing is clipped. No sheet sits behind the tab bar.

### Not done, and why

- The S11 pictures use the seeded outcome (`-demoLeftRules`), not a real booklet run. The real run is covered by the three app tests on the scripted backend.
- No push. The owner merges.

## Real model lane (17 Nov): no scripted model in a release build

### What changed

- `Launch.swift`, `DemoScript.swift` and every `HybridKitTesting` import are inside `#if DEBUG`. A release build reads no launch flag.
- `AppModel` with no backend: debug with `-fakeModel` gets the scripted model; everything else calls `HybridStart.backend(appCheck:remoteDefaults:)` (`.debug` in DEBUG, `.appAttest` in release). With no config in the bundle, or in a unit test process, that is `NoModelBackend`, the gate reads `missing(unknown)` and S20 shows "No on device model on this iPhone right now."
- `project.yml`: `HybridKitFirebase` linked, post build script `copy-firebase-config.sh highwater-list`. `GoogleService-Info.plist` is in `.gitignore` and only in the built app.
- After start, `connectCloud()` signs in and fetches Remote Config. When it works: `markFetched`, `remoteFresh = true`, and `cloud_enabled` from the fetch decides if the cloud is on (`remoteCloudEnabled`, region condition `cloud_allow_region`).
- Cloud model lists come from Remote Config keys `cloud_models_light` and `cloud_models_heavy` through the kit's `KitConfig.modelList`. Defaults are read from `shared/tables/model-allowlist.json` (`AI/ModelLists.swift`). No model name is typed in Swift now. The queue uses the heavy list for F4 and the light list for the rest.
- S20: the "Model: Apple Foundation Models" line is removed. The chip and the model name come from the answer's source, not from the button.
- UI tests pass `-fakeModel`. New debug flag `-cloudConsent` (consent only, no scripted fetch). New `tools/ios-release-fake-check.sh`.

### Red first (old code)

| Test | Old code |
| --- | --- |
| `RealBackendTests/noBackendMeansNoModelBackendNotTheScriptedOne` | FAILED (backend was `FakeBackend`) |
| `RealBackendTests/theGateIsNotReadyWithNoBackend` | FAILED (gate ready) |
| `RealBackendTests/aTypedLineWithNoBackendGivesNoModelRows` | FAILED (scripted rows, no failure) |
| Release build | Built (`BUILD SUCCEEDED`), so the grep is the red proof: `sh tools/ios-release-fake-check.sh` printed 24 lines of `FakeBackend`, `DemoScript`, `HybridKitTesting` and `Launch.demo*` outside `#if DEBUG` in `AIService.swift`, `DemoScript.swift` and `AppModel.swift`, exit 1 |

### Green

| Check | Result |
| --- | --- |
| `swift test` in `ios/HighwaterLogic` | PASS, 73 tests |
| App tests on EF1FE33D | PASS, 93 tests (89 plus 4 new) |
| UI tests on EF1FE33D | PASS, 4 run, plus `RealModelProofTests` (2, skipped without the token) |
| Release build, last line | `** BUILD SUCCEEDED **` |
| `sh tools/ios-release-fake-check.sh` | `ok: no scripted model code outside #if DEBUG` |
| `ios-theme-check.sh` | PASS |
| `internal_names`, `model`, `public_text`, `secrets` gates | PASS, PASS, PASS, PASS |

### Two real calls (free tier, no loops, token only through the environment)

| Call | Screen | Result |
| --- | --- | --- |
| Device | S6, line "microwave 2 years, 2 bar stools" | Row "microwave" with the chip "On this device". Source `device`, no model name (Apple model). 13.9 s test time. |
| Cloud | S20, "Try cloud" then Send, locale en_CA | Chip "In the cloud", model `gemini-3.5-flash-lite`, 1,940 ms. The Try cloud button turned on only after the real Remote Config fetch. |

No App Check or HTTP error on either call. The token is not in any log or picture (grep of the test log for it: 0 hits).

Pictures (looked at each one, `docs/ios-screens/`):

| File | What it shows |
| --- | --- |
| `real-device-line.png` | S6 after the real device call: "Put in Kitchen", "Check each row", row "microwave" with the device chip, age 2. The keyboard hides the second row. |
| `real-cloud-call.png` | S20 with the cloud answer: cloud chip, 1,940 ms, `gemini-3.5-flash-lite`, three kitchen things. |

### Open points for the owner

- `shared/tables/model-allowlist.json` is a flat list with no light and heavy split, so both defaults are the whole list in file order. Before a fetch the cloud is off, so a default list never reaches a call. After a fetch the template lists decide. A split in `shared/` would make the default exact.
- The repo's `firebase/remoteconfig.template.json` heavy list (three names) differs from the copy in the private configs folder (one name). Not touched here.
- The cloud answer on S20 shows the model's own markdown stars (`**Refrigerators**`). It is the test sentence, not an app feature, and I left it.
- `HybridKitTesting` is still linked into the release binary (class names only, no app code uses it). Dropping the link needs a per configuration dependency, which `project.yml` cannot say.
- No push. The owner merges.

DONE

## Words from keys, no fixed date, greyed buttons say why (lane for the iPhone words, 17 Nov)

Brief: the iPhone keys lane brief in the kit docs. Branch `ios-app`. Nothing pushed.

### 1. The 109 lines with no key now read their keys

Marked lines (`// words-ok: no key`) in `Screens/`, `UI/` and `Data/`: 110 before, 7 now.

| Left | Why it stays |
| --- | --- |
| `S19More.swift:229` "Link Google and Sign in with Apple ..." | iPhone only, names Sign in with Apple |
| `S19More.swift:231` "Sign in with Apple" button | iPhone only |
| `S20Gate.swift:30` "Open Settings" | iPhone only, opens iOS Settings |
| `S06Line.swift:59` demo line "microwave 2 years, 2 bar stools" | DEBUG only, never shown to a person |
| `S17Export.swift:53` "Pick what to make first." | greyed button reason, no key in the shared file (see "For the lead") |
| `S10Prices.swift:31` "Every row has a price. Check each one." | same |
| `S07Item.swift:149` "Type a few words first." | same |

("Model: Apple Foundation Models" on S20 is gone from the screen already.)

What changed beyond swapping literals:

- `HighwaterLogic` has `LogicWords` (in `Sentences.swift`). Due dates, the letter, the CSV and the byte line read keys from it. In the app `S.table` and `LogicWords.table` are one table. The logic tests load the shared table from `Shared.swift` on first use of `sharedURL`.
- `AppInfo` (in `Data/Words.swift`) reads `shared/tables/app.json`: the top bar title and the export app name use it.
- `AppModel.Crop` cases are ids now; the words come from `photo.crop_*` through `label`.
- The cloud payload shown for F6 (the letter) was "Cause: ... Requests: ...". It is now the real prompt, built from `shared/prompts/f6_letter.txt`, so "exactly as sent" is true. The ask words come from `Letter.Ask.words`, the same words as the web (`more time to complete the list`, not `more time`). The device call uses the same words.
- Count forms go through the shared plural rule (`up.sync_what`, `prices.applied_none`, `booklet.pick_line` and the rest).

### 2. No fixed date in shipped code

`wiring_gate --platform ios`: FAIL (6) before, PASS now. The six hints (S11Policy 327 and 331, S12Page 32 and 33, S19More 190 and 297) are built by `Dates.example(daysFromToday:)` from today. The checkF5 warning stays (F5 has no model call on iPhone by design).

### 3. Greyed main buttons

New part `MainButton` in `UI/Components.swift`: the button is greyed, the reason sits right under it, and a tap on the greyed button or on the reason points to the place. Pointing is `Fix.point(id)` (scroll to the field and outline it for 6 seconds, `T.pointSeconds`) or `Fix.open { ... }` (open another screen). A busy app shows a labelled spinner (`busy:`) and no tap target. `ScreenFrame` and `PointingScroll` can hold a pinned `bar`, so the button and its reason stay in view above the tab bar (rule card and Send sheet).

Every `.disabled` in `ios/HighwaterList`, listed:

| Screen | Button | Greyed when | Now |
| --- | --- | --- | --- |
| S17 Export | Make files | nothing ticked; letter ticked but not written | reason under it; points to the options, or opens the letter. Test. |
| S08 Doubles | Same item | price, note or 12 photos not picked | reason under it; points to the choice. Test (price). |
| S10 Prices | Suggest prices | every row already has a price | reason; points to the first row. App busy: "Reading" spinner. Test. |
| S07 Item | Write it for me | note empty | reason; points to the note field. Busy: "Writing" spinner. Test (new item). |
| S11 Rule card | Use this rule | quote not read, box not ticked, amount or date missing | reason pinned under it; points to the row or field. Test. |
| S03 Add room | Add room | name empty or over 40 | reason; points to the name. Test. |
| S06 Line | Add | nothing typed or over 300 | reason; points to the field. Busy keeps its Stop button. Test. |
| S21 Send sheet | Send | two questions open, picture tick missing | reason pinned under it; points to the question or tick. Test (questions). |
| S19 Eligibility sheet | Continue | question not answered | reason; points to the question. Test. |
| S19 Typed rule sheet | Add | name empty | reason; points to the name. Test. |
| S13 Booklet | Make the send file | no page kept | reason (was a line above the button); points to the pages. Test. |
| S04 Damage choice | Keep | nothing picked | reason; points to the choice. Test. |
| S20 Gate | Try it | no device model | reason names the model state; app busy: spinner. No pointing. |
| S20 Gate | Try cloud | a cloud check fails, or no signal | reason names the check; opens More when the fix is there (switch off, answers missing). Test. |
| S22 Ledger | Try now | no signal, or the cloud asked for a wait | reason names it ("0 bars", "Next try 3:00 PM"). No pointing. |
| S05 Photo | Take photo | no camera | reason moved to sit right under the button (it was under the Pick photo button). |

Already named, not changed: S19 Walkthrough claim (reason line under it), S19 Sign out and Sign in with Apple (secondary, placeholder, a line above says why), S13 page tick boxes and S06 field while busy (not main buttons), S02 Start my list (never greyed: it checks on tap and shows each error). No other `.disabled`, `opacity` or `allowsHitTesting(false)` greys a main action.

### Tests

| Check | Red first (old code) | Now |
| --- | --- | --- |
| `swift test` (logic package), new `LogicWordsTests` | `noSentenceIsTypedInTheLogicFiles` fails on the old sources | 76 tests, 11 suites, pass (6 runs in a row, no race) |
| App tests, `StringsOnlyTests.onlyIPhoneOnlyLinesKeepTheNoKeyMark` | fails: 110 marked lines | pass: 7 marked lines, only the ones above |
| App tests, new words and date tests in `WordsTests` | `Dates.example` did not exist | 97 tests, 9 suites, pass |
| `wiring_gate --platform ios` | FAIL (6) | PASS |
| UI `GreyedTests`, 14 tests (one per pointing button, plus the letter and cloud opens) | all 13 that existed then failed on the old code (no reason line, no flags); the 14th was added after | 14 pass |
| All UI tests | | 18 pass, 2 skipped (`RealModelProofTests` needs the App Check token and was not asked for here) |

Each pointing test checks the reason text under the button, a tap on the greyed button outlines the field, the outline goes, and a tap on the reason outlines it again.

Two things the tests found: the six first failures were a stale store in the simulator (the tests now launch with `-fresh`); and the rule card's "Use this rule" and its reason sat below the fold, so they are pinned now. New debug flags: `-noLetter`, `-screen S3add`, `Srule`, `Sdamage` (all DEBUG only).

### Done bar

| Check | Result |
| --- | --- |
| Release build | `** BUILD SUCCEEDED **` |
| `sh tools/ios-release-fake-check.sh` | `ok: no scripted model code outside #if DEBUG` |
| `ios-theme-check.sh` | PASS |
| `internal_names`, `model`, `public_text`, `secrets` gates | PASS, PASS, PASS, PASS (the public text gate had failed on one older line of this log; reworded) |
| `wiring_gate --platform ios` | PASS |

Pictures on the smallest phone (an iPhone SE, 3rd generation, own simulator `HighwaterSE26`), each looked at, in `docs/ios-screens/`: `greyed-se-line.png`, `greyed-se-prices.png`, `greyed-se-doubles.png`, `greyed-se-room.png`, `greyed-se-damage.png`, `greyed-se-send.png`. Each shows the greyed button with its reason right under it, nothing clipped, nothing behind the tab bar. The first Send picture had the reason at the very bottom edge; the pinned bar fixed that and the picture was retaken.

### For the lead: lines with no key

| File | Words | Where used |
| --- | --- | --- |
| `Screens/S17Export.swift:53` | Pick what to make first. | reason under Make files with nothing ticked |
| `Screens/S10Prices.swift:31` | Every row has a price. Check each one. | reason under Suggest prices when no row needs one |
| `Screens/S07Item.swift:149` | Type a few words first. | reason under Write it for me with an empty note |

Keys reused for the other reasons: `export.letter_first`, `doubles.pick_price`, `doubles.pick_note`, `doubles.pick_photos`, `card.why_*`, `item.name_error`, `common.name_long`, `line.empty`, `line.long`, `up.adult`, `up.pick_country`, `up.image_tick`, `more.cloud_reason_age`, `booklet.one_page`, `room.pick_to_go`, `ledger.next_try`, `chip.offline`.

### Open points

- `item.brand` is used as the hint of the Brand field too, as the lead's table says ("Brand or model"); the label and the hint now read the same.
- The S19 Cloud help switch answers a tap on its right edge (the switch itself), not a tap in the middle of the row. That was already so; the test taps the switch.
- No push. The owner merges.

DONE
