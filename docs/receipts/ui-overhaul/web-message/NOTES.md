# Messages and pinned controls, web (25 Nov 2026)

Test: `web/tests/e2e/toast-controls.spec.ts` (393 x 851 and 393 x 568, headless browser, not a real phone).

| Check | Before | After |
| --- | --- | --- |
| A message on the room screen | lay on Photo, Type, What else? and By hand | sits above the add bar |
| Going to another screen | the message stayed there for up to 10 s | it leaves with its screen |
| A message made on the way to a screen | shown there | still shown there |

On the same screen a message can still sit over page content above the pinned bars for up to 10 s. Taps pass through
it. Android has no message box of this kind. Pictures: `before-room.png`, `after-room.png`.
