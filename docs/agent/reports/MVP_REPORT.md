# MVP report (M8-GATE) — Thelpy Android

Date: 2026-10-21 · Branch: `agent/mobile` (not pushed) · Gate: `./scripts/verify.sh` exit 0 on the final tree,
including `:app:checkReleaseBuild` (minified `remoteReleaseCheck` with release privacy guards, D-047).

All 66 PLAN tasks are `done`. Size: ~310 production Kotlin files in 20 modules, ~190 test classes,
~430 Roborazzi baselines, 50 decisions (D-001…D-050), 5 reports.

## MVP definition of done

| Item | Status | Evidence |
| --- | --- | --- |
| All pilot screens P01–P32 on the `remote` flavor (Prism or backend) | ✅ built · ⚠ remote run on a device/emulator is needs-human | No `PlaceholderScreen` left (FREEZE_REPORT); `remote` wiring + Prism script and contract smoke test (T-040, `scripts/mock-server.sh --smoke` passed locally); all flows tested on the mock flavor. |
| Watch data path implemented (receiver + pipeline + detector), verified with the simulator; device test listed | ✅ · device test needs-human (B-002, B-011) | T-062 Data Layer receiver (ack after store), T-060 pipeline, T-061 naive detector + golden vectors, T-063 orchestration + notifications, T-066 baselines; simulator scenarios `calm-day`/`three-moments`/`bus-run` (T-035a). |
| Outbound data limited to SPEC §7.1 (privacy audit) | ✅ | `OutboundDataAllowlistTest` (D-045), `PRIVACY_AUDIT.md` (T-075), `ForbiddenDependenciesTest` on debug and release-check variants. |
| SQLCipher, backup disabled, app lock working | ✅ · on-device checks needs-human | T-070 SQLCipher + Keystore-wrapped key (libs checked for 4 ABIs), `allowBackup=false` + data-extraction rules (T-004/T-072, `MergedManifestTest`), T-071 app lock (BIOMETRIC_WEAK \| DEVICE_CREDENTIAL). |
| Delete-all wipes phone and calls server | ✅ | `deleteAllData` calls `DELETE /patient` first, erases nothing on server failure, local-only wipe offered (D-026, P31 T-073); debug export files cleared too (T-075). |
| Reports: POC, FREEZE, PRIVACY_AUDIT, A11Y, MVP | ✅ | `docs/agent/reports/`: POC_REPORT, FREEZE_REPORT, PRIVACY_AUDIT, A11Y_REPORT, MVP_REPORT. |

## needs-human checks

1. **First CI run** — the agent never pushes. Push `agent/mobile`, let `.github/workflows/android.yml` run.
2. **Screenshots on Linux (B-005)** — all baselines were recorded on Windows; if CI's `verifyRoborazzi*` fails, re-record
   on Linux (`./gradlew recordRoborazziDebug recordRoborazziMockDebug`) and commit.
3. **Device tests (B-011):** FLAG_SECURE (screenshots/recents blank on P11–P27), SQLCipher file unreadable without the
   key, Keystore failure path (D-037 recreates an empty DB), biometric/PIN prompt and lockout, moment and task
   notifications + deep links, QR camera, TalkBack walk-through, helpline number font, P31 destructive colour,
   minified release run.
4. **Watch end-to-end (B-002):** the team's `:wear` with applicationId `pl.thelpy.app`, the shared debug keystore and
   the capability `thelpy_watch`; Samsung Health Sensor SDK developer mode.
5. **Battery test** — overnight run with the watch (BaselineWorker device-idle, DetectionWorker after each batch,
   one inexact alarm for reminders).
6. **Real backend integration** — run `remoteDebug` against the team's backend (`-Pthelpy.baseUrl=…`); contract review
   (B-001) incl. the proposal for per-type counter deletion (B-009).

## Open blockers / decisions for the team

B-001 contract review · B-002 watch · B-003 feelings list · B-004 116 123 hours · B-005 Linux screenshots ·
B-006 detector tuning on real data · B-007 keep vs erase sensor data on consent withdrawal · B-008 retroactive
moment counters · B-009 no server-side counter delete · B-010 optional client-side session-day check · B-011 device
verification list.

SPEC differences to fold back into SPEC (D-049): debug menu entry (launcher, not long-press), location of the sensor
simulator, `verify.sh --fast` wording.

## How it was built

M0 ran as sequential harness iterations; from T-011 on, tasks ran in parallel agents in git worktrees with the lead
merging and gating each branch (D-017). Integration problems found that way and fixed: an API 34 call on minSdk 30
(D-027), an Android-only regex crash found on a device (D-040), Robolectric application isolation (D-040), a Spotless
target walking agent worktrees (D-027), duplicate consent gates (D-048), and a lint unit-test-analysis crash under
parallel builds (D-050).
