# Thelpy Android — specification

Version 1.0 · 2026-10-16 · owner: Wojtek (mobile). Deadline for MVP: 2026-12-07.

---

## 1. Product in one page

Thelpy supports psychotherapy patients **between sessions**. The therapist decides which widgets the
patient sees (in a separate web app). The phone app shows those widgets, collects data from a Galaxy
Watch, and keeps everything private on the phone. On session day the therapist sees only aggregated
stress-moment counts, homework completion and — if the patient chooses — the patient's note.

Principles that shape every decision:

- **No contact between sessions.** The therapist sees nothing during the week. The app is not a
  messaging channel and never implies monitoring.
- **Privacy by architecture.** Private data has no remote code path at all (see §7.1).
- **Calm, non-judgmental UI.** No streaks, points, badges, red, exclamation marks, "good/bad day".
- **Modular.** Widgets come from server config; unknown widget types are ignored.
- **Pilot widgets:** stress moments, wellbeing rating, homework, private notes. Always available,
  never configurable: crisis help screen, profile & privacy.

Glossary: *moment* = a stress moment (auto-detected by the watch pipeline or marked manually);
*session day* = calendar day (Europe/Warsaw) of a scheduled therapy session; *cycle* = period between
two sessions (one note per cycle); *alias* = pseudonym given by the therapist (e.g. `P-27`).

---

## 2. Architecture

### 2.1 Modules

| Gradle path | Type | Package | Responsibility |
| --- | --- | --- | --- |
| `:app` | Android app | `pl.thelpy.app` | `MainActivity` (`FragmentActivity`), `ThelpyApplication` (Hilt, `Configuration.Provider`), `ThelpyNavHost`, the only module with flavors: `src/mock` (MockInterceptor, fixtures, MockSettings, simulated sensor binding), `src/remote` (real bindings), `src/debug` (debug menu, catalog) |
| `:core:model` | JVM | `pl.thelpy.core.model` | Domain models, enums (incl. `PartOfDay`), `SensorBatch` & watch messages |
| `:core:common` | JVM | `pl.thelpy.core.common` | Dispatcher qualifiers, `AppError`, `Clock` helpers, `SessionCalendar` |
| `:core:designsystem` | Android lib | `pl.thelpy.core.designsystem` | `ThelpyTheme`, tokens, components (§4), icons, illustrations |
| `:core:network` | Android lib | `pl.thelpy.core.network` | OpenAPI-generated DTOs/API, Retrofit, OkHttp, auth, error mapping (no flavors; the mock interceptor lives in `:app/src/mock`) |
| `:core:database` | Android lib | `pl.thelpy.core.database` | Room DB, entities, DAOs, `DatabaseFactory` (SQLCipher in MVP) |
| `:core:datastore` | Android lib | `pl.thelpy.core.datastore` | Tokens & settings in DataStore, encrypted with Keystore key |
| `:core:sensors` | Android lib | `pl.thelpy.core.sensors` | `SensorDataSource`, `SensorBatchSink` (implemented in `:core:data`), `SimulatedSensorSource`, `WearSensorSource` (Data Layer listener, the only module allowed to use `play-services-wearable`) |
| `:core:sensing` | JVM | `pl.thelpy.core.sensing` | Signal pipeline + `StressDetector` interface + `NaiveStressDetector` (algorithm owned by team) |
| `:core:data` | Android lib | `pl.thelpy.core.data` | Repositories, mappers, workers (sync, refresh, detection, baseline, retention) |
| `:core:notifications` | Android lib | `pl.thelpy.core.notifications` | Channels, notification builders, reminder scheduler |
| `:core:testing-jvm` | JVM | `pl.thelpy.core.testing.jvm` | `TestClock` (mutable `Clock`, Europe/Warsaw), synthetic signal builders |
| `:core:testing` | Android lib | `pl.thelpy.core.testing` | Fakes, `MainDispatcherRule` (JUnit 4), Roborazzi helpers, `@TestInstallIn` replacements, re-exports `:core:testing-jvm` |
| `:feature:onboarding` | Android lib | `pl.thelpy.feature.onboarding` | P01–P08 |
| `:feature:today` | Android lib | `pl.thelpy.feature.today` | P10, P20 |
| `:feature:rating` | Android lib | `pl.thelpy.feature.rating` | P11–P14 |
| `:feature:moments` | Android lib | `pl.thelpy.feature.moments` | P15–P19 |
| `:feature:tasks` | Android lib | `pl.thelpy.feature.tasks` | P21–P23 |
| `:feature:notes` | Android lib | `pl.thelpy.feature.notes` | P24–P27 |
| `:feature:help` | Android lib | `pl.thelpy.feature.help` | P28 |
| `:feature:settings` | Android lib | `pl.thelpy.feature.settings` | P29–P32 |
| `:feature:calendar` | Android lib | `pl.thelpy.feature.calendar` | Kalendarz: ratings + sessions by month (D-097) |
| `:wear` | Wear OS app | `pl.thelpy.wear` | Galaxy Watch app, built in this repo since M9 (PLAN W-001…W-014; D-051). Was reserved for the team before M9. |

### 2.2 Build setup

- Gradle Kotlin DSL, version catalog `gradle/libs.versions.toml`, convention plugins in `build-logic/convention`:
  `thelpy.android.application`, `thelpy.android.library`, `thelpy.android.library.compose`,
  `thelpy.android.feature` (library + compose + hilt + standard feature deps), `thelpy.android.hilt`,
  `thelpy.android.room`, `thelpy.jvm.library`, `thelpy.android.test` (Robolectric, Roborazzi, Turbine).
- Toolchain: JDK 21 toolchain, Java/Kotlin target 17. Kotlin 2.x with the Compose compiler Gradle plugin,
  KSP (Room, Hilt). No kapt. **AGP: the newest stable version that Hilt, KSP, Room, Roborazzi, Kover, detekt and
  the openapi-generator plugin all support** (check their release notes). On AGP 9+ (built-in Kotlin) do not
  apply `org.jetbrains.kotlin.android`; use only `androidComponents` and the new DSL (no `applicationVariants`).
  Record the chosen versions in DECISIONS.md.
- `compileSdk`/`targetSdk`: latest stable platform installed. `minSdk = 30` (decision D-001, revisit when
  watch pairing requirements are confirmed).
- `applicationId = "pl.thelpy.app"`. Flavor dimension `backend`: `mock` (suffix `.mock`, label
  "Thelpy Mock") and `remote` (no suffix). Build types `debug` and `release` (R8 on, `isShrinkResources`).
