# Privacy tests: each shown failing first

`web/tests/unit/privacy.test.ts`, 17 Nov 2026. Each row breaks one thing, runs the file, then puts it back.

| Break | Test that failed |
| --- | --- |
| Row `error_shown` renamed in PRIVACY.md | every event in the table is listed in PRIVACY.md |
| S01 logs `tour_begin`, not in the events table | every event the code logs is in the table |
| `room_add` gains a value `room_name` | no value can hold free text, an id or a time |
| The 0 to 999 check in `web/src/app/telemetry.ts` turned off | a number above 999, a negative or a fraction is refused |
| The event log entry gains `at: Date.now()` | the local event log keeps no time |

Before the fix: with `guardCounts` doing nothing and PRIVACY.md empty, 4 of 5 failed; the code scan test passed
because every logged name was already in the table. After: 5 of 5 pass, and the whole unit run is 285 of 285.
