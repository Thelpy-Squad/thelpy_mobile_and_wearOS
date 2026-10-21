# Feature freeze report (M7-GATE) — Thelpy Android

Date: 2026-10-21 · Branch: `agent/mobile` · Gate: `./scripts/verify.sh` exit 0 on merge 244018b
(includes the release check build `:app:checkReleaseBuild`, D-047).

## Screens vs SPEC §5.2

No feature module uses `PlaceholderScreen` any more. All 32 pilot screens are implemented on both flavors
(mock data and remote via Prism / backend).

| Screen | Task | Status |
| --- | --- | --- |
| P01–P05 Powitanie → Połączono | T-031 | ✅ |
| P04 Skanowanie QR | T-080 | ✅ (real camera: needs-human) |
| P06–P09 Zegarek, Zgody, Blokada, Pierwszy tydzień | T-043 | ✅ |
| P10 Dziś, P20 Oznaczono moment | T-032 | ✅ |
| P11–P13 Ocena, P14 Historia | T-033, T-044 | ✅ |
| P15 Powiadomienie o momencie | T-063 | ✅ (device: needs-human) |
| P16 Opis momentu, P17 Momenty | T-035b, T-050 | ✅ |
| P18 Szczegóły, P19 Ustawienia momentów | T-064 | ✅ |
| P21 Terapia, P22 Zadanie | T-041 | ✅ |
| P23 Przypomnienie o zadaniu | T-042 | ✅ |
| P24 Notatki, P25 Dzień sesji | T-050–T-052 | ✅ |
| P26 Archiwum, P27 Co zobaczy terapeuta | T-053 | ✅ |
| P28 Pomoc w kryzysie | T-034 | ✅ (offline) |
| P29 Profil i prywatność, P30 Co jest wysyłane, P31 Usuń dane | T-073 | ✅ |
| P32 Terapia zakończona | T-074 (+ T-032 Dziś state) | ✅ |

Cross-cutting: session expiry (T-045), app lock (T-071), SQLCipher (T-070), privacy hardening + outbound
allowlist (T-072, D-045), privacy audit (T-075, `PRIVACY_AUDIT.md`), watch receiver + baselines + detection
(T-062, T-066, T-063), debug-only CSV export (T-065), release build quality (T-083).

## Open after freeze (M8)

- T-081 accessibility pass, T-082 dark mode pass (in progress, split by module), T-084 developer docs (in progress),
  M8-GATE MVP report.

## Open blockers (see BLOCKERS.md)

- B-001 contract review (+ proposal: per-type delete for moment counters, B-009).
- B-002 watch end-to-end with the team's `:wear` (same applicationId, debug keystore, capability `thelpy_watch`).
- B-003 feelings list, B-004 116 123 hours, B-005 Linux screenshot re-record, B-006 detector tuning.
- B-007 sensor-consent withdrawal: keep or erase stored sensor data. B-008 moment counters recorded before consent
  are uploaded retroactively. B-009 no server-side delete for counters. B-010 optional client-side session-day
  check before sharing. B-011 on-device verification list (FLAG_SECURE, SQLCipher, Keystore failure path, Wear
  listener, biometric prompt, notifications/deep links, camera, minified release).