- `BuildConfig.BASE_URL` from Gradle property `thelpy.baseUrl` (default `http://10.0.2.2:4010/` for
  `remoteDebug`; required for `remoteRelease`, validated lazily by a task wired into `preRemoteReleaseBuild` —
  never at configuration time, which would break every build). `mock` uses `https://mock.thelpy.local/`.
- `lint { checkDependencies = true }` in `:app` so `lintMockDebug` covers library modules.
- `android:allowBackup="false"`, `dataExtractionRules` excluding everything, `usesCleartextTraffic=false`;
  debug-only network security config allows cleartext to `10.0.2.2` and `localhost`.

### 2.3 Key libraries

Compose BOM + Material 3, Navigation Compose (type-safe routes, `kotlinx.serialization`), Lifecycle
(`collectAsStateWithLifecycle`), Hilt (+ `hilt-navigation-compose`, `hilt-work`), Retrofit + OkHttp +
`kotlinx-serialization-json`, Room (+ KSP), DataStore, WorkManager, `androidx.biometric`, CameraX +
ZXing core (QR), `material-icons-extended` (Rounded set), SQLCipher for Android (`net.zetetic:sqlcipher-android`)
in MVP, Timber (debug only). Tests: JUnit 4 (Robolectric) / JUnit 5 for JVM modules, Robolectric,
Roborazzi, Turbine, `kotlinx-coroutines-test`, MockWebServer, `work-testing`, `room-testing`.
OpenAPI: `org.openapi.generator` Gradle plugin.

---

## 3. Design tokens (exact values)

Font: **Figtree** (OFL), variable font. Download exactly:

```bash
curl -fsSL -o core/designsystem/src/main/res/font/figtree.ttf https://raw.githubusercontent.com/google/fonts/main/ofl/figtree/Figtree%5Bwght%5D.ttf
curl -fsSL -o core/designsystem/src/main/assets/licenses/OFL.txt https://raw.githubusercontent.com/google/fonts/main/ofl/figtree/OFL.txt
```

Define weights from the single file: `Font(R.font.figtree, FontWeight.W400, variationSettings =
FontVariation.Settings(FontVariation.weight(400)))`, same for 500 and 600. If the download fails, use
`FontFamily.SansSerif`, log an `agent` blocker and continue.

### 3.1 Colors

| Token | Light | Dark | Usage |
| --- | --- | --- | --- |
| background | #F7F4EE | #161A18 | Screen background |
| surface | #FFFDF9 | #1F2421 | Cards, sheets, bottom bar |
| surfaceMuted | #EFE8DC | #282E2A | Text fields, section backgrounds, code cells |
| primary | #2F5D4A | #8FC1A8 | Main button (one per screen), selection, active switch |
| onPrimary | #FFFFFF | #0F241A | Content on primary |
| primaryContainer | #DCE7DC | #2C4537 | Selected chips, active tab pill, tonal button, privacy banner |
| onPrimaryContainer | #1B3A2D | #CFE6D8 | Content on primaryContainer |
| secondary | #A8BFA9 | #7E9A82 | Decoration only (illustrations) |
| accent | #B06A4C | #E0A084 | Moment dot/marker, illustration detail; never text |
| textPrimary | #1F2A24 | #ECEAE4 | Main text |
| textSecondary | #5E6B63 | #A9B2AC | Secondary text, inactive tabs |
| outline | #DDD5C7 | #39403B | Card borders, dividers (decorative) |
| outlineStrong | #78837B | #7D877F | Control borders (chip, checkbox, switch, code cell), step dots |
| error | #9E4A36 | #E8A08C | Form validation ONLY |
| tensionCalm | #A8BFA9 | #5E7D66 | Tension scale low |
| tensionNeutral | #E6DCCB | #4A463E | Tension scale mid |
| tensionHigh | #D9A77E | #8A5C3C | Tension scale high (warm sand, not red) |
| feelingPleasant | #EEF4EB | #222E26 | Unselected pleasant feeling chip (D-095) |
| feelingDifficult | #F8ECE0 | #30271F | Unselected difficult feeling chip, never red (D-095) |
| feelingDifficultSelected | #EBC9A8 | #5A3E2B | Selected difficult feeling chip, content textPrimary (selected pleasant = primaryContainer) |
| scrim | #52161A18 (32%) | #8F000000 (56%) | Behind sheets/dialogs |
| inverseSurface | = textPrimary | = textPrimary | Snackbar |
| onInverseSurface | = background | = background | Snackbar text |

Map to Material 3 `ColorScheme` (primary, onPrimary, primaryContainer, onPrimaryContainer, secondary,
background, onBackground=textPrimary, surface, onSurface=textPrimary, surfaceVariant=surfaceMuted,
onSurfaceVariant=textSecondary, outline=outlineStrong, outlineVariant=outline, error, inverseSurface,
inverseOnSurface, scrim). Expose the full token set as `ThelpyColors` via `LocalThelpyColors`.
Dark theme follows the system setting.

### 3.2 Typography (Figtree)

| Style | Size / line height | Weight | Letter spacing | Material slot |
| --- | --- | --- | --- | --- |
| display | 32 / 40 sp | 600 | −0.01 em | displaySmall |
| headline | 24 / 32 sp | 600 | 0 | headlineSmall |
| title | 20 / 28 sp | 600 | 0 | titleLarge |
| titleSmall | 16 / 24 sp | 600 | 0 | titleMedium |
| body | 16 / 24 sp | 400 | 0 | bodyLarge |
| bodySmall | 14 / 20 sp | 400 | 0 | bodyMedium |
| label | 14 / 20 sp | 500 | 0 | labelLarge |
| caption | 12 / 16 sp | 500 | 0 | labelMedium / bodySmall |

Body text never below 16 sp. Layouts must survive fontScale 2.0 (scroll, no clipping, no fixed text heights).

### 3.3 Spacing, shapes, sizes, motion

- Spacing: `xs 4`, `s 8`, `m 12`, `l 16`, `screen 20`, `xl 24`, `xxl 32`, `xxxl 48` (dp).
  Screen horizontal margin 20 dp; gap between cards 12 dp; card padding 16 dp; between sections 24 dp.
- Shapes: `small 8` (text fields, banners, snackbar, cells), `medium 16` (cards), `large 24` (bottom sheet
  top corners), `full` (buttons, chips, switches, nav pill).
- No elevation/shadows: hierarchy via surface color + 1 dp `outline` border.
- Sizes: min touch target 48 dp; primary button height 56 dp; small button 40 dp; chip height 40 dp.
- Motion: transitions 250–300 ms `FastOutSlowIn`; "breathing" animations 4–6 s; respect
  `Settings.Global.ANIMATOR_DURATION_SCALE == 0` (reduced motion) by disabling decorative animation.
