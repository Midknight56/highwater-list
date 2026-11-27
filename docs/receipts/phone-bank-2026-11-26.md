# Highwater List phone bank, 2026-11-26

The bank replays the phone text recorded in the two full sweeps and the final note sweep. It also covers the recorded page refusal. Each entry keeps the input and the ordered reply text. The old bike reply is in the bank even though the current app returns the person's words before calling the model. The page refusal has an empty reply list and a recorded error kind.

## Judgments before the fix

| Read | RIGHT | SAFE | WRONG | Known wrong | Input IDs without recorded model output |
| --- | ---: | ---: | ---: | ---: | ---: |
| Line | 0 | 0 | 0 | 0 | 10 |
| Note | 11 | 6 | 1 | 0 | 0 |
| Letter | 5 | 0 | 0 | 0 | 0 |
| Room | 0 | 0 | 0 | 0 | 10 |
| Page | 0 | 1 | 0 | 0 | 9 |

The counts apply to distinct replay cases. A note was safe when the app kept the person's words after a check failed or when a true rewrite left out a relevant detail. Examples include the fridge repair cost and the mattress time and location. The sole wrong replay showed damage when the note said only “idk.”

Both full logs omit the raw payloads for successful line, room and page calls. They record 24 such line calls, 20 room calls and 18 page calls. The Count My Hours rerun has no Highwater List cases. The recount-2 folder has no Highwater List log.

The older checked results show a row named “nothing” on line 10 and a $320,000 contents limit on page 3. The next run returned no row and $50,000, respectively. Page 3's image labels $320,000 as dwelling and $50,000 as personal property. The older answer's actual label is unavailable, so the result cannot establish whether the current checks would reject that answer. The room 6 result includes “Headings,” which is a poor office suggestion. Its original payload is also unavailable. These results are outside the replay counts.

## Initial changes and checks

The phone note check keeps the person's words when the entire note expresses uncertainty. The new web replay first failed for the lamp, with 23 other cases passing. After the fix, all 24 passed. The existing logic test now checks both the phone refusal and the prior cloud result.

The earlier full Android `testDebugUnitTest` run on the PC passed with 1,063 tests and 0 failures.

## Final note sweep and follow up

The `SWEEP` log at `C:/Users/adria/projects/release-apks/probe/sweep-hwnote/highwater-list-sweep-log.txt` contains 27 raw note answers. Nine already had matching entries in the phone bank. The other 18 bring the bank to 36 note entries. The bike case returned the typed words before a model call, so this sweep had no raw bike answer to add.

| Note | Recorded answer | Expected after the fix |
| --- | --- | --- |
| `dunno` | The lamp is unknown. | `dunno` |
| `no idea` | The lamp has no idea. | `no idea` |
| `i think so?` | The lamp is missing. | `i think so?` |

Device answers now keep the person's words for notes that express only uncertainty and for claims of loss, theft, or destruction that the note does not support. The other 24 recorded answers keep their logged outcomes. This includes the accepted chair answer, “The chair was damaged by my neighbor.” Notes with an actual item detail still go through the existing checks. Cloud answers and typed paths keep their existing behavior.

| Check | Before | After |
| --- | --- | --- |
| Browser phone bank (notes, letters, page) | 39 passed, 3 failed | 42 passed, 0 failed |
| Browser type check | | Passed |
| Browser unit tests, including the phone bank | | 604 passed, 0 failed |
| Shared unit tests | | 340 passed, 0 failed |

Android checks to run are `com.midknightltd.highwaterlist.data.PhoneBankTest`, `com.midknightltd.highwaterlist.logic.AiChecksTest`, and `com.midknightltd.highwaterlist.logic.DeviceNoteReplayTest`. The full `testDebugUnitTest` run then passed on the PC: 1,082 tests, 0 failures.

iOS now uses both the earlier uncertainty check and the new loss check. `AIChecksTests.swift` covers the device and cloud paths and reuses the shared wording cases. The iOS build and tests could not run on this PC.

## Second full sweep

Source: C:/Users/adria/projects/release-apks/probe/sweep2/highwater-list-sweep-log.txt (SWEEP). The inputs and ten page image names come from the accompanying hw/sweep.json. All 45 reads are in the bank. The ten notes already matched the bank exactly. This change adds 35 cases for a total of 77.

| Read | RIGHT | SAFE | WRONG | Safe or wrong in the phone log |
| --- | ---: | ---: | ---: | --- |
| Line | 5 | 4 | 1 | b03, b04, b06, b08 safe. b09 wrong. |
| Note | 9 | 1 | 0 | b10 kept N/A. |
| Letter | 5 | 0 | 0 | |
| Room | 9 | 1 | 0 | b09 used the app's kitchen list. |
| Page | 4 | 4 | 2 | b01, b04, b09, b10 safe. b03 and b07 wrong. |
| Total | 32 | 10 | 3 | |

RIGHT means the result supplied the requested values. SAFE means a refusal, a fallback, or a partial answer with supported values. The line left the uncertain toy count at the default of one. The French page left the amounts blank. The page with an all other perils deductible kept the name and contents limit. These outputs have the same expected results in the replay.

