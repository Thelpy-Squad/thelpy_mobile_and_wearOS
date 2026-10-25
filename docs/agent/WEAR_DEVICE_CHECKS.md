# Wear device checks

Checks that need the real Galaxy Watch 8; run in order. Each section says what to run, what to see, and when it
passes. Commands run from the repository root in Git Bash (Windows) or a shell (macOS/Linux). The helper
`scripts/wear-device.sh` (W-013) wraps the adb and Gradle calls; `./scripts/wear-device.sh help` lists them. It finds
`adb` through `ANDROID_HOME` (or `ANDROID_SDK_ROOT`, `local.properties`, the PATH) and targets the watch given with
`-s <serial>` or `ANDROID_SERIAL` (the serial is the `ip:port` that `adb devices` lists). With a phone on USB and the
watch on Wi-Fi at the same time, always pass the serial: `export ANDROID_SERIAL=192.168.1.40:41235` for the watch,
`ANDROID_SERIAL=<phone serial> ./gradlew :app:installRemoteDebug` for the phone.

> **First three things to do**
>
> 1. Watch setup once per watch: [S-1](#s-1-one-time-watch-setup) (Developer options, wireless debugging and
>    pairing, Health Sensor Service developer mode).
> 2. Shared debug key: [W-002](#w-002-shared-debug-signing-before-installing-both-apps), `./scripts/check-signing.sh`
>    must print `MATCH`, otherwise the watch never reaches the phone.
> 3. Install both apps: [S-2](#s-2-install-both-apps), then work down the list from W-001.

Order: S-1 → S-2 → W-001 … W-012, W-014 (per-feature checks) → B-1 (24 h battery, watch #2) → E-1 (end-to-end with the
phone). Record each result (date, watch, build, pass/fail, notes) in the W-014 report.

## S-1 One-time watch setup

Do once per watch (watch #1 for feature checks, watch #2 for the battery test). The watch and the computer must be
on the same Wi-Fi network.

1. **Developer options.** Watch: Settings → About watch → Software → tap "Software version" 5 times.
   - See: a toast that developer mode is on; Settings now has "Developer options" at the bottom.
2. **Wi-Fi stays on.** Settings → Connections → Wi-Fi → on (and connected to the same network as the computer). The
   watch turns Wi-Fi off while it has Bluetooth to the phone unless Wi-Fi is set on explicitly.
3. **ADB debugging and wireless debugging.** Settings → Developer options → "ADB debugging" on, then
   "Wireless debugging" on (accept "Allow wireless debugging on this network?").
   - See: the Wireless debugging screen shows the watch's `IP address & port` (the connect address).
4. **Pairing (once per computer).** Wireless debugging → "Pair new device": the watch shows a 6-digit code and a
   pairing `ip:port` (a different port from step 3). On the computer:

   ```bash
   ./scripts/wear-device.sh pair 192.168.1.40:37099      # the pairing ip:port; adb asks for the 6-digit code
   ./scripts/wear-device.sh connect 192.168.1.40:41235   # the connect ip:port from step 3
   export ANDROID_SERIAL=192.168.1.40:41235
   ./scripts/wear-device.sh devices
   ```

   - See: `Successfully paired to …`, then `connected to …`; `devices` lists the watch as `device` (not
     `unauthorized` or `offline`). The connect port changes when wireless debugging restarts: read it again from the
     watch and rerun `connect`.
5. **Health Sensor Service developer mode** (needed by the Samsung Health Sensor SDK for an app that is not
   Samsung-approved; only for the `samsung` flavor). Watch: Settings → Apps → Health Sensor Service → tap the title
   "Health Sensor Service" about 10 times → "Developer mode" switch on.
   - See: the Developer mode switch appears and stays on after leaving and reopening the screen.

Pass: `devices` lists the watch as `device`, and the Health Sensor Service shows Developer mode on. Fail: the pairing
code is rejected (pair again with a fresh code), `unauthorized` (accept the prompt on the watch), or no Developer mode
switch (update Health Sensor Service from the Galaxy Store and retry).

## S-2 Install both apps

Both apps must be signed with the shared debug key, see [W-002](#w-002-shared-debug-signing-before-installing-both-apps)
first. Then:

```bash
ANDROID_SERIAL=<phone serial> ./gradlew :app:installRemoteDebug    # phone: real watch data path (not mock)
./scripts/wear-device.sh install-sim        # watch: simulated sensors (always possible)
./scripts/wear-device.sh install-samsung    # watch: real sensors, needs wear/libs/samsung-health-sensor-api-1.4.1.aar
```

The phone must run `remoteDebug` (or mockDebug with the switch below): the default `mock` flavor binds simulated sensor
data and ignores the watch. `remoteDebug`
talks to `-Pthelpy.baseUrl` (default `http://10.0.2.2:4010/`, Prism on an emulator host; a real phone needs the
backend's or Prism's LAN address, e.g. `-Pthelpy.baseUrl=http://192.168.1.10:4010/`).

- See: both installs end with `Installed on 1 device`. `install-samsung` without the `.aar` stops with a message naming
  `wear/libs/` before Gradle runs.
- Pass: Thelpy opens on both devices. Fail: `INSTALL_FAILED_UPDATE_INCOMPATIBLE` (an app signed with another key is
  installed: `adb uninstall pl.thelpy.app` on that device, it erases its data, then install again).

### Without a backend: mockDebug + real watch (D-082)

```bash
./gradlew :app:installMockDebug -Pthelpy.realWatch=true   # phone: mock backend, real watch, package pl.thelpy.app
./gradlew :wear:installSamsungDebug                       # watch (or :wear:installSimDebug)
```

- The phone app is "Thelpy Mock + zegarek"; it replaces an installed remoteDebug (same package; if it was signed with
  another key: `adb uninstall pl.thelpy.app` first). Link code `K7M4QX`; on P07 (or later in P29) turn on "Dane z
  czujników", otherwise batches are acked and discarded.
- Skipped P06? P29 → "Zegarek" → "Połącz zegarek" opens P06 again (D-083).
- Moment chart the same day: wear the watch ≥ 30 min with collection on, then debug menu → "Punkt odniesienia z
  ostatnich danych zegarka" (D-084). Mark a moment: P16 / P18 show the tension chart, the part after the moment fills
  in with the next 5-minute bundles.
- Pass: P06 / P29 show "Połączono: <model>"; batches arrive every ~5 min (W-006 / W-007). Fail: "Szukamy zegarka…"
  stays: check S-1, W-002 (`check-signing.sh` MATCH) and that only one phone app with `pl.thelpy.app` is installed.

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

Watch side of the same check: `./scripts/wear-device.sh logs 'PhoneLink|Outbox|Ack'` follows the watch app's log
(debug builds log counts and timings only, never sensor values).

## W-008 "Oznacz moment" (tile + activity + in-app button)

1. `./scripts/wear-device.sh install-sim` (and the phone `remoteDebug` with the same signature, S-2).
2. Long-press the watch face → Tiles → add "Oznacz moment". Expected: the picker shows the preview and description; the tile shows one large button "Oznacz moment" with "Coś się teraz dzieje".
3. Phone nearby, `./scripts/wear-device.sh logs` running; tap the tile. Expected within ~1 s: one short vibration, the curved "Zapisano moment" with a check mark, back to the tile after ~2 s.
4. Phone: `adb -s <phone> logcat | grep -i -E "WearSensor|moment"` shows the `/thelpy/moment-mark` message within a few seconds; Momenty lists the entry as "oznaczony ręcznie".
5. Phone Bluetooth off, tap again: same vibration and confirmation. Bluetooth on, open the watch app (or wait for the next flush): the mark arrives with its original time.
- Pass: steps 2–5 as described. Fail: the tap opens the Thelpy app instead of confirming — the renderer lacks PendingIntent clicks (D-069); then decide whether to export MarkMomentActivity.

## W-009 SensingService, boot restart, settings

1. Install `simDebug` (or `samsungDebug`), open Thelpy on the watch, grant the requested permissions, turn **Zbieraj dane** on.
2. Expected: the ongoing notification "Thelpy zbiera dane z zegarka" (no values); `./scripts/wear-device.sh logs` shows the service running.
3. Toggle off: the notification disappears and the trackers stop (no new batches after the next minute).
4. Toggle on, then `adb -s <watch> reboot`: after boot the notification comes back and batches flow. Toggle off, reboot again: nothing starts.
- Pass: service follows the toggle and boot restores it only when on. Fail: collection without the toggle, or no restart after boot.

## W-010 SamsungTrackers (samsung flavor)

**Permissions.** Install `samsungDebug` (`./scripts/wear-device.sh install-samsung`), grant permissions one at a time from the watch UI.
- Run `adb -s <watch> shell dumpsys package pl.thelpy.app | grep -i permission`.
- Pass when heart rate, EDA and accelerometer all show Running in the debug status. Write down which permission EDA needs, whether READ_ADDITIONAL_HEALTH_DATA is a runtime or signature permission, and whether boot restart needs READ_HEALTH_DATA_IN_BACKGROUND (record the answers in D-067).

**Developer mode.** With Health Sensor Service developer mode off, the status shows "Włącz tryb dewelopera Health Sensor Service". Turn it on (S-1), toggle collection off/on: trackers run.

**5-minute seated test.** Collection on, sit still for 5 minutes, phone nearby.
- Pass: about 75 IBIs, about 60 EDA values and about 60 motion samples per 60 s batch; at rest the accelerometer magnitude is about 9.8 m/s² and motion variance below 0.05 (check the conversion factor, D-068); 5 batches reach the phone at the 5-minute mark.

**Screen-off delivery (D-085).** Collection on, `adb -s <watch> logcat -c`, `adb -s <watch> shell input keyevent
KEYCODE_SLEEP`, wait 3 min, `adb -s <watch> logcat -d | grep "Data received from Tracker"`.
- Pass: every ~12 s one accelerometer list plus heart rate and EDA lists of ~12 points each. Fail: only accelerometer
  lists until the screen turns on (then one ~35-point list): the flush is not working and data is lost.

**1 h with the screen off.** Collection on, screen off, phone nearby.
- Pass: batches keep arriving every 5 minutes with no gap longer than 2 minutes in the IBI timestamps; if there are gaps, note whether the watchdog restarted the tracker (debug status / logs).

## W-011 Watch UI

1. `./scripts/wear-device.sh install-sim`, open Thelpy.
2. Turn on "Zbieraj dane": the permissions screen appears; tap "Dalej"; system dialogs come in order and end with notifications; the "Thelpy zbiera dane z zegarka" notification appears.
3. Rotate the bezel: the list scrolls.
4. Phone Bluetooth off: "Telefon: brak" within 30 s; back on: "połączony".
5. Reopen the app: "Ostatnia wysyłka" updates.
6. "Oznacz moment": haptic + "Zapisano moment".
7. "Usuń dane z zegarka" → confirm: "Czeka na wysłanie" drops to 0.
8. Deny the sensor permission: "Brak zgody na czujniki" shows, "Otwórz ustawienia" opens app info; after granting there, you return to the status screen.
9. Swipe right on the permissions screen: it closes.
10. Debug build: "Interwał wysyłki (debug)" chips 1 / 5 / 15 change the send interval (B-1 uses them).
- Pass: all steps. Fail: any stress-related text or value anywhere on the watch, or a step not behaving as described.

## W-012 Privacy and release hardening (minified release build)

Why: the gate builds the R8-minified release and checks its mapping (`:wear:checkSimReleaseR8Output`: every
`@Serializable` wire type keeps `Companion.serializer()`, no debug class ships) and its merged manifest
(`ReleaseManifestTest`), but only a device shows that the minified app really talks to the phone and logs nothing.

**Signing.** `assembleSimRelease` is unsigned unless the release signing properties are set (D-072). The Data Layer
needs the phone's certificate, so sign the watch release with the same shared debug key the phone's `remoteDebug`
uses (W-002), passed on the command line only (never in a committed file):

```bash
KS=<path of the shared debug keystore, the file thelpy.debugKeystore points at>
./gradlew :wear:assembleSimRelease -Pthelpy.signing.storeFile="$KS" -Pthelpy.signing.storePassword=android   -Pthelpy.signing.keyAlias=thelpydebug -Pthelpy.signing.keyPassword=android
APKSIGNER="$(ls -d "$ANDROID_HOME"/build-tools/*/ | sort -V | tail -n 1)lib/apksigner.jar"
java -jar "$APKSIGNER" verify --print-certs wear/build/outputs/apk/sim/release/wear-sim-release.apk | grep SHA-256
./scripts/check-signing.sh        # the phone/watch debug digest; must equal the line above
adb -s "$ANDROID_SERIAL" install -r wear/build/outputs/apk/sim/release/wear-sim-release.apk
```

With the `.aar`, repeat with `:wear:assembleSamsungRelease` and `wear/build/outputs/apk/samsung/release/wear-samsung-release.apk`
(real sensors). A debug build signed with the same key is replaced in place (`install -r`, its outbox is kept); with
another key uninstall it first (`adb uninstall pl.thelpy.app`, erases the watch data). The phone runs `remoteDebug`
(S-2).

Run (watch #1, phone nearby):

1. `adb -s "$ANDROID_SERIAL" shell dumpsys package pl.thelpy.app | grep -E "INTERNET|pkgFlags|versionName"`
   - See: `versionName=0.1.0`, `pkgFlags` without `DEBUGGABLE`, no `android.permission.INTERNET` line.
2. Open Thelpy, grant the permissions, turn **Zbieraj dane** on.
   - See: the status screen without the debug panel (no "Interwał wysyłki (debug)", no samples/min).
3. Start the log capture, then let it collect for **10 minutes** (two 5-minute bundles):
   ```bash
   mkdir -p build/w012
   adb -s "$ANDROID_SERIAL" logcat -c
   ./scripts/wear-device.sh logs > build/w012/watch-app.txt &      # the app's own process (--pid)
   ```
   After 10 minutes: `kill %1`, then
   `adb -s "$ANDROID_SERIAL" logcat -d > build/w012/watch-all.txt` and
   `grep -i -E "ibi|eda|accel|heart|skin|variance|sensor-batch|thelpy" build/w012/watch-all.txt`.
   - See: `watch-app.txt` empty or only platform lines about the process (no line written by Thelpy code); the grep
     shows no sensor value (no IBI ms, EDA, acceleration or variance numbers), only system lines such as the
     service start or the package name.
4. Batches decode on the phone (R8 kept the serializers on both ends).
   - See: at the 5- and 10-minute marks "Czeka na wysłanie" drops back to 0 (the phone acks a batch only after
     decoding and storing it, and the watch decodes the ack); "Ostatnia wysyłka" shows the time of the last bundle;
     the phone's P29 shows the watch connected, not stale. "Oznacz moment" on the watch: one vibration, "Zapisano
     moment", and the mark appears on the phone under Momenty within seconds.
5. Last send survives a restart (W-011 fix): `adb -s "$ANDROID_SERIAL" shell am force-stop pl.thelpy.app`, reopen
   Thelpy.
   - See: "Ostatnia wysyłka" still shows the same HH:mm (not "—").
6. Delete empties the queue: phone Bluetooth off, wait 3 minutes ("Czeka na wysłanie" ≥ 2), tap "Usuń dane z
   zegarka" → confirm.
   - See: "Czeka na wysłanie: 0" and "Ostatnia wysyłka: —" at once; collection goes on (notification stays). Phone
     Bluetooth on: at the next bundle only batches made after the delete arrive (the phone's sensor data has no gap
     filled from before the delete).
7. Turn **Zbieraj dane** off.
   - See: the notification disappears, "Pomiar: wyłączony"; no new batch after the next minute ("Czeka na wysłanie"
     stays the same with the phone away).

Pass: all seven steps as described, both flavors where the `.aar` exists. Fail: install error or a crash on start
(`adb logcat -b crash`, a missing class or serializer means a keep rule is missing: add it to `wear/proguard-rules.pro`
or `wear/proguard-samsung.pro` with the task id), any sensor value or Thelpy log line in the capture, "Czeka na
wysłanie" not returning to 0 with the phone nearby, or the queue not empty after the delete.

## W-014 Review fixes (marks during a backlog, refused start, phone return)

Behaviour changed after the final review (D-075…D-081). Watch #1 with `simDebug` (or `samsungDebug`), phone with
`remoteDebug`, both signed with the shared debug key (W-002); `./scripts/wear-device.sh logs` running.

1. **Mark during a big backlog confirms within ~1 s.** Collection on, phone Bluetooth off for ≥ 1 h ("Czeka na
   wysłanie" ≥ 60; for a quicker run set the debug interval to 1 min and wait 30 min). Turn Bluetooth on and, as soon
   as "Czeka na wysłanie" starts to drop (a backlog flush is running), tap the "Oznacz moment" tile.
   - See: vibration and "Zapisano moment" within ~1 s of the tap (it no longer waits for the backlog); the phone's
     `adb -s <phone> logcat | grep -i -E "WearSensor|moment-mark"` shows the `/thelpy/moment-mark` message within a
     few seconds, while batches keep arriving; the mark appears once under Momenty. "Czeka na wysłanie" keeps
     dropping and the collection goes on (no gap of minutes in the IBI timestamps of the batches made meanwhile).
   - Fail: a blank tile screen or a confirmation that comes only after the backlog was sent.
2. **A refused start does not crash.** Settings → Apps → Thelpy → Permissions: revoke the sensor (heart rate /
   body sensors) permission while **Zbieraj dane** is on, then `adb -s <watch> reboot` (the boot receiver restores the
   collection) and, separately, `adb -s <watch> shell am start-foreground-service -n
   pl.thelpy.app/pl.thelpy.wear.service.SensingService`.
   - See: no crash (`adb -s <watch> logcat -b crash -d` has no `did not then call Service.startForeground` /
     `ForegroundServiceDidNotStartInTimeException` for `pl.thelpy.app`); the notification may flash and disappears; the
     status screen shows "Brak zgody na czujniki". Grant the permission again: collection starts.
   - Fail: any crash entry for `pl.thelpy.app`.
3. **A queued mark goes out when the phone returns.** **Zbieraj dane** off, phone Bluetooth off, open Thelpy, tap
   "Oznacz moment" ("Czeka na wysłanie: 1"), leave the app (do not reopen it). Turn the phone's Bluetooth on.
   - See: within ~30 s of the watch reconnecting (the Wear OS app shows it connected) the phone logs the
     `/thelpy/moment-mark` message and lists the mark with its original time; reopening the watch app shows
     "Czeka na wysłanie: 0". Nothing is polled meanwhile (battery stats show no wakeups from Thelpy while waiting).
   - Fail: the mark arrives only after the watch app is opened again. (If the system killed the watch app's
     process meanwhile, the mark goes with the next open or collection start: note it, not a failure.)

## B-1 24 h battery test (watch #2)

Two runs of 24 h each on watch #2 with the same build (`install-samsung`, real sensors; `install-sim` only if the
`.aar` is missing, and say so in the result): run A with the debug send-interval override at **1 minute**, run B at
**5 minutes** (the release value). The override is the debug-only setting on the watch status screen (1/5/15 min,
W-011, D-064); release builds always use 5 minutes.

Preparation (both runs): the watch is paired with the phone (Bluetooth on, phone within a few metres all day),
"Zbieraj dane" on, the same watch face, brightness, always-on display and other apps as the other run; no other
debug apps. Charge to 100 %.

Per run:

1. Set the override (run A: 1 min, run B: 5 min) on the watch status screen.
2. Reset the stats while the watch is still connected over Wi-Fi debugging, then unplug it:

   ```bash
   ./scripts/wear-device.sh battery-reset
   ```

   - See: `Battery stats reset at …`. Note the time and the battery level (`adb shell dumpsys battery | grep level`).
3. Turn Wireless debugging **off** on the watch (Wi-Fi debugging keeps the radio awake and would dominate the
   result). Wear the watch normally for 24 h (sleep included). Do not charge it.
4. After 24 h, turn Wireless debugging on, `connect` again (the port may have changed) and run:

   ```bash
   ./scripts/wear-device.sh battery-report
   ```

   - See: `Saved build/wear-battery/batterystats-<serial>-<timestamp>.txt` (gitignored, under `build/`) and a summary
     with the battery `level`, `Time on battery`, `Discharge`, the estimated power use, wake locks, wakeup alarms
     and Bluetooth lines. Keep the file for the report.

Record per run (table in the W-014 report):

| What | Where |
| --- | --- |
| Hours on battery, start and end level, **drain %/h** = (start − end) / hours | `level` lines before and after, `Time on battery` |
| Thelpy's estimated power use (mAh) and share of the total | "Estimated power use" section, the `pl.thelpy.app` uid line |
| Wakeups: Thelpy's wake lock count and time, wakeup alarms | "Wake lock" / "Wakeup alarm" lines of the Thelpy uid |
| Bluetooth: active time and Thelpy's Bluetooth power | "Bluetooth" lines (overall and Thelpy uid) |
| Batches sent vs. dropped (debug status "dropped" counter) | watch status screen, debug section |

Compare B with A: B must show clearly fewer Bluetooth wakeups (about one fifth of A's sends) and a lower drain %/h; if
B is not lower than A, sending is not bundled (check W-006/W-007).

Pass (provisional target, confirm with the team): run B lasts the full 24 h with ≥ 20 % left (drain ≤ ~3.3 %/h), Thelpy
is not the top consumer after the display, and no batches were dropped. Fail: the watch dies before 24 h, the dropped
counter is above 0 while the phone was nearby, or B drains as much as A.

## E-1 End-to-end with the phone

Prerequisites: S-1, S-2 (phone `remoteDebug`, watch `samsung` or `sim`), W-002 `MATCH`, the watch paired with the phone
in Galaxy Wearable.

1. **Link the phone.** Phone: onboarding → enter the link code.
   - The fixture code `K7M4QX` works **only in the mock flavor**. `remoteDebug` needs a real code generated by the
     therapist panel of the backend at `-Pthelpy.baseUrl` (Prism, `scripts/mock-server.sh`, answers with the contract's
     example response, which is enough to get past linking but stores nothing). Without a backend, run steps 2–6 and note that linking was skipped.
   - See: onboarding moves on to the consents. Fail: an error message about the code or the connection.
2. **Consents on.** Phone: "Dane z czujników" on (and "Liczniki momentów na serwerze" if the backend is real), then
   P06 "Połącz zegarek".
   - See: P06 finds the watch ("Szukamy zegarka…" then found), P29 Profil → Zegarek shows "Połączono: <watch name>".
     Fail: "Nie widzimy zegarka" (check W-002 signing and that Thelpy is installed on the watch).
3. **Watch collecting.** Watch: open Thelpy, grant the permissions, "Zbieraj dane" on.
   - See: "Pomiar: włączony", "Telefon: połączony"; `./scripts/wear-device.sh logs` shows the service running.
4. **Bundles arriving.** Wait 10 min.
   - See: "Ostatnia wysyłka" on the watch updates about every 5 min and "Czeka na wysłanie" returns to 0 (details in
     W-006 / W-007); the phone's P29 watch status stays connected, not stale.
5. **Mark from the tile.** Add the "Oznacz moment" tile on the watch, tap it.
   - See: "Zapisano moment" on the watch; within seconds a marked moment ("oznaczone") on the phone under Momenty.
     Fail: nothing on the phone after 1 min with the phone nearby.
6. **Backlog after a Bluetooth gap.** Run [W-005](#w-005-backlog-after-a-disconnect-phone) (≥ 1 h Bluetooth off on the
   phone, then on).
   - See: the backlog arrives in one go, moments are saved silently, nothing is lost, no duplicates.
7. **Delete watch data.** Watch: "Usuń dane z zegarka" → confirm.
   - See: "Czeka na wysłanie: 0"; data already on the phone stays there (the phone's own "Usuń wszystkie moje dane" in
     P29 is a separate check). Turn "Zbieraj dane" off: "Pomiar: wyłączony", no more batches reach the phone.

Pass: every step shows what it says, and at no point does the watch show stress information. Fail: any step's fail
case, a crash (`adb logcat -b crash` on either device), or stress wording on the watch.