- Icons: always through a `ThelpyIcons` object; implementation `Icons.Rounded.*` from material-icons-extended
  (deviation from Material Symbols weight 300, decision D-002, with a vector-drawable fallback). Key icons: Help `SupportAgent`/`Support`, moment `Bolt`, watch `Watch`, manual
  `TouchApp`, session `EventAvailable`, privacy `Lock`, learning `Eco`, check `Check`.
- Illustrations: simple vector drawables — organic shapes (leaf, circles) in primaryContainer, secondary,
  one accent dot. No faces, no people.

---

## 4. Components (`:core:designsystem`)

All take `modifier: Modifier = Modifier` and have previews (light, dark, fontScale 2f) and Roborazzi tests.

| Id | Composable | Key parameters | States / notes |
| --- | --- | --- | --- |
| C01 | `ThelpyButton` | `text`, `onClick`, `variant: Filled/Tonal/Text/Destructive`, `size: Regular/Small`, `icon`, `enabled`, `loading`, `fullWidth` | Pill shape; Filled = primary; Destructive = outlined error (only "Usuń wszystkie moje dane") |
| C02 | `ThelpyTopBar` | `title`, `large`, `onBack?`, `showHelp`, `showProfile`, `onHelp`, `onProfile` | Help + Profile on every screen after onboarding |
| C03 | `ThelpyBottomBar` | `items: List<NavItem>`, `selected`, `onSelect` | 3–5 items from config; active item = primaryContainer pill; no badges |
| C04 | `HelpButton` | `onClick`, `compact` | primaryContainer pill with icon + "Pomoc"; never red |
| C05 | `WidgetCard` | `icon`, `title`, `meta`, `state: Empty/InProgress/Done/Learning`, `actionLabel?`, `onAction`, `content` | Done = calm check, no rewards |
| C06 | `EmotionChip` | `label`, `selected`, `enabled`, `onClick` | Selected = primaryContainer + check icon (not color only) |
| C07 | `EmotionGroup` | `rows: List<List<String>>`, `selected: Set<String>`, `onToggle`, `layout: Rows/Wrap` | Rows layout: 3 rows scroll horizontally together; counter "Wybrano: n" |
| C08 | `FaceScale` | `value: Int?` (1–5), `onSelect`, `small` | One color (primary) for all faces; caption with label; radio semantics |
| C09 | `MoodHistory` | `days: List<DayMood>`, `mode: Week/Month` | Empty day = small dot; `DayMood.session` = visit pill under the label. Family (D-097): `MoodGlyph`, `MoodCalendarDay` (day number, glyph, visit pill; today ring, selected primaryContainer; one selectable stop ≥ 48 dp), `MoodCalendarLegend` |
| C10 | `MomentCard` | `time`, `source: Watch/Manual`, `status: ToDescribe/Described/ForSession`, `series?`, `note?`, `feelings` | Accent dot = to describe; no HR/HRV numbers |
| C11 | `TensionChart` | `series: List<Float>` (0..1), `markerIndex`, `showAxis`, `timeLabel` | Canvas bars in tension scale + textSecondary line + accent marker; axis "−15 min · moment · +15 min" |
| C12 | `TaskItem` | `title`, `recurrenceLabel`, `reminderLabel`, `state: Todo/Done/Waiting`, `onToggle`, `onOpen?` | Overdue = "Czeka", never red |
| C13 | `NoteSection` | `title`, `text`, `onTextChange`, `items: List<NoteItem>`, `custom`, `limit?` | Muted field; "Od terapeuty" tag when custom |
| C14 | `TakeToSessionButton` | `added`, `onToggle` | Outline → primaryContainer when added; shows snackbar with "Cofnij" at call site |
| C15 | `SessionCard` | `dateLabel`, `timeLabel`, `relativeLabel`, `viewStatus: Locked/Today`, `therapistName` | Locked: "Widok sesji odblokuje się w dniu sesji" |
| C16 | `NotificationPreview` | — | Not a runtime component; notifications are built in `:core:notifications` (§11) |
| C17 | `ThelpyBottomSheet` | `title`, `subtitle`, `actions`, `content` | ModalBottomSheet wrapper, top radius 24 |
| C18 | `HelplineRow` | `name`, `number`, `availability?`, `emphasized`, `chatLabel?`, `onCall`, `onChat` | Number 28 sp semibold tabular; call button min 56 dp |
| C19 | `ToggleRow` | `title`, `description?`, `checked`, `onCheckedChange`, `locked`, `lockedLabel` | Locked → disabled switch + lock icon + "Ustawia terapeuta" |
| C20 | `CodeInput` | `value`, `onValueChange`, `state: Empty/Filled/Error/Expired`, `onScanQr?` | 6 cells shown as 3+3; uppercase alnum; error message text (not only color) |
| C21 | `EmptyState` | `title`, `body?`, `actionLabel?`, `onAction` | Logo illustration (D-104); never blaming copy |
| C22 | `ThelpyBanner` | `tone: Neutral/Privacy/Learning`, `title?`, `text` | Privacy uses Lock icon |
| C23 | `ThelpySnackbarHost` | host styling | inverseSurface; action underlined |
| C24 | `StepDots` | `count`, `current` | Active = wide pill primary |
| C25 | — | Wear components | Out of agent scope |
| C26 | — | Web components | Out of scope (web app) |

---

## 5. Screens

Phone frame 412×915 dp. Each "state" below needs a Roborazzi screenshot (mock fixtures).

### 5.1 Navigation map

```
Root ─┬─ Onboarding graph (no session token): P01 → P02 → P03 (↔ P04) → P05 → P06 → P07 → P08 → Main
      └─ Main graph (token present)
           ├─ Bottom tabs (from config): Dziś [always] · Notes [NOTES or MOMENTS enabled] · Terapia [HOMEWORK enabled]
           │     (Wgląd / Ćwiczenia reserved for later widget types INSIGHT / EXERCISES — hidden in MVP)
           ├─ Rating flow: P11 → P12 → P13 ; history P14
           ├─ Kalendarz (D-097)   ← Dziś calendar card, P14 "Zobacz kalendarz"
           ├─ Moments: P16 (sheet) · P17 (tab inside Notes) · P18 · P19
           ├─ Tasks: P21 (Terapia tab) · P22
           ├─ Notes: P24 (Notes tab) · P25 (sheet on session day) · P26 · P27
           ├─ Help P28            ← top bar on every screen; deep link thelpy://help
           └─ Settings P29–P32    ← top bar profile icon
Deep links: thelpy://moment/{id}, thelpy://task/{id}, thelpy://rating, thelpy://help
```

