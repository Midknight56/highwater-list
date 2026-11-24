# Highwater List

A home contents list for the days after a storm, made on the phone with no signal.

## Judging criteria at a glance

Highwater List is a hybrid AI app for the days after a storm, built with Firebase AI Logic. Gemini Nano reads on the
device in Chrome and on Android, Apple Foundation Models read on iPhone, and Gemini models in the cloud take over when
the device has no model and you say yes.

**Technological Implementation:** "How well is the project built, and how effectively does it use Firebase AI Logic hybrid inference as part of the solution?"
Every model call goes through Firebase AI Logic, and each of its eight features has its own inference mode. Typed
lines, damage notes, room reminders and the cover letter run on the device first; after you say yes to Cloud help they
run PREFER_ON_DEVICE. The personal policy page runs ONLY_ON_DEVICE. The long policy booklet runs ONLY_IN_CLOUD from a
queue that waits for signal and for the free daily limit. Each answer shows which side wrote it, read from the SDK's
own `inferenceSource` on web and Android. If the SDK does not say which side answered, the chip says "Source not reported" and never guesses. Plain code checks every answer: a row whose name is not in your words, or a
number you did not say, is left out and listed with why; a booklet rule must quote the booklet word for word. App
Check guards every cloud call: on 18 Nov a call with no token got HTTP 401 and a call with a token got HTTP 200.
Cloud Firestore keeps the list with no signal, and Remote Config holds the model lists. Proof: 92 of 92 Firestore
rules tests pass, and 76 of them fail against a rules file that allows everything; 3 of 3 tests show the whole
Walkthrough claim reaching the account; 377 web, 263 shared logic, 471 Android and 116 browser tests pass.

**Design:** "Does the project deliver a complete, coherent product experience, not just a technical proof of concept?"
It is a finished tool for one hard week, on web, Android and iPhone: a first run tour, the claim, rooms,
photo and typed capture, review with Keep and Drop, prices, the policy page and booklet with limits and due dates, a
cover letter, a contents list as PDF or CSV, model status, a preview of exactly what will leave the device, a ledger
of which side answered, and Delete my data. A built in Walkthrough claim fills a full list of 24 items at once, and
one press loads a policy booklet that ships with the app, so a judge sees every screen with nothing to download. 60
screens at 5 phone sizes and 1 computer size, 360 in all, pass an automatic layout check. An outside judge walk passed all 9
steps on a phone and on a computer.

**Potential Impact:** "Does the project make a credible, specific case for solving a real problem for a real audience, and does the solution address it based on what's demonstrated?"
It is for a home owner or renter in the days after a hurricane, when the insurer asks for every item, its age and its
cost to replace. That list has to be made when nothing works. On the day Hurricane Melissa reached Jamaica, "Digicel
reported 26 per cent of its mobile network as being offline Tuesday morning" ([Jamaica Observer](https://www.jamaicaobserver.com/2025/10/28/eyeonmelissa-digicel-says-26-mobile-network-offline-vaz/), 28 Oct 2025).
Highwater List makes the list on the spot with a phone and its battery. A browser test starts the app with no signal,
types five kitchen items, sees "0 bars" and "Saved here", then "All synced" once signal returns.

**Quality of the Idea:** "Is this a creative, non-obvious use of Firebase AI Logic, and does the team show genuine understanding of the problem space?"
Most hybrid apps choose the device for privacy. Here the cloud is simply not there, so the device model is the only
one that works. When signal returns, the cloud reads the long policy booklet that no phone can hold. The app knows the
claim: a suggested price stays marked as an estimate until you check it, every policy rule keeps the booklet's own
words beside it, and photos stay on the device unless you send one. The list screen shows the size of the photos kept
on the device and of what was sent.

## Build it

Open a terminal at the root of the app checkout. The web and Android kit source is included.

### Web

Install the root and web dependencies with Node.js and npm.

```powershell
npm ci
npm --prefix web ci
```

Copy `.env.example` to `.env.local` in the app root. Fill in your Firebase project and App Check settings. Keep the settings file out of Git.

```powershell
npm --prefix web run build
```

Run these checks from the app root. The browser checks need Playwright Chromium. The Firestore rules tests use a local emulator and need Java 21 or newer.

```powershell
npm --prefix web test
npm --prefix web run e2e
npm --prefix web run reach320
npm run test:shared
npm run typecheck
npm run test:rules
```

### Android

Install JDK 17 and the Android SDK for API 37. Set `JAVA_HOME` to the JDK and `ANDROID_HOME` to the SDK, or set `sdk.dir` in `android/local.properties` for the SDK.
Put your Firebase Android settings at `android/app/google-services.json`. Keep that file out of Git.

Build the debug app and run its unit tests from PowerShell.

```powershell
Push-Location android
.\gradlew.bat --no-daemon :app:assembleDebug :app:testDebugUnitTest
Pop-Location
```

The debug APK is at `android/app/build/outputs/apk/debug/app-debug.apk`.

### iPhone

You need a Mac with Xcode (built and tested with Xcode 27.2) and XcodeGen (`brew install xcodegen`). The Xcode
project is not in the repo. XcodeGen makes it from `ios/project.yml`. The app needs iOS 26.0 or newer.

Firebase config: the real `GoogleService-Info.plist` is never in the repo. Copy the example, then fill it from your
own Firebase project (Project settings, Your apps, an iOS app with the bundle id `com.midknightltd.highwaterlist`):

```sh
cp ios/Config/GoogleService-Info.example.plist ios/Config/GoogleService-Info.plist
```

A build step copies that file into the built app. Without it the app still builds and opens, but Firebase does not
start, so no model answers and the app shows that no model is ready.

Make the project, then run the tests on a simulator:

```sh
cd ios
xcodegen
xcodebuild test -project HighwaterList.xcodeproj -scheme HighwaterList -destination 'platform=iOS Simulator,name=iPhone 17'
```

To run it, open `ios/HighwaterList.xcodeproj` in Xcode, pick the `HighwaterList` scheme and an iPhone simulator, and press Run. The
on device model is Apple Foundation Models, so on device answers need a device with Apple Intelligence turned on.
