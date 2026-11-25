# Two column grids at the largest text (25 Nov 2026)

Chrome on this PC, 320 and 390 px wide, every text doubled.

| Screen, 390 px | Before | After |
| --- | --- | --- |
| Compare a pair | "Sofa" lay on "x" | one column |
| Two letters side by side | "$4,678.00" ran past its box | one column |

Test: `web/tests/e2e/large-text-fit.spec.ts` (every screen with the grid, and the model names on More, which already
showed whole). Picture: `grids-after-200-text.png`.
