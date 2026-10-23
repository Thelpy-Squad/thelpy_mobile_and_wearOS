# Wear OS report (M9) — Thelpy for Galaxy Watch 8

Date: 2026-10-23 · Branch: `wojtek/mobile` (not pushed) · Gate: `./scripts/verify.sh` exit 0 on the final tree,
including the `:wear` sim tasks (assemble, unit tests, lint, detekt, Roborazzi, minified release, release R8 output
check, release unit tests). Commits: from 383f0fb (W-001) to the W-014 report commit.

Work was done with parallel agents (phone and watch chains in separate git worktrees, merged and re-gated on
`wojtek/mobile`), at Wojtek's request; tracking was kept in PLAN/PROGRESS/DECISIONS/BLOCKERS and
`docs/agent/WEAR_DEVICE_CHECKS.md`.

## What works

| Area | What | Tasks |
| --- | --- | --- |
| Module | `:wear` (`pl.thelpy.wear`, applicationId `pl.thelpy.app`, minSdk 30, compile/target 36), convention plugin `thelpy.wear.application`, flavors `sim` (always buildable, gated) and `samsung` (only when `wear/libs/*.aar` exists), no INTERNET in any variant | W-001 |
| Signing | `thelpy.debugKeystore` shared by `:app` and `:wear` debug builds, default-keystore fallback, `scripts/check-signing.sh` (MATCH here with the default key) | W-002 |
| Contract | `@Serializable` watch types + one `ThelpyWireJson` in `:core:model`, `WatchPaths` incl. capabilities, `EdaSample.status: Int?`, golden fixtures `contracts/wear/` encoded by the watch and decoded by the phone byte-for-byte (incl. IBIs sharing one timestamp) | W-003, W-014 |
| Phone | `thelpy_phone` capability (remote flavor), watch status Connected / Stale (> 15 min) / Disconnected + `lastBatchAt`, coalesced detection for 5-batch bundles and 1440-batch backlogs, prompts only for moments < 15 min old, quiet hours / daily limit / cooldown on the moment's own time, IBI storage key `(ts, seq)` with DB v2 migration | W-004, W-005 |
| Watch data path | 25 Hz accel → per-second variance of \|a\|, 60 s batches, Room outbox (24 h retention, dropped counters), 5-minute bundled flush to the nearby phone only, acks delete only their batch, unacked resent next interval, nothing lost without a phone | W-006, W-007 |
| "Oznacz moment" | Tile (one button, PendingIntent tap) + translucent activity + in-app button: confirms at once (haptic + "Zapisano moment"), mark sent immediately and never behind a backlog, queued without a phone and sent when the phone is reachable again | W-008, W-014 |
| Sensing | `SensorTrackers` + `ManagedTrackers` (capability check, watchdog, reconnect), deterministic `SimTrackers`, Samsung adapter (key names from SDK 1.4.1), foreground health service, boot restore, "Zbieraj dane" (default off), non-finite values dropped | W-009, W-010, W-014 |
| UI | Status screen, permissions flow, delete confirmation, debug-only panel (samples/min, dropped, send interval 1/5/15 min), Wear Material 3 themed from the phone tokens, no stress information | W-011 |
| Hardening | Minified release (R8 + shrink), serializers kept, release manifest test (only launcher, AckListenerService, tile exported), no logging in shipped sources (test + detekt + R8 Log stripping), delete-all clears outbox, marks, counters, open window and rotates the device id, race with a closing window fixed | W-012, W-014 |
| Device tooling | `scripts/wear-device.sh` (pair, connect, install-sim, install-samsung, logs, battery-reset, battery-report, devices) and `docs/agent/WEAR_DEVICE_CHECKS.md` | W-013 |

## Verified only by unit / JVM tests (no watch yet)

- Everything on the watch: Data Layer sending (`DataLayerSender` is compile-checked; its logic is behind `MessageSender`
  and tested with a fake), acks, capability lookup and reachability listener, tile rendering (TestTileClient), haptics,
  foreground service start on a real OS, boot restore, permission dialogs.
- Samsung SDK integration: adapter tests run only with the `.aar` present (not in the gate); the accelerometer raw → m/s²
  factor (D-068) and EDA's required permission (D-067) are unconfirmed.
- Phone ↔ watch end to end (same signing certificate, capabilities, bundled delivery, backlog behaviour).
- Battery: no measurement yet.
- Screenshots were recorded on Windows (B-005).

## Device checks pending for Wojtek

