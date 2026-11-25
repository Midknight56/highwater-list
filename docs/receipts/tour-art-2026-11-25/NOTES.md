# Android tour pictures (25 Nov 2026)

The three Android tour cards drew a bare outline in a white disc. The web tour draws three scenes (`web/src/ui/art.tsx`:
the wet room with the phone, the photo with its rows, the two boxes). Android now draws the same scenes, in the middle
of the screen. The design boards do not draw the tour. The photo screen's own picture is unchanged (the web draws none
there). Test: `TourArtTest.kt` counts each scene's filled parts on the pixels and checks it is centred; it failed on the
old code. Picture: `tour-before-after-web.png` (Android before, Android after, web).
