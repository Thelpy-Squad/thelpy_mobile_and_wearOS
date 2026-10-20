# PoC report (M3-GATE) — Thelpy Android

Date: 2026-10-20 · Branch: `agent/mobile` · Gate: `./scripts/verify.sh` exit 0 on the merged tree
(commit 91db87c and the report commit after it).

## How it was built

M0 ran as sequential harness iterations (T-001…T-010). From T-011 on, tasks ran in parallel agents in separate
git worktrees, one task chain per agent; the lead merged each branch into `agent/mobile`, re-ran the full gate on
the merged tree and alone recorded PROGRESS/DECISIONS/BLOCKERS (D-017). Two integration fixes were needed
(`WorkersTest`, `BaselineWorkerTest` constructor changes) and two gate problems were fixed on the way (D-027).

## Definition of done

| Item | Status | Evidence |
| --- | --- | --- |
| All modules exist and build with `./scripts/verify.sh`; CI workflow defined; boundary check enforced | ✅ (CI run: needs-human) | 20 modules (T-003), `checkModuleBoundaries` (T-006), `.github/workflows/android.yml` (T-007). The agent never pushes, so CI has not run yet. |
| ThelpyTheme light/dark; ≥ 8 components with screenshots | ✅ | 25 public components (T-013…T-016), 126 design-system baselines, catalog in the debug menu (T-017). |
| Link with `K7M4QX` (mock), errors handled, tokens stored | ✅ | P01–P05 (T-031): invalid, expired (`EXP123` → 410), network, 429; tokens in the encrypted DataStore (T-024); single-flight refresh (T-022). |
| Bottom bar and Dziś driven by config; `single-widget` hides tabs | ✅ | T-030 navigation, T-032 Dziś, `PocFlowsTest` single-widget flow. |
| Rating persists across restarts | ✅ (with caveat) | T-033 + `PocFlowsTest`; "restart" = new activity on the same Hilt component and in-memory DB, not real process death (D-034). |
| Help screen works offline | ✅ | T-034, `HelpOfflineTest`, `PocFlowsTest` help flow. |
| ViewModel tests for onboarding, Dziś, rating; 3 UI flows | ✅ | VM tests in each feature; 6 flows in `PocFlowsTest` + `OnboardingFlowTest`, `SessionExpiryFlowTest`, `HelpOfflineTest`, `AppNavigationTest`. |
| `mockDebug` APK builds locally; CI artifact upload configured | ✅ | `app/build/outputs/apk/mock/debug/app-mock-debug.apk` (built by the gate); CI uploads it on every run (D-027). |

## What works (mock flavor)

- **Onboarding P01–P05:** welcome, disclaimer, code entry (manual; QR in T-080), linked patient "Marta Wiśniewska" with four pilot widgets; `MEDITATION_V2` hidden.
- **Dziś P10/P20:** cards from config only, single-widget mode, session day, therapy ended, error state; "Oznacz moment" → snackbar "Opisz" → P16.
- **Rating P11–P14:** feelings → face → saved with last 7 days; history with 7/30-day switch and top feelings. Ratings never leave the phone.
- **Moments P16/P17:** simulated watch (`calm-day`, `three-moments`, `bus-run`) → pipeline → naive detector → moments to describe; tension chart; learning banner. Descriptions stay local; only counters are uploadable, with consent.
- **Help P28:** 112 first, works offline.
- **Session expiry:** expired session → P03 with banner, data kept, relink works (`session-expired` scenario).
- **Debug menu (debug builds, own launcher "Thelpy · debug"):** mock scenarios/latency/errors, simulated watch, debug clock (incl. Thursday 16:30), seed/wipe data, component catalog.
- Already built beyond the PoC: Wear Data Layer receiver (T-062, needs a device), nightly baselines (T-066).

## Screenshots (Roborazzi baselines, light/dark/font 2x)

| Module | PNGs |
| --- | --- |
| `:core:designsystem` | 126 |
| `:feature:onboarding` | 45 |
| `:feature:rating` | 27 |
| `:feature:moments` | 15 |
| `:feature:today` | 14 |
| `:app` | 14 |
| `:feature:help` | 7 |
| `:core:testing` | 3 |

All were recorded on Windows; CLAUDE.md wants Linux (B-005). If CI's `verifyRoborazzi*` fails on Linux, re-record
there with `./gradlew recordRoborazziDebug recordRoborazziMockDebug` and commit the PNGs.

## Known gaps and risks

- **needs-human:** first CI run; Linux screenshot re-record (B-005); on-device smoke test of the APK; watch end-to-end with the team's `:wear` (B-002, capability `thelpy_watch`); contract review (B-001); feelings list (B-003); 116 123 hours (B-004); detector tuning on real data (B-006).
- The learning state on Dziś needs `learningStartDate`; it is set from the first watch window (T-066) and by onboarding P06–P09 (T-043, M4).
- The gate occasionally hits an internal lint/KSP crash when several builds run in parallel; a rerun passes. It has not been seen on a single build.
- Toolchain stays on the AGP 8 line (D-004): Compose 1.11, no compileSdk 37 libraries until a stable detekt supports AGP 9.

## Key decisions

D-004 toolchain · D-013…D-016 theme/models/time · D-018/D-019 sensing · D-020/D-021 network/mock · D-025/D-026
storage/repositories/outbox · D-027 gate fixes · D-028…D-036 navigation, screens, expiry, watch.
