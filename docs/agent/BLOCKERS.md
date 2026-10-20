# Blockers

Format: `B-0xx · date · task · owner (agent | human) · what is needed · status (open | resolved)`.
The loop stops with `NEEDS_HUMAN` only when no other task is eligible.

## Open

- B-001 · 2026-10-16 · T-010 · human · Team review of `contracts/openapi.yaml` v0 (backend + web). Does not block mobile tasks. Update 2026-10-20: contract written at `contracts/openapi.yaml` (v0.1.0, validated by `:core:network:openApiValidate`); review rules in `contracts/README.md`; additions beyond SPEC §8 to review are listed in DECISIONS D-012. · open
- B-002 · 2026-10-16 · T-062/T-063 · human · Physical Galaxy Watch 8/9 + team's Wear OS app for end-to-end sensor test. The `:wear` app must use applicationId `pl.thelpy.app` and be signed with the same (shared, out-of-repo) debug keystore as the phone `remote` build, otherwise the Data Layer drops messages. The `:wear` app must also declare the Wear capability `thelpy_watch` (the phone uses it for connection state, T-062). Samsung Health Sensor SDK needs developer mode on the watch (Partner Program for distribution). · open
- B-003 · 2026-10-16 · SPEC §9.3 · human · Therapists to approve the list of ~15 feelings. · open
- B-004 · 2026-10-16 · SPEC §9.4 · human · Confirm 116 123 opening hours with the operator before release. · open
- B-005 · 2026-10-20 · T-008 · human · Roborazzi baselines (`core/testing/src/test/screenshots`, `app/src/test/screenshots`) were recorded on Windows; CLAUDE.md wants Linux. If CI `verifyRoborazzi*` fails on Linux, run `./gradlew recordRoborazziDebug recordRoborazziMockDebug` on Linux and commit the PNGs (later tasks recording on Windows have the same issue). · open
- B-006 · 2026-10-20 · T-061 · human · Team to tune the naive detector (k, m, minimum run length) on real watch data; on synthetic rest it yields ~1 false candidate per 45 h. Does not block mobile tasks. · open

## Resolved

