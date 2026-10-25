# Blockers

Format: `B-0xx · date · task · owner (agent | human) · what is needed · status (open | resolved)`.
The loop stops with `NEEDS_HUMAN` only when no other task is eligible.

## Open

- B-001 · 2026-10-16 · T-010 · human · Team review of `contracts/openapi.yaml` v0 (backend + web). Does not block mobile tasks. Update 2026-10-20: contract written at `contracts/openapi.yaml` (v0.1.0, validated by `:core:network:openApiValidate`); review rules in `contracts/README.md`; additions beyond SPEC §8 to review are listed in DECISIONS D-012. · open
- B-002 · 2026-10-16 · T-062/T-063 · human · Physical Galaxy Watch 8/9 + team's Wear OS app for end-to-end sensor test. The `:wear` app must use applicationId `pl.thelpy.app` and be signed with the same (shared, out-of-repo) debug keystore as the phone `remote` build, otherwise the Data Layer drops messages. The `:wear` app must also declare the Wear capability `thelpy_watch` (the phone uses it for connection state, T-062). Samsung Health Sensor SDK needs developer mode on the watch (Partner Program for distribution). Update 2026-10-23 (W-001): `:wear` is now built in this repo with applicationId `pl.thelpy.app`; shared debug signing (W-002) and the Data Layer capabilities follow in M9; the on-device end-to-end test stays open (`docs/agent/WEAR_DEVICE_CHECKS.md`). · open
- B-003 · 2026-10-16 · SPEC §9.3 · human · Therapists to approve the list of ~15 feelings. · open
- B-004 · 2026-10-16 · SPEC §9.4 · human · Confirm 116 123 opening hours with the operator before release. · open
- B-005 · 2026-10-20 · T-008 · human · Roborazzi baselines (`core/testing/src/test/screenshots`, `app/src/test/screenshots`) were recorded on Windows; CLAUDE.md wants Linux. If CI `verifyRoborazzi*` fails on Linux, run `./gradlew recordRoborazziDebug recordRoborazziMockDebug` on Linux and commit the PNGs (later tasks recording on Windows have the same issue). · open
- B-006 · 2026-10-20 · T-061 · human · Team to tune the naive detector (k, m, minimum run length) on real watch data; on synthetic rest it yields ~1 false candidate per 45 h. Does not block mobile tasks. · open
- B-007 · 2026-10-21 · T-075 · human · Withdrawing "Dane z czujników" stops ingestion and detection, but samples (≤ 7 days), windows and baselines already on the phone stay. Decide: keep (current; never leaves the phone) or erase sensor tables on withdrawal (with confirmation copy). · open
- B-008 · 2026-10-21 · T-075 · human · Moment counters recorded while "Liczniki momentów" was off are uploaded once the consent is given (the whole week is PUT). Decide: retroactive (current) or only counts from the consent date. · open
- B-009 · 2026-10-21 · T-075 · human · Withdrawing "Liczniki momentów" stops uploads, but counters already on the server stay; the contract has no per-type delete. Contract proposal for the team (B-001): `DELETE /patient/moment-stats`, or document that only delete-all removes them. · open
- B-010 · 2026-10-21 · T-075 · human · Shared notes are sent only from the P25 sheet; the session-day check is server-side (409). Optional: a client-side session-day check before `share` (defence in depth). · open
- B-011 · 2026-10-21 · M7 · human · On-device verification list: FLAG_SECURE (screenshots/recents blank on P11–P27), SQLCipher file unreadable without the key, Keystore failure path (D-037 recreates an empty DB), biometric prompt (T-071), moment/task notifications + deep links (T-042/T-063), QR camera (T-080), Wear listener with the team's `:wear` (B-002), minified release run (T-083), P31 destructive button colour. · open
- B-012 · 2026-10-23 · W-013 · human · The 24 h battery test pass target in WEAR_DEVICE_CHECKS B-1 (5-minute interval: 24 h with ≥ 20 % battery left, ≈ 3.3 %/h) is provisional, not from the brief. Confirm or replace it with the team before running the test on watch #2. · open
- B-013 · 2026-10-25 · M9 · team · Real-watch data (Galaxy Watch 8, D-085 export): from 10:00 to 12:37 while awake 0 of 161 windows were valid; window motion is the maximum per-second variance of |a| (median 11 m²/s⁴ by day, 0.0016 at night) against `motionThreshold` 0.5, so one wrist movement invalidates a 60 s window and the moment chart and detection see nothing during the day. The accelerometer scale looks right (night noise ≈ 0.04 m/s²). Algorithm team: decide the motion threshold / aggregation (placeholder in `SignalPipelineParams`, CODEOWNERS). Update 2026-10-25: threshold raised to 3.0 from this recording (D-087), pending the team's review; aggregation (window maximum) unchanged. · open

## Resolved

