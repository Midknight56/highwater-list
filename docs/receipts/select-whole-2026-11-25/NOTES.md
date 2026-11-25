# Drop down lists and item name boxes at the largest text (25 Nov 2026)

Chrome on this PC, 320 and 390 px wide, every text doubled.

| Screen | Before | After |
| --- | --- | --- |
| Item category ("Books, media and software"), 320 px | 402 px of words in 224 | whole words under the list |
| Country ("Trinidad and Tobago"), 320 px | 307 px in 226 | whole words under the list |
| Typed and photo review, item name box, 320 px | 35 px wide, one letter | its own line, whole name |
| Type items, typing box, 320 px | 134 px wide | its own line, "Add" under it |

Every list of the app is now the shared list part (arrow and whole choice). Tests: `web/tests/e2e/select-whole.spec.ts`
and `review-name-fit.spec.ts`; both failed before the fix. Pictures: `lists-after-200-text.png`,
`name-box-before.png`, `name-box-after.png`.
