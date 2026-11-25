# Release app walk, Android (25 Nov 2026)

Signed release APK (version 0.1.0, code 1, not debuggable) on an emulator at 1080 x 2400 in airplane mode (a ping
answers "Network is unreachable"). No cloud call. Not a real phone.

| Walk | Steps passed | Crash or ANR lines |
| --- | --- | --- |
| First walk (main 28f7e6b) | found the price button fault below | 0 |
| After the fixes (a4d3041) | 15 of 15 | 0 |

Steps: tour, setup, add a room, item by hand, list shows rooms, no model screen, a typed line with no signal, "Send
when connected", cloud help on with no signal, the waiting count, kept after the app was closed, export files, policy
page, delete my data, walkthrough claim.

Faults found and fixed (pictures `before-*.png` and `after-*.png`, from the PC layout test at 360 x 740 dp):

1. With no signal and Cloud help off, "Send when connected" did nothing. It now opens the sheet that says why.
2. "Ready to send." and "File ready" were near invisible (1.05 and 1.23 to 1). Now the text green.
3. The About source link was amber on white (1.83 to 1). Now the text amber.

New check: every walked screen measures each drawn text against what is behind it.
