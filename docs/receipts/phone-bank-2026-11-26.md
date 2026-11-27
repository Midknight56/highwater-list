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

## Final note sweep and follow-up

The `SWEEP` log at `C:/Users/adria/projects/release-apks/probe/sweep-hwnote/highwater-list-sweep-log.txt` contains 27 raw note answers. Nine already had matching entries in the phone bank. The other 18 bring the bank to 36 note entries. The bike case returned the typed words before a model call, so this sweep had no raw bike answer to add.

| Note | Recorded answer | Expected after the fix |
| --- | --- | --- |
| `dunno` | The lamp is unknown. | `dunno` |
| `no idea` | The lamp has no idea. | `no idea` |
| `i think so?` | The lamp is missing. | `i think so?` |

Device answers now keep the person's words for uncertainty-only notes and for claims of loss, theft, or destruction that the note does not support. The other 24 recorded answers keep their logged outcomes. This includes the accepted chair answer, “The chair was damaged by my neighbor.” Notes with an actual item detail still go through the existing checks. Cloud answers and typed paths keep their existing behavior.

| Check | Before | After |
| --- | --- | --- |
| Browser phone bank (notes, letters, page) | 39 passed, 3 failed | 42 passed, 0 failed |
| Browser type check | | Passed |
| Browser unit tests, including the phone bank | | 604 passed, 0 failed |
| Shared unit tests | | 340 passed, 0 failed |

Android checks to run are `com.midknightltd.highwaterlist.data.PhoneBankTest`, `com.midknightltd.highwaterlist.logic.AiChecksTest`, and `com.midknightltd.highwaterlist.logic.DeviceNoteReplayTest`. The full `testDebugUnitTest` run then passed on the PC: 1,082 tests, 0 failures.

iOS now uses both the earlier uncertainty check and the new loss check. `AIChecksTests.swift` covers the device and cloud paths and reuses the shared wording cases. The iOS build and tests could not run on this PC.