Widget → UI mapping: `MOMENTS` → Today card + Notes/Momenty tab; `WELLBEING_RATING` → Today card +
rating flow; `HOMEWORK` → Today card + Terapia tab; `NOTES` → Today card + Notes/Notatka tab.
Disabling a widget hides UI but never deletes local data. Unknown types are ignored.

### 5.2 Screen list

| Id | Screen | Content (top → bottom) | States |
| --- | --- | --- | --- |
| P01 | Powitanie | Wordmark "Thelpy" (Figtree 600), tagline "Spokojna przestrzeń między sesjami", illustration, Filled "Zaczynamy" | default |
| P02 | Zanim zaczniesz | Neutral banner: app is not monitored and not an emergency service; "W kryzysie zadzwoń pod 112 lub 116 123"; link "Zobacz numery pomocy" (→ P28); checkbox "Rozumiem"; "Dalej" | unchecked (Dalej disabled), checked |
| P03 | Połącz z terapeutą | "Wpisz kod od terapeuty", CodeInput, Text "Skanuj kod QR", Privacy banner "Nie podajesz maila ani numeru telefonu", "Połącz" | empty, filled, invalid code, expired code, loading, session expired (T-045), account deleted (D-099) |
| P04 | Skanowanie QR | Camera preview with rounded frame, hint, Text "Wpisz kod ręcznie" | scanning, camera permission denied (EmptyState + "Otwórz ustawienia") |
| P05 | Połączono | "Połączono z: {therapist}", list of enabled widgets with one-line descriptions, "Wszystkie ustawienia zobaczysz w Profilu", "Dalej" | default |
| P06 | Połącz zegarek | Watch illustration, steps, status | searching, connected (model name), no watch → Text "Pomiń na razie" |
| P07 | Zgody | ToggleRows: Powiadomienia (requests POST_NOTIFICATIONS), Dane z czujników (processed on phone), Liczniki momentów na serwerze ("tylko liczba i pora dnia, bez treści; terapeuta widzi je w dniu sesji"); link "Co jest wysyłane" (→ P30) | default |
| P08 | Blokada aplikacji | Choose device lock/biometrics (default on), "Przejdź do aplikacji" (last onboarding step, D-102) | choose, set |
| P10 | Dziś | Top bar large "Dziś" (Help, Profile); display greeting by time of day ("Dzień dobry"/"Dobry wieczór") — no name; SessionCard; WidgetCards for enabled widgets (rating + calendar card with this week's MoodHistory and "Zobacz kalendarz" (D-097), moments to describe, today's tasks, notes); Tonal "Oznacz moment" (if MOMENTS); bottom bar | no rating yet, rated, single widget, therapy ended (→ P32 banner), dark, fontScale 2 |
| P11 | Ocena — uczucia | Back, StepDots 1/2, headline "Co było dziś obecne?", EmotionGroup (§9.3), "Dalej" (enabled ≥1) | none, 3 selected, wrap layout variant |
| P12 | Ocena — buźka | StepDots 2/2, selected chips, headline "Jak oceniasz cały dzień?", FaceScale, "Zapisz" | none, selected |
| P13 | Zapisano | Calm check, "Zapisano ocenę na dziś", MoodHistory week, Tonal "Wróć do Dziś" | default |
| P14 | Historia samopoczucia | Segmented 7 / 30 dni, MoodHistory, "Najczęstsze uczucia" chips, Tonal "Zobacz kalendarz" (D-097); no trends | week, month, little data (EmptyState) |
| — | Kalendarz (D-097) | Back; month header (arrows, "Marzec 2026"), weekday row pn–nd, month grid of `MoodCalendarDay` (face, visit pill, today ring), legend; selected day in a WidgetCard: visits "Wizyta o 17:00, 50 min", "Ocena dnia: …" + feelings, "Oceń dzień" for today unrated | today rated, rate today, past visit selected, empty, loading |
| P15 | Powiadomienie o momencie | System notification (§11) | lock screen public, expanded |
| P16 | Opis momentu (sheet) | Time, TensionChart, field "Co się działo?", EmotionGroup, TakeToSession toggle, "Zapisz", Text "Opiszę później" | empty, filled |
| P17 | Momenty (tab in Notes) | Filter "Do opisu / Wszystkie", MomentCards grouped by day, gear → P19 | list, empty |
| P18 | Szczegóły momentu | TensionChart with axis, description, feelings, source, TakeToSession, "Edytuj", "Usuń" | described, not described |
| P19 | Ustawienia momentów | Daily prompt limit 0–5 (default 3), ToggleRow "Tylko zapisuj, nie pytaj", quiet hours (default 22:00–07:00) | default |
| P20 | Oznaczono moment | P10 with snackbar "Zapisano moment z {HH:mm}" + action "Opisz" | default |
| P21 | Terapia | Top bar large "Terapia", SessionCard, "Zadania domowe" list of TaskItems, link "Co zobaczy terapeuta" (→ P27) | in progress, all done, no tasks (EmptyState) |
| P22 | Zadanie | Title, description, recurrence & reminder, this-week completion dots, Filled "Zrobione", optional note field | todo, done today |
| P23 | Przypomnienie o zadaniu | Notification with "Zrobione" action | — |
| P24 | Notes (tab) | Sub-tabs Notatka / Momenty / Archiwum; Privacy banner "Tylko dla Ciebie — terapeuta nie widzi notatki w tygodniu"; NoteSections from config (default: "Co się wydarzyło w tym tygodniu", "Jakie uczucia były obecne", "O czym chcę porozmawiać") + custom sections; items added via TakeToSession shown in "O czym chcę porozmawiać" | empty, in progress, with items |
| P25 | Dzień sesji (sheet) | Shown once on session day: "Dziś sesja o {HH:mm}. Co zrobić z notesem?" — Filled "Pokaż w widoku sesji", Tonal "Otworzę na sesji", Text "Zostaw dla siebie"; privacy banner | default |
| P26 | Archiwum | Past cycles (date of session), read-only | list, empty |
| P27 | Co zobaczy terapeuta | Preview: moment counts by day and part of day (no content), task completion, note only if shared | before session day ("Terapeuta zobaczy to w {dzień}"), on session day |
| P28 | Pomoc w kryzysie | Top bar "Pomoc w kryzysie" (back, no Help/Profile); calm line "Jeśli jest Ci bardzo trudno, porozmawiaj z kimś teraz"; HelplineRows (112 emphasized first, then §9.4); bottom neutral banner "Thelpy nie jest monitorowane"; works offline; no illustrations | light, dark, offline |
| P29 | Profil i prywatność | Connected therapist, enabled widgets as locked ToggleRows, consents, watch data collection toggle, app lock, notifications, link P30, Destructive "Usuń wszystkie moje dane" | default |
| P30 | Co jest wysyłane | Three sections: "Zostaje na telefonie", "Trafia na serwer", "Kiedy widzi to terapeuta" (copy §6) | default |
| P31 | Usuń wszystkie dane | Dialog: consequences list, "Tego nie da się cofnąć", Destructive "Usuń dane", Text "Anuluj" | default, deleting |
| P32 | Terapia zakończona | P10 with neutral banner "Terapia została zakończona. Twoje dane są tylko do odczytu", widgets without actions, reminders off | default |

