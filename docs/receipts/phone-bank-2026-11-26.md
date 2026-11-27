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

## Changes and checks

The phone note check keeps the person's words when the entire note expresses uncertainty. The new web replay first failed for the lamp, with 23 other cases passing. After the fix, all 24 passed. The existing logic test now checks both the phone refusal and the prior cloud result.

Android test classes are `com.midknightltd.highwaterlist.data.PhoneBankTest` and `com.midknightltd.highwaterlist.logic.AiChecksTest`. The full `testDebugUnitTest` run on the PC passed: 1063 tests, 0 failed.

For iOS, carry the uncertainty check to `ios/HighwaterLogic/Sources/HighwaterLogic/AIChecks.swift` and update the old lamp assertion in `ios/HighwaterLogic/Tests/HighwaterLogicTests/AIChecksTests.swift`. The service in `ios/HighwaterList/AI/AIService.swift` already passes the device source into the note check.
