# Android emulator tests

Set ANDROID_SERIAL to your test device first (`adb devices` lists them). The install and device test tasks stop
without it: with no serial they reach every phone adb sees, a personal phone too, and a device test uninstalls the
app there after.

Run them with your own adb server and emulator, never `connectedDebugAndroidTest`: its runner calls adb on port 5037 whatever ANDROID_ADB_SERVER_PORT says, so it can reach another emulator or the headset, and here it ran 0 tests.

```bash
export ANDROID_ADB_SERVER_PORT=25037 ANDROID_SERIAL=emulator-5556
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
adb install -r -t app/build/outputs/apk/debug/app-debug.apk
adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w -e class com.midknightltd.highwaterlist.EaCloudPathTest com.midknightltd.highwaterlist.test/androidx.test.runner.AndroidJUnitRunner
```

A run that ran no test fails and names the adb port. The test engine asks the adb server on port 5037 for the
device, even when ANDROID_ADB_SERVER_PORT names another port, so a device that only another adb server lists gives 0
tests. The Gradle run works only with the device on the 5037 server and ANDROID_ADB_SERVER_PORT unset: with it set
to another port while the device is on 5037, the build stops with "Connected device with serial ... not found".
With the device on another adb server, install both APKs and run the test with adb on that port. `install -r` keeps the app's saved data, so
clear it first: LaunchTest needs a new install and fails on an emulator that has run the app before.

```powershell
adb -P 25037 -s emulator-5554 install -r -t app\build\outputs\apk\debug\app-debug.apk
adb -P 25037 -s emulator-5554 install -r -t app\build\outputs\apk\androidTest\debug\app-debug-androidTest.apk
adb -P 25037 -s emulator-5554 shell pm clear com.midknightltd.highwaterlist
adb -P 25037 -s emulator-5554 shell am instrument -w -r com.midknightltd.highwaterlist.test/androidx.test.runner.AndroidJUnitRunner
```
