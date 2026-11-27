# Testing Highwater List

Highwater List helps you list what a storm took from your home, room by room, even with no signal. A photo or a
typed line becomes rows you review. Code checks every row against your own words. You export a contents list.

## Open it

- Web: `https://highwater-list.web.app` in Chrome on a computer or a phone.
- The Android file `highwater-list.apk` is uploaded with the entry. It needs Android 8 or newer. See **Install on Android** below.
- iPhone: there is no TestFlight link. Build the app from this repo on a Mac with Xcode, as **iPhone** in
  `README.md` says. It needs iOS 26. Model answers need your own Firebase config file in the build.

## Logins

None. The app signs you in by itself with a guest account the first time it opens. No account, key or payment is
needed.

## Install on Android

1. Download `highwater-list.apk` on the phone. Open it from the download notice, or from **Files**, **Downloads**.
2. Android says "For your security, your phone currently isn't allowed to install unknown apps from this source."
   Press **Settings**, turn on **Allow from this source**, then go back. If the phone shows the file list again,
   open `highwater-list.apk` again. Some phone makers word this a little differently.
3. "Do you want to install this app?" Press **Install**.
4. "App installed." Press **Open**.
5. The first card reads "Storm hit your home?" The test steps below are the same on Android.
6. For the **Policy** step, **Use the walkthrough booklet** loads the test booklet from the app. Nothing to download.

The cloud steps check that the app runs on a real phone with Google Play services (Firebase App Check with Play
Integrity). They do not run on an Android emulator. Everything on the phone itself still works there.

## Test steps (web)

1. The tour has three cards. Press **Next**, **Next**, then **Start**.
2. **Your claim** asks the date of loss, what happened, the money and the home. The fields can stay empty. Press
   **Start my list**.
3. Turn on Cloud help first, so the first AI answer comes in seconds on any computer or phone. Press **More**, then the
   **Cloud help** switch, then **Continue**. Answer "Are you 18 or older?" with **Yes**, pick your country under
   "Where do you live?", and press **Continue**. The switch is now on. On a computer where Chrome's own model is
   ready, the app still reads on the device first.
4. To see a full list at once: still on **More**, press **Walkthrough claim**, then **Start**. It loads the built in
   claim, with 24 items. Or build your own from step 5.
5. Press **List**, then **Add items**. It opens the first room. Press **Photo** or **Type**.
   - **Type**: write `55 inch tv, 3 years old` and press **Add**. The first cloud send shows **What goes up** (the
     feature, the model, the size and the words that leave): press **Send**. Rows show for review with the chip
     **In the cloud** (or **On this device**), and **Keep** and **Drop**. Press **Keep**. "What happened to these
     items?" asks **Damaged**, **Destroyed** or **Missing**: pick one. Press **Done** to close the box. If no model
     can read the line, it is saved as one row with your own words beside it.
   - **Photo**: **Take photo** or **Pick photo**. With the model ready, rows found in the photo show for review.
     Without it, the app says "This photo is saved. Add its items:". With Cloud help on, press **Review photo**, crop
     to the items, press **Next**, check the picture in **What goes up** and press **Send**. Rows then show for
     review. Press **Keep all**, or drop the ones you do not want. The first keep asks what happened, as above.
6. A row the model made up, or a number that is not in your words, is not kept. The screen says how many were left
   out, and **Left out** lists each one with why.
7. **Policy**: press **Add the policy booklet (PDF)**, then **Use the walkthrough booklet**. It loads a 3 page test
   booklet that comes with the app, so there is nothing to download. (**Pick the PDF** reads your own booklet
   instead.) The pages show: press **Make the send file**. **What goes up**
   shows before anything leaves: press **Send**. The cloud reads it. Each rule must quote the booklet's own words,
   or it is left out. The screen says "N rules found, D dropped." Press that line to see each dropped rule and why.
   If you skipped step 3, the app says the cloud is closed: press **Cloud help** and answer the two questions.
8. **Send**, **Export**: tick the files you want (**Contents list (PDF)**, **Contents list (CSV)**, **Letter (PDF)**),
   then press **Make files**. The files download, and **File ready** lists each one with **Open**. The letter needs
   one first: if none is written, the screen says "Write the letter first." (**Send**, **Letter**, **Write it**).

## What each AI path shows

| Path | When | What you see |
| --- | --- | --- |
| On the device | Chrome with the model ready | Photos and typed lines are read on the computer. Rows carry the chip **On this device**. Turn the network off to see it work. |
| In the cloud | No model, and you said yes to Cloud help | Rows carry the chip **In the cloud**. Before the first send, **What goes up** shows the feature, the model and the size, and asks your yes. |
| No model and no signal | Nothing can read the line | The line is saved as one plain row. Photos are kept as proof. |
| Cloud busy | The free cloud limit is used up for now | "Waiting for the cloud. Next try" with the time. A booklet read or a price check is kept and runs later. A typed line is saved as one plain row: keep it, or type it again later. |
| Ledger | Any time | **More**, **Ledger** counts, for each feature, the answers made on this device, in the cloud, still waiting, and rejected by checks. |

Get Chrome's model (the app's own help text, **More**, **On device model**):
1. Update Chrome: `chrome://settings/help`. No flags are needed in Chrome 157.
2. Come back and press **Get the model**. The model downloads once; it took a few minutes here.

Needs: a computer, 22 GB free, and more than 4 GB of video memory, or 16 GB of memory and 4 processor cores.
Source: https://developer.chrome.com/docs/ai/prompt-api (last updated October 21, 2026; read 17 Nov 2026).

**Cloud help** asks two questions first: "Are you 18 or older?" and "Where do you live?". It is offered in 196
countries and territories, India and Japan among them: every place on Google's Gemini API list of available
regions outside the European Economic Area, Switzerland and the United Kingdom (all named in `PRIVACY.md`).
Everything else works without it. Free cloud limits are shared by
everyone testing. The booklet read of the 3 page test booklet allows at least 20 and at most 540 reads a day for
everyone together: its three models allow 500, 20 and 20 requests a day, and the first and last are shared with
prices and photo crops (`shared/logic/freeTier.ts`, limits read 17 Nov 2026).

## More

- **More**, **Delete my data**: removes the list on this device and in your account. **Delete your list** shows
  what goes: press **Next**. Then type "Delete this list" and press **Delete**.

## Android and iPhone

- Android: on a phone on Google's Gemini Nano list, press **Get the model** on the model screen (**More**, **On device model**); typed lines are then read on the phone, with no signal too. On any other phone that screen says "No on device model here." and lines are read in the cloud with your yes.
- iPhone: build it from this repo (**iPhone** in `README.md`). With Apple Intelligence on, typed lines run on the
  iPhone. A photo is read in the cloud only, one reviewed crop at a time, with your yes. Without Apple Intelligence,
  typed lines use the cloud with your yes.
