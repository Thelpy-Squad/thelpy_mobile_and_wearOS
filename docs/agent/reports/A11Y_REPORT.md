# Accessibility and dark mode report (T-081 / T-082) — Thelpy Android

Date: 2026-10-21 · Branch: `agent/mobile`. The passes ran in two parallel agents split by module (to avoid
screenshot conflicts); every light / dark / font-2× Roborazzi baseline of every state was opened and reviewed.

Method: Compose semantics tests per module (`*AccessibilityTest`, `A11yPassTest`, `MomentsA11yTest`,
`TasksA11yTest`, `SettingsA11yTest`, `NotesScreenTest`, `ContentComponentsTest`) check each state at font scale 1
and 2: at least one heading, every clickable labelled, touch targets ≥ 48 dp, no clipped or ellipsized text; contrast
tests for primary/error text, snackbar, labels on primaryContainer and primary selection (≥ 4.5:1 text, ≥ 3:1 UI).

## Onboarding, Dziś, rating, help

- Every state has light, dark and 2× baselines (Dziś: 5 states and Help: error were light-only); all dark PNGs reviewed.
- Tokens only, no hardcoded colours; `error` appears only in the P03 code validation; stress is never red.
- Messages that appear on screen are polite live regions: P03 network, P04 camera, P05, P06 status, P07, P08, Dziś error.
- P05 widget rows and P06 pairing steps read as one stop each; the P06 steps title is a heading; the step badge grows with the font scale.
- P12 chosen feelings: a single read-only summary instead of checkboxes that navigated back.
- P13 "Ostatnie 7 dni" is a heading; P14 plurals use Polish rules on any device locale ("14 dni").
- P28 crisis help: each helpline is one heading stop ("Numer alarmowy, 112, Gdy zagrożone jest zdrowie lub życie"),
  heading navigation jumps between helplines, call/chat stay separate labelled buttons (commit 4366864).

## Moments, notes, tasks, settings, design system, notifications, app

- P24 sub-tabs broke words at 2× → they scroll from font scale 1.5.
- Bottom bar with 5 tabs at 2× broke labels → one line with ellipsis; TalkBack reads the full label (MVP uses 3 tabs).
- P19 daily limit was selected only by hue (1.25:1) → filled with `primary` (≥ 7:1 against surface).
- Live regions for the CodeInput error, P21 progress, P22 "Zrobione dziś", P31 server failure / deleting, P29 warnings.
- Headings on sheet and empty-state titles and WidgetCard headers; SessionCard and banners read as one item; P31 bullets hidden from TalkBack.
- Read-only P21 toggles (therapy ended) are disabled instead of doing nothing (`TaskItem.toggleEnabled`).
- The Help pill touched the screen edge on P29–P31 → 20 dp margin.
- Notifications used the system colour → `primary` token per theme, lock-screen version included (tested).
- Added dark and 2× screenshots for P21 all-done/waiting and P22 not-found; all states now have three variants.
- Accepted: tension bars are 1.3–3.5:1 against surface; the shape is carried by a `textSecondary` line (≥ 4.5:1) and the chart has a spoken summary.
- Checked, no issue: no red or `error` colour in stress, moment, task or lock UI; the app lock never composes app content underneath.

## Open (needs-human, B-011)

- TalkBack walk-through on a real device (all flows, focus order after navigation, live-region verbosity).
- Helpline numbers use tabular figures (`tnum`); the bundled Figtree may not support them and Robolectric renders a
  fallback-looking font — check on a device.
- Duplicated helpers (`polishPluralStringResource`, `A11yChecks`) per module — candidates for `:core:*`/`:core:testing`.
- Screenshots recorded on Windows (B-005).
