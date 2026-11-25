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
