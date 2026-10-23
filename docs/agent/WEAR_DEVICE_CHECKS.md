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

## W-002 Shared debug signing (before installing both apps)

Why: the Wear Data Layer delivers messages and capabilities only between apps with the same package
(`pl.thelpy.app`) and the same signing certificate. If the phone and the watch app are signed with different keys,
nothing fails visibly: the watch simply never finds the phone node and batches never arrive. Debug builds of `:app`
and `:wear` read the Gradle property `thelpy.debugKeystore` (path to the shared team keystore, alias `thelpydebug`,
store and key password `android`; build-logic `DebugSigning.kt`, D-052). Without the property both fall back to this
machine's `~/.android/debug.keystore` (what CI and the agent use). The keystore is never committed.

One-time setup: put the shared keystore outside the repository and add to the user-level `~/.gradle/gradle.properties`
(not the repository's `gradle.properties`):

```properties
thelpy.debugKeystore=C:/Users/<you>/.android/thelpy-debug.keystore
```

A relative path resolves against the repository root, `~/` against the home directory; a path that is not a file
fails the build with a message naming `thelpy.debugKeystore`.

Run:

```bash
./scripts/check-signing.sh
```

It builds `:app:assembleRemoteDebug` and `:wear:assembleSimDebug`, runs `apksigner verify --print-certs` (newest
`$ANDROID_HOME/build-tools`) on both APKs and prints both SHA-256 certificate digests, then `MATCH` (exit 0) or
`DIFFERENT` (exit 1); exit 2 is a build or tool error. Extra arguments go to Gradle, e.g.
`./scripts/check-signing.sh -Pthelpy.debugKeystore=/path/to/thelpy-debug.keystore`.

Expect: `MATCH`, and the digest is the shared keystore's (compare with
`keytool -list -v -keystore <keystore> -alias thelpydebug -storepass android`, SHA256 line), not the default debug
key's. Agent run without the property (2026-10-23): both `7cb00571…c86c61a99` (this machine's default debug key),
`MATCH`.

Pass: `MATCH` with the shared key's digest. Then install both (`./gradlew :app:installRemoteDebug` on the phone,
`./gradlew :wear:installSimDebug` on the watch); a phone or watch app installed earlier with another key must be
uninstalled first (`adb uninstall pl.thelpy.app`, it erases that app's data), otherwise the install fails with
`INSTALL_FAILED_UPDATE_INCOMPATIBLE`. Fail: `DIFFERENT`, or `MATCH` with the default debug key's digest (property not
picked up: check the path and that it is in the user-level `gradle.properties`).

## W-005 Backlog after a disconnect (phone)

1. With both apps installed and collecting, turn Bluetooth off on the phone for ≥ 1 h, then on again.
2. Expected within ~5 min of reconnecting: the backlog's moments appear on the phone under Momenty → "Do opisu" with **no** notification; an episode that started less than 15 min before it reached the phone gives one notification.
3. `adb logcat -d | grep -i -E "DetectionWorker|MomentDetection"` shows one detection run for the backlog, not hundreds.
- Pass: backlog moments saved silently, at most one notification (for a fresh episode only). Fail: a burst of notifications or missing moments.

## W-006 / W-007 Bundled sending and acks

1. Watch: `adb -s <watch> shell dumpsys activity service pl.thelpy.wear.link.AckListenerService` (or `dumpsys package pl.thelpy.app | grep -A3 thelpy/ack`) lists the MESSAGE_RECEIVED filter for `wear://*/thelpy/ack`.
2. Phone nearby, watch collecting: batches arrive about every 5 minutes, five at a time (phone `adb logcat | grep -i sensor-batch` or the ingest log lines); the watch's "Czeka na wysłanie" drops to 0 after each bundle.
3. Turn Bluetooth off on the phone: nothing is sent, "Czeka na wysłanie" grows by one per minute; turn it back on: everything is delivered at the next 5-minute check, then 0.
4. The phone's P29 profile shows the watch as connected (capability `thelpy_watch`), and "stale" only after > 15 min without a stored batch.
- Pass: bundles every ~5 min, nothing lost across the Bluetooth gap, no duplicates on the phone. Fail: per-minute sends, lost batches, or a growing queue while connected.
