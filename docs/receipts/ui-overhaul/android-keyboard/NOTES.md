# Keyboard open, Android (25 Nov 2026)

320 x 568 dp, text at 200%, status bar 24 dp, navigation bar 48 dp, model download bar, 260 dp keyboard. Layout test
on the PC, not a real phone. Test: `android/app/src/test/.../ui/KeyboardRoomTest.kt` (14 forms).

| Forms | Before | After |
| --- | --- | --- |
| 12 forms | the page over the keyboard was 83 dp (item: 119 dp); on Line and Page a field showed 83 of 116 dp | 142 dp or more; every field and main button shows whole |
| setup, item new | pass | pass |

Change: above 1.3 times text size the tabs hide while the keyboard is up, and a pinned bar that would leave the page
under a quarter of the screen scrolls with the page.
Pictures: `before-*.png` (red) and `after-*.png`. The empty lower part of each picture is where the keyboard sits.