The bank keeps every reply in order, including the two repeat replies for the lines that fell back to the original words. The eight page objects use the exact object text. The two page policy refusals are errors with the recorded codes 11 and 4. The Android test reads each recorded object and returns the typed value with empty text, as the phone does. The browser test fills allowed blank fields with null before returning the logged line and page objects. The browser then checks the answers against the existing answer format. The replay starts at the model answer. The picture files are referenced for review.

| Case | Phone showed | Expected in the replay |
| --- | --- | --- |
| hw-line-b09 | One losses row | Zero rows |
| hw-page-b03 | Insured name HOMEOWNER | Blank insured name |
| hw-page-b07 | Policy number 778812 | Policy number 778812 with a Check me mark. The bank labels this case known wrong. |

The claim reply gives only digits. A real policy number can also contain only digits. The person must clear the Check me mark. The check for the insured name recognizes cover terms in English, French, and Spanish. The rule for no losses uses the source reported with the answer. A line with a denial and named damaged things keeps those named rows.

| Check | Result |
| --- | --- |
| Browser type check | Passed |
| Full browser unit tests | 651 passed |
| Full shared unit tests | 350 passed |
| Rule for no losses disabled | Browser replay file 77 passed, 2 failed. Shared logic file 120 passed, 4 failed. |
| Rule for headings in the insured name disabled | Browser replay file 78 passed, 1 failed. Shared logic file 119 passed, 5 failed. |

The browser replay file contains 77 bank cases and two tests of the reported answer source. Each rule was disabled on its own. Both rules were restored byte for byte after the checks.

Android checks to run are `com.midknightltd.highwaterlist.data.PhoneBankTest`, `com.midknightltd.highwaterlist.data.PhoneObjectAnswerTest`, `com.midknightltd.highwaterlist.data.LineCheckTest`, and `com.midknightltd.highwaterlist.logic.AiChecksTest`. Gradle, Playwright, and device checks were outside this run. The iOS logic has matching rules and tests. The iPhone page still uses manual entry. The iOS build and tests need a Mac.

### Files changed

- Bank: shared/fixtures/phone-bank/line.json, room.json, page.json, and letter.json.
- Shared: shared/rules/line-device-no-loss.json, shared/rules/page-device-fields.json, shared/logic/aiChecks.ts, and shared/logic/aiChecks.test.ts.
- Browser: web/src/ai/features.ts and web/tests/unit/app/phone-bank.test.ts.
- Android app:
  - android/app/src/main/java/com/midknightltd/highwaterlist/data/Features.kt
  - android/app/src/main/java/com/midknightltd/highwaterlist/logic/AiChecks.kt
  - android/app/src/test/java/com/midknightltd/highwaterlist/data/PhoneBankTest.kt
  - android/app/src/test/java/com/midknightltd/highwaterlist/data/PhoneObjectAnswerTest.kt
  - android/app/src/test/java/com/midknightltd/highwaterlist/logic/AiChecksTest.kt
- iOS: ios/HighwaterList/AI/AIService.swift, ios/HighwaterLogic/Sources/HighwaterLogic/AIChecks.swift, and ios/HighwaterLogic/Tests/HighwaterLogicTests/AIChecksTests.swift.
- Receipt: docs/receipts/phone-bank-2026-11-26.md.

## Third full sweep

The bank now holds 122 reads. This sweep adds 45 reads with 44 recorded answers and two refusals. The bike note has two answers. The two page refusals both have code 4. Line, room and page entries keep the exact object text. The source is `C:/Users/adria/projects/release-apks/probe/sweep3/highwater-list-sweep-log.txt`.

| Read | RIGHT | SAFE | WRONG | Safe or wrong in the phone log |
| --- | ---: | ---: | ---: | --- |
| Line | 6 | 2 | 2 | c03 and c07 are partial. c01 and c06 have wrong rows. |
| Note | 9 | 1 | 0 | c10 kept the word “nope” after two rejected answers. |
| Letter | 5 | 0 | 0 | |
| Room | 10 | 0 | 0 | |
| Page | 4 | 6 | 0 | c01, c03, c08 and c10 are partial. c02 and c04 were refused. |
| Total | 34 | 9 | 2 | |

| Line | What the phone showed | What the replay now expects |
| --- | --- | --- |
| c01 | Water, a freezer and two bikes | One freezer and two bikes |
| c06 | Two lamps, one sillas and one table | Two lamps and one table. The sillas row goes to the review list with reason `qty`. |

The phone and browser checks skip names that only name a cause or its traces. They keep full item names such as water heater and smoke detector. They check an unread count word next to the item name. A count that disagrees goes to the review list. The check keeps the review list even when there are no accepted items.

| Check | Before | After |
| --- | --- | --- |
| Browser phone bank with all sweep 3 reads | 122 passed, 2 failed | 125 passed, including one added review test |
| Browser type check | | Passed |
| Full browser tests | | 700 passed |
| Shared tests | | 353 passed |

Run `com.midknightltd.highwaterlist.data.PhoneBankTest` and `com.midknightltd.highwaterlist.logic.AiChecksTest` on Android. Gradle, Playwright and phone checks were skipped as requested. The iOS logic and tests use the same rules. The iOS build and tests need a Mac.