---

## 6. Microcopy (Polish, gender-neutral)

Tone: second person, warm, short; describe, don't judge; propose, don't command. Never "czułeś/aś",
"zrobiłeś". Verbs on buttons. Sentence case. No emoji, no exclamation marks.

| Key | Text |
| --- | --- |
| moment_prompt_title | Twoje ciało było przed chwilą bardziej spięte |
| moment_prompt_body | Chcesz zapisać, co się działo? |
| moment_prompt_public | Thelpy · Masz chwilę? |
| moment_action_now / later | Opisz teraz / Później |
| moment_saved | Zapisano moment z %1$s |
| rating_question_feelings | Co było dziś obecne? |
| rating_question_face | Jak oceniasz cały dzień? |
| rating_saved | Zapisano ocenę na dziś |
| rating_selected_count | Wybrano: %d |
| face_1…face_5 | Bardzo trudny · Trudny · Różnie · Dość dobry · Dobry |
| task_waiting | Czeka do %1$s |
| notes_private_banner | Tylko dla Ciebie — terapeuta nie widzi notatki w tygodniu. |
| session_locked | Widok sesji odblokuje się w dniu sesji |
| session_today | %1$s widzi dziś widok sesji |
| empty_generic | Nic tu jeszcze nie ma |
| not_monitored | Thelpy nie jest monitorowane i nie jest usługą ratunkową. |
| sent_stays_title | Zostaje na telefonie |
| sent_stays_body | Notatki, oceny samopoczucia, opisy momentów, dane z zegarka. |
| sent_server_title | Trafia na serwer |
| sent_server_body | Pseudonim nadany przez terapeutę, ustawienia widżetów, wykonane zadania, liczba momentów w porach dnia (bez treści). |
| sent_when_title | Kiedy widzi to terapeuta |
| sent_when_body | Tylko w dniu sesji. Notatkę widzi wyłącznie wtedy, gdy ją udostępnisz. |
| error_invalid_code | Ten kod nie działa. Sprawdź go z terapeutą. |
| error_expired_code | Kod wygasł. Poproś o nowy na sesji. |
| error_network | Nie udało się połączyć. Spróbuj ponownie za chwilę. |
| therapy_ended | Terapia została zakończona. Twoje dane są tylko do odczytu. |
| delete_confirm | Tego nie da się cofnąć. Usuniemy wszystkie dane z telefonu i z serwera. |

---

## 7. Data

### 7.1 Ownership (non-negotiable)

| Data | Source of truth | Leaves the phone? | Repository |
| --- | --- | --- | --- |
| Config (widgets, sessions, note sections, helplines, therapy status) | Server, cached in Room | read only | `ConfigRepository` |
| Tasks | Server definitions; completions on phone | completion (id, date, note) | `TaskRepository` |
| Wellbeing ratings + feelings | Phone | **never** | `RatingRepository` |
| Notes (cycles, sections, items) | Phone | only on explicit share on session day | `NotesRepository` |
| Moments (time, description, feelings) | Phone | **never** (only bucket counts) | `MomentRepository` |
| Moment bucket counts | Phone → server | date × partOfDay × source × count | `MomentRepository` |
| Raw IBI/EDA/motion, windows, baseline | Phone | **never** | `SensorRepository` |
| Tokens, settings | Phone (DataStore, encrypted) | tokens in auth header only | `SessionRepository`, `SettingsRepository` |

### 7.2 Domain models (`:core:model`, sketch)

```kotlin
enum class WidgetType { MOMENTS, WELLBEING_RATING, HOMEWORK, NOTES, INSIGHT, EXERCISES, QUESTIONNAIRES, UNKNOWN }
enum class TherapyStatus { ACTIVE, ENDED }
data class PatientConfig(val version: Int, val alias: String, val therapistName: String, val therapyStatus: TherapyStatus,
    val widgets: Set<WidgetType>, val sessions: List<Session>, val noteSections: List<NoteSectionDef>,
    val helplines: List<Helpline>, val learningPeriodDays: Int, val momentDefaults: MomentDefaults)
data class Session(val id: String, val startsAt: Instant, val durationMinutes: Int)
data class NoteSectionDef(val key: String, val title: String, val custom: Boolean, val order: Int)
data class Helpline(val id: String, val name: String, val number: String, val availability: String?,
    val chatLabel: String?, val chatUrl: String?, val emphasized: Boolean, val order: Int)
enum class TaskKind { ONCE, RECURRING }
data class HomeworkTask(val id: String, val title: String, val description: String, val kind: TaskKind,
    val daysOfWeek: Set<DayOfWeek>, val dueDate: LocalDate?, val reminderTime: LocalTime?, val active: Boolean)
data class TaskCompletion(val id: String, val taskId: String, val date: LocalDate, val note: String?)
data class Rating(val date: LocalDate, val face: Int, val feelings: Set<String>)
enum class MomentSource { WATCH, MANUAL }
enum class MomentStatus { TO_DESCRIBE, DESCRIBED }
data class Moment(val id: String, val startedAt: Instant, val source: MomentSource, val status: MomentStatus,
    val description: String?, val feelings: Set<String>, val takeToSession: Boolean, val detectorVersion: String?)
enum class PartOfDay { NIGHT /*22–06*/, MORNING /*06–10*/, MIDDAY /*10–14*/, AFTERNOON /*14–18*/, EVENING /*18–22*/ }
```

### 7.3 Room schema (`ThelpyDatabase`, `exportSchema = true`, schemas in `core/database/schemas`)

