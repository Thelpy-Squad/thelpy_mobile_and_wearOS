# Wear device checks

Checks that need the real Galaxy Watch 8; run in order. Each section says what to run, what to see, and when it
passes. Commands run from the repository root in Git Bash with `adb` on the PATH and the watch connected over
wireless debugging (`adb devices` lists it).

## W-001 Skeleton install (sim and samsung)

Run:

```bash
./gradlew :wear:installSimDebug
adb shell am start -n pl.thelpy.app/pl.thelpy.wear.MainActivity
adb shell dumpsys package pl.thelpy.app | grep -E "android.permission.INTERNET|versionName"
```

Then repeat with `./gradlew :wear:installSamsungDebug` (needs `wear/libs/samsung-health-sensor-api-1.4.1.aar`).

Expect:
- The app list on the watch shows "Thelpy"; opening it shows "Thelpy" and "Aplikacja na zegarek" centred on the
  round screen, time at the top.
- `dumpsys` prints a `versionName=0.1.0` line and no `android.permission.INTERNET` line.

Pass: both builds install and start, the screen looks as described, INTERNET is absent. Fail: install error, crash
on start (`adb logcat -b crash`), or INTERNET listed.
