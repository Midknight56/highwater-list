# Keyboard open, web (25 Nov 2026)

320 x 568, text at 200%, 260 px keyboard (308 px of screen left), headless browser, not a real phone.
Test: `web/tests/e2e/keyboard-320.spec.ts`. It walks every screen of `layout.routes.json` that has a text field
(16 screens).

| Screen | Before | After |
| --- | --- | --- |
| S7 item, new item, item with errors (8 fields each) | the pinned Save bar covered the field in use | whole, nothing on it |
| The other 13 screens | whole, nothing on it | unchanged |

Change: on a screen 480 px high or less, the pinned step bar scrolls with the page. Pictures: `before-*.png` and
`after-*.png`.