| Entity | Columns | Notes |
| --- | --- | --- |
| `config_cache` | `id` (=1), `version`, `json`, `fetched_at` | whole config as JSON |
| `task` | `id` PK, `title`, `description`, `kind`, `days_of_week`, `due_date`, `reminder_time`, `active` | replaced on refresh |
| `task_completion` | `id` PK (UUID), `task_id`, `date`, `note`, `sync_state` | outbox (PENDING/SYNCED) |
| `rating` | `date` PK, `face`, `created_at`, `updated_at` | local only |
| `rating_feeling` | `date`, `feeling` (PK both) | |
| `note_cycle` | `id` PK, `session_id`, `started_at`, `archived_at`, `share_mode` (NONE/SHARED/AT_SESSION/PRIVATE), `shared_at` | one active cycle |
| `note_section` | `cycle_id`, `section_key` (PK both), `title`, `text`, `updated_at` | |
| `note_item` | `id` PK, `cycle_id`, `moment_id?`, `feeling?`, `label`, `added_at` | TakeToSession items |
| `moment` | `id` PK, `started_at`, `source`, `status`, `description`, `take_to_session`, `detector_version` | local only |
| `moment_feeling` | `moment_id`, `feeling` | |
| `moment_bucket` | `date`, `part_of_day`, `source` (PK all), `count`, `sync_state` | the only moment data uploaded |
| `ibi_sample` | `ts` PK, `ibi_ms`, `status` | retention 7 days |
| `eda_sample` | `ts` PK, `value` | retention 7 days |
| `motion_sample` | `ts` PK, `variance` | retention 7 days |
| `sensor_window` | `window_start` PK, `rmssd`, `mean_hr`, `eda_level`, `motion`, `valid` | 60 s windows every 30 s; kept for therapy duration |
| `baseline` | `computed_at` PK, `rmssd_median`, `rmssd_mad`, `hr_median`, `hr_mad`, `days_of_data` | |
| `sensor_batch_receipt` | `batch_id` PK, `received_at` | idempotent batch ingestion |

Retention: `RetentionWorker` daily deletes raw samples older than 7 days. "Usuń wszystkie moje dane"
clears all tables, DataStore, scheduled work, notifications, then calls `DELETE /patient`.

---

## 8. API contract (backend API 1.1.0, D-096)

`contracts/openapi.yaml` is the mobile subset of the backend's `api-specification.yaml`
(Thelpy-Squad/thelpy_backend), which owns the contract. No base path: the backend serves the paths from the root
(`servers: - url: /`). JSON camelCase. Dates `YYYY-MM-DD`, date-times ISO-8601 with offset. IDs are UUID strings.
Errors: RFC 7807 `application/problem+json` (`ProblemDetail`) with extra `code`. Auth: `Authorization: Bearer <access>`.

| Method & path | Request | Response | Errors (`code`) |
| --- | --- | --- | --- |
| `POST /patient/link` (no auth) | `LinkDeviceRequest { code }` | 200 `TokenResponse` (tokens, `patientId`, `alias`) | 404 `INVALID_CODE`, 410 `EXPIRED_CODE`, 429 `RATE_LIMITED` |
| `POST /patient/token/refresh` (no auth) | `TokenRefreshRequest { refreshToken }` | 200 `TokenResponse` | 401 `INVALID_REFRESH` |
| `GET /patient/config` | — | 200 `GeneralConfig` | 401 |
| `GET /patient/config/notes` | — | 200 `[NoteSection]` | 401 |
| `GET /patient/config/emotions` | — | 200 `[PatientEmotion]` | 401 |
| `GET /patient/sessions/upcoming?limit=` | — | 200 `[UpcomingSession]` | 401 |
| `GET /helplines` (no auth) | — | 200 `[Helpline]` | — |
| `GET /patient/events` | — | 200 `text/event-stream` of `PatientEventPayload` | 401 |
| `GET /patient/tasks` | — | 200 `TaskListResponse { tasks: [TaskDefinition] }` | 401 |
| `POST /patient/tasks/{taskId}/completions` | `TaskCompletion { id, completionDate, note? }` | 201 (body ignored by the client) | 404 `NOT_FOUND` |
| `PUT /patient/moment-stats/{weekStart}` | `{ "buckets": [ { "date", "partOfDay", "source", "count" } ] }` | 204 | 422 `INVALID_INPUT` |
| `DELETE /patient` | — | 204 | — |

The client assembles `PatientConfig` (`:core:model`) from the five GETs in one refresh; any failing part leaves the
cache untouched. Mapping (`:core:data` `NetworkMappers.kt`):

- `GeneralConfig` widget flags (`widgetMoments`, `widgetWellbeingRating`, `widgetTasks`, `widgetNotes`; missing =
  off) → widgets; `therapyStatus` ENDED → ENDED, PENDING and unknown → ACTIVE; missing `learningPeriodDays`,
  `dailyPromptLimit`, quiet hours → SPEC P19 / §10.3 defaults.
- Sessions: CANCELLED dropped; the endpoint lists upcoming ones only, so sessions that already started stay in the
  cache (up to 366 days) for the session preview and the calendar.
- Note sections, helplines, emotions: `sortOrder`, else list order. Emotions with an unknown valence are dropped.
- `partOfDay` on the wire is MORNING / AFTERNOON / EVENING / NIGHT; the domain's MIDDAY is sent as AFTERNOON
  (counts on the same key are summed).
- The backend has no shared-note endpoint: P25 offers no "Pokaż w widoku sesji" until it returns (B-014).
- Live updates (D-099): while the app is visible (`MainActivity` STARTED) and the phone is linked, `LiveUpdates` reads
  `GET /patient/events` (Server-Sent Events, ping every 25 s, read timeout 60 s). `CONNECTED` → refetch config and
  tasks (at most once a minute: changes made while the app was away are not replayed); `CONFIG_UPDATED` and
  `SESSIONS_UPDATED` → config; `TASKS_UPDATED` → tasks; `PATIENT_DELETED` → session ends as "account deleted"
  (P03 with its own banner, local data kept). Reconnects with backoff 1 s → 1 min; stops on `404` (server without
  the stream, mock flavor) or when the session ends. Any call answered `401 PATIENT_DELETED` ends the session the
  same way, without a token refresh.

All optional fields are explicitly `nullable: true`. Enums are strings; the client tolerates unknown values:
generate with `enumUnknownDefaultCase = true` and decode with `Json { ignoreUnknownKeys = true;
coerceInputValues = true; explicitNulls = false }` in production.

---

## 9. Fixtures and mock scenarios

### 9.1 MockInterceptor

