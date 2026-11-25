# Try it time line (25 Nov 2026, kit row 20)

At 200% text the time under a Try it answer broke inside its words ("Took 0.0" and "s" apart; four lines on Android at
320 dp). It is now one unbroken line that moves under the side chip when both do not fit. Tests: web
`try-time.spec.ts` and Android `TryTimeWholeTest.kt` at 320 and 390, light and dark; all failed on the old code.
Picture: `try-time-before-after.png`.