All in `docs/agent/WEAR_DEVICE_CHECKS.md`, in order: S-1 one-time watch setup → S-2 install both apps → W-001, W-002
(`check-signing.sh` with the real keystore must print MATCH), W-005, W-006/W-007, W-008, W-009, W-010 (permissions,
developer mode, 5-minute seated test, 1 h screen off), W-011, W-012 (minified release), W-014 (mark during a backlog,
refused start, phone return) → B-1 24 h battery test on watch #2 (1-minute and 5-minute interval) → E-1 end-to-end
with the phone.

## Open blockers

- B-002 (updated): the real Galaxy Watch 8 run (now with our own `:wear`), shared debug keystore, Health Sensor Service
  developer mode.
- B-012: the 24 h battery pass target in B-1 is provisional — confirm with the team.
- Unchanged and still relevant: B-005 (screenshots on Linux), B-006 (detector tuning on real data, now possible with
  watch data), B-007 / B-008 (consent semantics for sensor data and moment counters).

## Decisions taken (D-051 … D-081)

- Build and module: D-051 (Wear libraries capped at Compose 1.6.2 / Tiles 1.6.2 / ProtoLayout 1.4.2 by compileSdk 36),
  D-052 (shared debug signing, missing keystore file fails the build), D-072…D-074 (minified release, release checks).
- Contract: D-053 (keep `WatchPaths` / `SensorBatchAck` names), D-054 (`ThelpyWireJson` in `:core:model`, fixtures),
  D-081 (EDA without status → `null`; fixture with equal-timestamp IBIs; debug manifests note).
- Phone: D-055 (stale after 15 min, receipt time), D-056 (coalesced detection), D-057 (15-min prompt age, rate
  limits on the moment's own time), D-058 (IBI key `(ts, seq)`, DB v2), D-059 (THREE_MOMENTS scenario timing).
- Watch data path: D-060…D-064 (minute-aligned windows, retention, `WearConfig.SEND_INTERVAL_MINUTES` =
  `WatchTiming.SEND_INTERVAL`, flush policy, marks first, debug-only interval override, nearby node only),
  D-075…D-078 (marks decoupled from flushes, resend skip, at-most-once marks + reachability listener, delete
  generation).
- Sensing and UI: D-065…D-071, D-079 (default off, boot restore, sim permission, tracker layers, Samsung
  permissions and conversions, tile PendingIntent, UI flow, status line semantics, foreground-before-refusal),
  D-080 (non-finite values dropped, `closeNow` reset).

## Final review

An independent reviewer (fresh agent, no context of the work) reviewed `git diff 383f0fb^..HEAD` against the brief.
Nothing critical; findings and outcome:

| # | Severity | Finding | Outcome |
| --- | --- | --- | --- |
| 1 | Major | A flush held the link lock for the whole outbox: a mark during a 12-h backlog waited minutes, collection paused | Fixed (7325a09): mark confirmed at once and sent under its own short lock; conflated app-scope flush worker; test with 720 batches |
| 2 | Major | Delete race: a window closed just before "Usuń dane z zegarka" could be stored after it with the old device id | Fixed: delete generation shared with `clear()`; interleaving tests |
| 3 | Minor | Refused service start could crash (`startForeground` never called) | Fixed: foreground first, then stop; the throwing path is device-only |
| 4 | Minor | Marks fire-and-forget while phone comments claimed resend; queued marks waited for the next screen open | Fixed: comments corrected (at-most-once), reachability listener sends queued marks/batches when the phone returns |
| 5 | Minor | Non-finite EDA would make a batch rejected and resent for 24 h | Fixed: non-finite samples dropped on the watch |
| 6 | Minor | Screen-open / mark flushes resent batches whose acks were in flight | Fixed: batches sent less than one interval ago are skipped |
| 7 | Nit | `closeNow()` kept `windowStart` | Fixed |
| 8 | Nit | Fixture lacked equal-timestamp IBIs; EDA without status sent as -1 | Fixed: fixture regenerated, status `null` |
| 9 | Nit | Debug merged manifests export Compose preview/test activities | Not fixed (debug tooling only; release is clean), recorded in D-081 |

The reviewer verified: protected files untouched and the gate list only appended; no INTERNET in any merged manifest;
exported components and the ack filter; nearby-node-only sending; ack semantics on both ends; one serializer and
shared fixtures; IBI mapping and phone storage; retention; no logging, wakelocks or exact alarms; phone thresholds;
no new outbound path on the phone.

After the review, `MainActivityTest` (sim-specific permission flow) moved to `src/testSim` so
`testSamsungDebugUnitTest` passes as well.