- Lives in `:app/src/mock/` (flavor source set; fixtures in `:app/src/mock/assets/api/`). Maps `METHOD path` →
  `assets/api/<scenario>/<file>.json`, falling back to `assets/api/default/`. Scenario/latency/error settings live in
  `MockSettings` (in-memory + `SharedPreferences` owned by the mock code). The debug menu reaches them through the
  `DebugControls` interface (`main`), implemented in `src/mock`, no-op in `src/remote`.
- Fixtures contain date placeholders resolved at request time with the injected `Clock` (zone Europe/Warsaw):
  `{{today}}`, `{{today-1}}`…`{{today-30}}`, `{{nextThursday}}` (date), `{{nextSessionAt}}` (next Thursday 17:00
  with offset, or today 17:00 if today is Thursday before 17:00), `{{prevSessionAt}}`, `{{weekStart}}`.
- Debug menu (debug builds only, reachable by long-press on the top bar title of P10 or app shortcut):
  scenario, latency (0 / 300 / 1500 ms), force error (none / 500 / offline), clock override (date & time),
  "Symuluj moment", sensor scenario, "Wyczyść dane".
- Scenarios: `default`, `single-widget` (only WELLBEING_RATING), `session-day` (next session today 17:00),
  `therapy-ended`, `empty-tasks`, `server-error` (all 500), `expired-code`.
- A test in `:app/src/testMock` decodes every fixture with the generated DTOs using a strict `Json`
  (`ignoreUnknownKeys = false`) after placeholder resolution — fixtures must always match the contract.

### 9.2 Persona and data

- Patient alias `P-27`, therapist `Marta Wiśniewska`, sessions every Thursday 17:00, 50 min.
- Valid link code `K7M4QX` (displayed `K7M-4QX`); `EXP123` → 410; anything else → 404.
- Tasks: "Oddech 4-7-8" RECURRING all days, reminder 21:00, description "Wieczorem, przed snem, 3 rundy.";
  "Zapisz jedną sytuację, w której udało się powiedzieć „nie”" ONCE due `{{nextThursday}}`;
  "Spacer bez telefonu" RECURRING MON/WED/FRI, no reminder.
- Note sections: `week` "Co się wydarzyło w tym tygodniu", `feelings` "Jakie uczucia były obecne",
  `talk` "O czym chcę porozmawiać", custom `breathing` "Jak poszło ćwiczenie oddechu" (custom = true).
- Widgets (default): MOMENTS, WELLBEING_RATING, HOMEWORK, NOTES enabled; INSIGHT disabled; one unknown type
  `"MEDITATION_V2"` enabled (must be ignored by the client — this is a test).
- Debug seed for local data (debug menu "Wypełnij przykładowymi danymi"): moments Tue 09:12 (watch, described
  "Telefon od szefa", niepokój + złość, take to session), Tue 14:32 (manual, "Spotkanie z mamą"), Wed 08:47
  (watch, to describe); ratings for the last 6 days with faces 3,2,0(none),4,4,5.

### 9.3 Feelings (10 pleasant + 10 difficult, D-095)

Two sections, each two rows of five; plain selection (no intensity), at least one. Nouns (gender-neutral), inspired by
PANAS with low-arousal states added; not a scored scale.

- **Przyjemne:** radość, spokój, ulga, wdzięczność, ciekawość / energia, pewność siebie, duma, bliskość, nadzieja
- **Trudne:** niepokój, lęk, złość, frustracja, przytłoczenie / smutek, samotność, wstyd, poczucie winy, zmęczenie

Retired: obojętność (stored values are still shown). Pleasant chips have a light green tint, difficult chips a light
sand tint (never red, CLAUDE.md "stress is information").

Keep the list in one place (`:core:model` `Feelings.kt`) — it will change after therapist review.

### 9.4 Helplines (bundled fallback, same as default fixture)

| Order | Name | Number | Availability | Chat |
| --- | --- | --- | --- | --- |
| 1 (emphasized) | Numer alarmowy | 112 | Gdy zagrożone jest zdrowie lub życie | — |
| 2 | Kryzysowy Telefon Zaufania dla dorosłych | 116 123 | Bezpłatny i anonimowy (no hours — unverified) | 116sos.pl |
| 3 | Centrum Wsparcia dla Osób Dorosłych w Kryzysie Psychicznym | 800 70 22 22 | Całodobowo | centrumwsparcia.pl |
| 4 | Telefon Zaufania dla Dzieci i Młodzieży | 116 111 | Całodobowo | 116111.pl |

Call button uses `ACTION_DIAL` (no CALL_PHONE permission). Chat opens the URL in the browser.

---

## 10. Sensing

### 10.1 Watch → phone messages (`:core:model`, JSON via Wearable Data Layer `MessageClient`)

- Path `/thelpy/sensor-batch`: `SensorBatch { batchId: UUID, deviceId: String, sentAt: Instant,
  ibi: List<IbiSample(ts: Instant, ms: Int, status: Int)>, eda: List<EdaSample(ts, value: Float)>,
  motion: List<MotionSample(ts, variance: Float)> }` — about one batch per 60 s.
- Path `/thelpy/moment-mark`: `MomentMarkEvent { id: UUID, ts: Instant }` (watch tile "Oznacz moment").
- Path `/thelpy/ack` (phone → watch): `{ batchId }` after persisting.
- Ingestion is idempotent by `batchId` (`sensor_batch_receipt`).
- **Data Layer requirements:** messages are delivered only between apps with the **same `applicationId` and the same
  signing certificate**. So only the `remote` flavor (`pl.thelpy.app`) can talk to the watch; `mock` (`.mock`) never
  receives watch data and uses the simulator. The team's `:wear` debug builds must be signed with the same debug
  keystore as the phone app (shared keystore outside the repo, see BLOCKERS B-002).
- The listener service is declared `exported="true"` with intent filter action
  `com.google.android.gms.wearable.MESSAGE_RECEIVED`, `<data android:scheme="wear" android:host="*"
  android:pathPrefix="/thelpy" />`.

### 10.2 `SensorDataSource`

```kotlin
interface SensorDataSource {
    val batches: Flow<SensorBatch>
    val marks: Flow<MomentMarkEvent>
    val connection: StateFlow<WatchConnection>   // DISCONNECTED, CONNECTED(modelName)
}
```

- `SimulatedSensorSource` (mock flavor + debug): emits IBI around 800 ms with noise, motion periods, and
  stress episodes (IBI −15–25%, low RMSSD) per scenario: `calm-day`, `three-moments`, `bus-run` (motion,
  no moment expected). Accelerated time option for tests.
- `WearSensorSource` (bound in `:app/src/remote`): `WearableListenerService` subclass in `:core:sensors`, parses
  JSON, hands the batch to `SensorBatchSink` and sends the ack only if `ingest` returned true. `SensorBatchSink`
  is declared in `:core:sensors` and implemented by `SensorRepository` in `:core:data` (no dependency cycle).
  Unit-test parsing and idempotency; the service itself is compile-checked only (no device available).

```kotlin
interface SensorBatchSink {            // :core:sensors
    suspend fun ingest(batch: SensorBatch): Boolean   // true = stored (or already stored)
    suspend fun mark(event: MomentMarkEvent)
}
```

- Features read watch connection state through a `:core:data` repository (`WatchRepository.connection`), never
  from `SensorDataSource` directly.

### 10.3 Pipeline (`:core:sensing`, pure Kotlin, deterministic)

1. **IBI cleaning:** drop `ms` outside 300–2000; drop a value differing > 20% from the previous accepted value.
2. **Windows:** 60 s, step 30 s → `rmssd`, `meanHr`, `motion` (max variance), `edaLevel` (median, nullable).
   `valid = acceptedRatio ≥ 0.5 && motion ≤ motionThreshold` (0.5 and the motion rule per D-093/D-094; was 0.7).
3. **Baseline:** from valid windows of the first `learningPeriodDays` (7), median and MAD of `rmssd` and
   `meanHr`; afterwards rolling 14 days, recomputed nightly.
4. **Detection (`StressDetector`):** candidate when ≥ 2 consecutive valid windows have
   `rmssd < median − k·MAD` AND `meanHr > median + m·MAD` (defaults k = 1.5, m = 1.5); EDA rise may raise
   confidence but is not required.
5. **Rate limiting (in `:core:data`, not in the detector):** 30 min cooldown after a moment; daily prompt
   limit; quiet hours (moment saved silently); "only record" mode (always silent); learning period
   (no automatic moments).

```kotlin
interface StressDetector {
    val version: String
    fun computeBaseline(history: List<SensorWindow>): Baseline?
    fun detect(windows: List<SensorWindow>, baseline: Baseline): List<MomentCandidate>
}
```

`NaiveStressDetector` (agent) implements the rule above. The team may replace it with their
implementation; golden tests in `:core:sensing/src/test/resources/golden/<name>.csv` (+ `<name>.expected.json`)
must pass for any implementation. Agent creates the golden-test runner and 2 synthetic vectors.

### 10.4 On-watch arousal model (D-104)

With the real watch, automatic moments come from the team's arousal model, not from §10.3's detector:

1. **Watch (`:wear`, every build):** `ArousalRunner` scores the raw readings every 30 s with the bundled
   `assets/arousal/app_field.json` (logistic regression, person baseline) and sends verdicts
   (`t`, probability, fired, worn, on-wrist, motion) on `/thelpy/arousal/verdicts`; the phone acks the handled times on `/thelpy/ack/arousal-verdicts`.
   Nothing else is analysed on the watch; the watch shows no stress information.
2. **Phone (`:app` `ModelVerdictIngest`, every build):** stores the verdicts (sensor-data consent; local only, 30 days),
   acks them, then runs the model's filters (activity mute 10 min, persistence 3 of 4, rising edge, cooldown 30 min)
   over the last 24 h of on-wrist verdicts. The newest kept alert within 5 min of now becomes a WATCH moment through
   `ModelMoments` (`detectorVersion = model:<id>@<version>`) with step 5's rules, except the learning period: the
   model brings its own baseline.
3. The §10.3 detector stays for the simulated watch (mock flavor): `:app` binds `MomentDetector.MODEL` only in
   `src/realWatch`.

---

## 11. Background work and notifications

| Work | Mechanism | Trigger |
| --- | --- | --- |
| `ConfigRefreshWorker` | periodic 6 h + on app start (expedited one-off) | network required |
| `SyncWorker` | unique one-off, network required, exponential backoff | after any outbox write; also on app start |
| `DetectionWorker` | unique one-off (APPEND_OR_REPLACE) | after a sensor batch is stored |
| `BaselineWorker`, `RetentionWorker` | periodic 24 h, device idle preferred | — |
| Reminders | AlarmManager inexact window or WorkManager delay (no exact alarms) | daily rating (default 20:00, user-changeable/off); task reminders |

Notification channels: `reminders` ("Przypomnienia", default importance), `moments` ("Momenty", low,
no sound). All notifications: `VISIBILITY_PRIVATE` with a `publicVersion` without content ("Thelpy ·
Masz chwilę?"). Actions: moment → "Opisz teraz" (deep link P16) / "Później"; task → "Zrobione".
`POST_NOTIFICATIONS` is requested on P07 with explanation only.

---

## 12. Security

- SQLCipher-encrypted Room in MVP (T-070). Key: 32 random bytes, encrypted with an AES-GCM key in Android
  Keystore, stored in DataStore. Tests keep using in-memory unencrypted DB through `DatabaseFactory`.
- DataStore values for tokens encrypted with a Keystore key behind a `CryptoProvider` interface (fake in tests).
- App lock: `BiometricPrompt` with `BIOMETRIC_WEAK or DEVICE_CREDENTIAL`, default on, re-lock after 5 min in background.
  Requires `MainActivity : FragmentActivity`. Do not call `setNegativeButtonText` when `DEVICE_CREDENTIAL` is allowed.
- `FLAG_SECURE` on P16–P18, P24–P27, P11–P14.
- Release: R8, no Timber tree, no OkHttp logging, no `Log.*` calls (detekt rule). API traffic is logged in remoteDebug
  only (`ApiLoggingInterceptor`, Logcat tag `ThelpyApi`, through Timber; tokens, link code and `Authorization` masked,
  D-098); mock and release do not contain it.
- No exported components of our own except `MainActivity` (launcher + deep links) and the Wear listener service
  as required by the Data Layer. Library components in the merged manifest protected by `BIND_JOB_SERVICE` or
  `android.permission.DUMP` (WorkManager `SystemJobService`, `DiagnosticsReceiver`, `ProfileInstallReceiver`) are
  allowed. Our `BOOT_COMPLETED` receiver is `exported="false"` (system broadcasts still reach it). The manifest test
  reads the merged manifest of `remoteRelease`.

---

## 13. Out of scope for the agent

Wear OS app (`:wear`), the real stress-detection algorithm (team), backend and web app, kopia zapasowa
(backup/restore), Wgląd/Ćwiczenia/Kwestionariusze widgets (B7), voice notes, any AI.
