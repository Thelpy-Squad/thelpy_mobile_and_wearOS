# Implementation plan — Thelpy Android (PoC → MVP)

Milestones: **M0** bootstrap · **M1** design system · **M2** data & network · **M3** PoC screens (gate: PoC,
target 2026-10-31) · **M4** remote & homework · **M5** notes & session day · **M6** sensing & moments ·
**M7** security & settings (gate: feature freeze, target 2026-11-21) · **M8** hardening (gate: MVP, 2026-12-07).

Task format: dependencies, modules, scope, acceptance criteria (tick `[x]` when done), how to verify.
Every task also implicitly requires: `./scripts/verify.sh` green, CLAUDE.md rules respected, PROGRESS.md updated.
Tasks are sized for one iteration. If a task turns out larger, split it (`T-xxxa`, `T-xxxb`) in this file and in
PROGRESS.md first (LOOP.md §3). "Depends" lists tasks that must be `done` or `skipped`; a `done` task with a
`needs-human` note counts as done. Execution order = first eligible task in file order, so tasks from later
milestones (e.g. T-060/T-061) are picked up automatically when an earlier task depends on them.

---

## M0 — Bootstrap

### T-001 Gradle project skeleton
- Depends: —
- Scope: the Gradle wrapper and a placeholder `settings.gradle.kts` already exist (created by the harness; wrapper
  files are protected — if a newer Gradle is required, run `./gradlew wrapper --gradle-version <v>` and note it; if
  that is refused, log a `human` blocker and continue on the current wrapper). Replace `settings.gradle.kts`
  (pluginManagement incl. `build-logic`, repositories), root `build.gradle.kts`, `gradle/libs.versions.toml` with all
  libraries from SPEC §2.3, `.editorconfig`, `gradle.properties` (config cache on, build cache on
  `org.gradle.caching=true`, parallel, `android.useAndroidX=true`, `kotlin.code.style=official`). Extend the existing
  `.gitignore` only. Pick AGP and plugin versions per SPEC §2.2 (compatibility across Hilt, KSP, Room, Roborazzi,
  Kover, detekt, openapi-generator).
- Acceptance:
  - [x] `./gradlew help` succeeds.
  - [x] Versions recorded in DECISIONS.md (D-0xx "Toolchain versions") with the date and the compatibility reasoning.

### T-002 Convention plugins
- Depends: T-001
- Modules: `build-logic/convention`
- Scope: plugins listed in SPEC §2.2; shared Android config (compileSdk/targetSdk = latest stable platform installed,
  minSdk 30, JDK 21 toolchain, Kotlin target 17), Compose compiler plugin, KSP, Hilt, Room schema dir, test options
  (Robolectric `isIncludeAndroidResources = true`), Roborazzi plugin in `thelpy.android.test` with
  `roborazzi { outputDir.set(file("src/test/screenshots")) }`, `debugImplementation(compose-ui-test-manifest)` in
  every Compose module (otherwise `createComposeRule()` cannot start `ComponentActivity`). Flavors only in the
  application plugin.
- Acceptance:
  - [x] `build-logic` compiles (`./gradlew :build-logic:convention:compileKotlin` or equivalent).
  - [x] Feature plugin adds `:core:data`, `:core:designsystem`, `:core:model`, `:core:common`, Hilt, Navigation, Lifecycle by default.

### T-003 Module skeleton
- Depends: T-002
- Scope: create every module in SPEC §2.1 incl. `:core:testing-jvm` (except `:wear`, reserved as a commented include
  with a note) with package dirs, minimal `AndroidManifest.xml` where needed, one placeholder class each, and wire
  dependencies per CLAUDE.md.
- Acceptance:
  - [x] `./gradlew assemble` builds all modules; every convention plugin is applied by at least one module.
  - [x] `docs/agent/MODULES.md` lists modules and allowed dependencies (generated or hand-written).

### T-004 Flavors, BuildConfig, manifest baseline
- Depends: T-003
- Scope: flavor dimension `backend` (`mock`, `remote`) in `:app` only, `BuildConfig.BASE_URL` from `thelpy.baseUrl`
  property with defaults per SPEC §2.2 (release value validated lazily in a task wired into `preRemoteReleaseBuild`,
  never at configuration time), app label per flavor, `allowBackup=false`, `dataExtractionRules`, release network
  security config (HTTPS only) and debug override for `10.0.2.2`/`localhost`, R8 enabled for release with keep rules
  placeholder, `ThelpyApplication` with `@HiltAndroidApp`, `MainActivity : FragmentActivity` (needed by
  BiometricPrompt; edge-to-edge, single Compose root).
- Acceptance:
  - [x] `assembleMockDebug`, `assembleRemoteDebug`, `assembleRemoteRelease` (with `-Pthelpy.baseUrl=https://example.invalid/`) succeed.
  - [x] A unit test asserts `BuildConfig.BASE_URL` differs per flavor.
  - [x] `assembleMockDebug` succeeds **without** `thelpy.baseUrl` set.

### T-005 Static analysis
- Depends: T-003
- Scope: Spotless + ktlint (Kotlin + Gradle KTS), detekt with Compose rules (`io.nlopez.compose.rules:detekt`).
  `ForbiddenImport` for `android.util.Log` and `kotlinx.coroutines.GlobalScope`; `ForbiddenMethodCall` for the
  no-argument `java.time.Instant.now()` and `java.time.LocalDate.now()` — this rule needs type resolution, so the
  gate runs the type-resolved detekt tasks (e.g. `detektMain` for JVM modules, `detektDebug`/`detektMockDebug` for
  Android; use the names the resolved detekt version provides). Generated sources excluded.
  Android Lint config with `warningsAsErrors` for Security + Accessibility categories and baseline disabled, Kover for
  `:core:data`, `:core:sensing`, feature ViewModels.
- Acceptance:
  - [x] `spotlessCheck`, the type-resolved detekt tasks and `lintMockDebug` pass on the skeleton; appended to
        `scripts/verify-tasks.txt`.
  - [x] Detekt fails on a deliberate `Log.d` and on a deliberate `Instant.now()` (verify locally, then remove the samples).

### T-006 Module boundary check
- Depends: T-003
- Scope: Gradle task `checkModuleBoundaries` (root or convention plugin) that inspects **production** project
  dependencies (`api`, `implementation`, `compileOnly`, `runtimeOnly` and their variant/flavor forms — not test
  configurations) of every module against the full graph in CLAUDE.md, and fails on any edge not listed (in particular:
  a feature depending on another feature or on a core module other than data/designsystem/model/common, or a JVM
  module depending on an Android module). Hook it into `check`; append it to `scripts/verify-tasks.txt`.
- Acceptance:
  - [x] Task passes on the current graph.
  - [x] Unit test (Gradle TestKit or a plain function test of the rule engine) proves a violation is reported.

### T-007 verify.sh and CI
- Depends: T-005, T-006
- Scope: `scripts/verify.sh` is protected and already final. Fill `scripts/verify-tasks.txt` and
  `scripts/verify-tasks-fast.txt` with the real task names of the target lists in their comments (check
  `./gradlew tasks --all`), removing the bootstrap `help`. GitHub Actions workflow `.github/workflows/android.yml`:
  ubuntu, JDK 21, Android SDK, Gradle cache, run `./scripts/verify.sh`, upload `mockDebug` APK and Roborazzi diffs on failure.
- Acceptance:
  - [x] `./scripts/verify.sh` exits 0 locally and runs every target-list category that exists so far; `--fast` exits 0.
  - [x] Workflow file passes `actionlint` if available (otherwise reviewed manually; note in PROGRESS).

### T-008 Testing infrastructure
- Depends: T-003
- Modules: `:core:testing-jvm`, `:core:testing`
- Scope: `:core:testing-jvm`: `TestClock` (mutable `Clock`, zone Europe/Warsaw), synthetic signal builders.
  `:core:testing`: `MainDispatcherRule`, Turbine, Robolectric config (`robolectric.properties`: sdk = highest supported,
  `graphicsMode=NATIVE` — required by Roborazzi), Roborazzi helpers `captureLight/Dark/Font2x` for composables at
  412×915 dp, base fakes package, `HiltTestApplication` setup for app-level Robolectric tests. Rule for later tasks:
  whenever a module binds something that cannot run on the JVM (Keystore `CryptoProvider` T-024, `DatabaseFactory`
  T-025/T-070, WorkManager T-027), that task adds a `@TestInstallIn` replacement in `:core:testing`.
- Acceptance:
  - [x] Sample ViewModel test and sample Roborazzi test (library and `:app`) pass; baselines land in `src/test/screenshots/`.
  - [x] `recordRoborazziDebug`, `verifyRoborazziDebug`, `recordRoborazziMockDebug`, `verifyRoborazziMockDebug` exist and
        are appended to the gate where applicable.

### T-009 App shell
- Depends: T-004, T-008
- Scope: `ThelpyApp` composable with placeholder `ThelpyNavHost`, Hilt entry points, splash via `core-splashscreen`
  (background token color), Timber planted only in debug.
- Acceptance:
  - [x] App launches in a Robolectric smoke test (`@HiltAndroidTest`, `@Config(application = HiltTestApplication::class)`,
        activity scenario) without crash.

### T-010 Contract v0
- Depends: T-001
- Scope: if `contracts/openapi.yaml` does not exist, write it from SPEC §8 (OpenAPI 3.0.3, all schemas, error
  responses, examples using persona P-27). Add `contracts/README.md`: owner = shared, changes via PR reviewed by
  mobile + backend. Validate with the openapi-generator `validate` task.
- Acceptance:
  - [x] Validation passes.
  - [x] B-001 in BLOCKERS.md (already exists) updated with the contract path and date (do not add a duplicate).

---

## M1 — Design system

### T-011 Colors and typography
- Depends: T-003, T-008
- Scope: SPEC §3.1–3.2. `ThelpyColors` (all tokens, light/dark), Material `ColorScheme` mapping, Figtree fonts
  (download per SPEC §3, include OFL.txt), `ThelpyTypography`, `LocalThelpyColors`.
- Acceptance:
  - [x] Unit test checks WCAG contrast ≥ 4.5 for textPrimary/textSecondary on background/surface/surfaceMuted and
        onPrimary on primary, onPrimaryContainer on primaryContainer, in both themes; ≥ 3.0 for outlineStrong and accent
        on background/surface.
  - [x] Preview screenshot "Tokens" sheet (light/dark) recorded.

### T-012 Theme, shapes, spacing
- Depends: T-011
- Scope: `ThelpyTheme(darkTheme = isSystemInDarkTheme())`, `ThelpySpacing`, `ThelpyShapes`, `ThelpySizes`, reduced-motion
  helper `rememberReducedMotion()`.
- Acceptance:
  - [x] All tokens accessible via `ThelpyTheme.colors/spacing/shapes/typography`.

### T-013 Components A — actions and navigation
- Depends: T-012, T-008
- Scope: C01 `ThelpyButton`, C04 `HelpButton`, C14 `TakeToSessionButton`, C02 `ThelpyTopBar`, C03 `ThelpyBottomBar`,
  C24 `StepDots`. Icons per SPEC §3.3.
- Acceptance:
  - [x] Every variant/state from SPEC §4 has a Roborazzi screenshot (light, dark, fontScale 2).
  - [x] Semantics: buttons have roles; icon-only buttons have content descriptions; min touch 48 dp asserted in a Compose test.

### T-014 Components B — input
- Depends: T-012, T-008
- Scope: C06 `EmotionChip`, C07 `EmotionGroup` (rows + wrap), C08 `FaceScale`, C20 `CodeInput`, C19 `ToggleRow`, C13 `NoteSection`.
- Acceptance:
  - [x] Screenshots per state; Compose tests: toggling chips updates count; FaceScale exposes radio semantics with labels 1–5;
        CodeInput uppercases and limits to 6 alnum chars.

### T-015 Components C — content
- Depends: T-012, T-008
- Scope: C05 `WidgetCard`, C15 `SessionCard`, C10 `MomentCard`, C12 `TaskItem`, C18 `HelplineRow`, C21 `EmptyState`
  (leaf vector), C22 `ThelpyBanner`, C23 `ThelpySnackbarHost`, C17 `ThelpyBottomSheet`.
- Acceptance:
  - [x] Screenshots per state; no `error` color used anywhere in these components (detekt/lint custom check or test).

### T-016 Components D — data viz
- Depends: T-012, T-008
- Scope: C11 `TensionChart` (Canvas), C09 `MoodHistory` (week, month).
- Acceptance:
  - [x] Screenshots with sample series; accessibility: chart has a content description summarising the data in words.

### T-017 Design system catalog
- Depends: T-013, T-014, T-015, T-016
- Scope: debug-only catalog screen in `:app` (debug source set) listing all components; screenshot test of the catalog in
  light/dark.
- Acceptance:
  - [x] Catalog reachable from debug menu placeholder; screenshots recorded.

---

## M2 — Data and network

### T-020 Domain models
- Depends: T-003
- Modules: `:core:model`
- Scope: SPEC §7.2, §10.1 models incl. `PartOfDay` (lives in `:core:model`); `Feelings.kt` (SPEC §9.3);
  `WidgetType.fromWire(String)` mapping unknown → UNKNOWN.
- Acceptance:
  - [x] Unit tests for wire mapping and `PartOfDay.of(LocalTime)` boundaries.

### T-021 Common utilities
- Depends: T-020, T-008
- Modules: `:core:common`
- Scope: dispatcher qualifiers, `AppError` hierarchy (`Network`, `Unauthorized`, `InvalidCode`, `ExpiredCode`,
  `NotSessionDay`, `Server`, `Unknown`), `SessionCalendar` (next session, is session day, cycle boundaries, Europe/Warsaw,
  DST-safe), `weekStart(date)` (Monday).
- Acceptance:
  - [x] Tests (using `TestClock` from `:core:testing-jvm`) incl. DST transitions (last Sunday of March/October) and a
        session at 17:00 vs "now" at 16:59/17:01.

### T-022 Network layer and code generation
- Depends: T-010, T-021
- Modules: `:core:network`
- Scope: openapi-generator: `generatorName = "kotlin"`, `library = "jvm-retrofit2"`, `configOptions` =
  `serializationLibrary=kotlinx_serialization`, `useCoroutines=true`, `enumUnknownDefaultCase=true`,
  `dateLibrary=java8`; output in `build/generated`, registered as a generated source dir of the variant
  (`androidComponents.onVariants { it.sources.java?.addGeneratedSourceDirectory(...) }` or srcDir + task dependency),
  excluded from Spotless/detekt; `.openapi-generator-ignore` excludes the generated `ApiClient`/infrastructure that
  pulls logging-interceptor or other converters — build Retrofit by hand. Retrofit + OkHttp + Json
  (`explicitNulls = false`, `ignoreUnknownKeys = true`, `coerceInputValues = true` in production); `AuthInterceptor`, `TokenAuthenticator` (single-flight refresh, on failure emits session-expired event);
  error mapping Problem → `AppError`. Fallback: if generation is unworkable after one attempt, hand-write DTOs, add a
  decision, and add a contract-conformance test.
- Acceptance:
  - [x] MockWebServer tests: auth header added; 401 triggers one refresh then retries; refresh failure → session expired.
  - [x] Problem JSON maps to the right `AppError`.

### T-023 MockInterceptor and fixtures
- Depends: T-022, T-004
- Scope: SPEC §9.1–9.2 — interceptor in `:app/src/mock`, fixtures in `:app/src/mock/assets/api/` for every endpoint and
  scenario, placeholder resolver using the injected Clock, scenario/latency/error settings in `MockSettings` (mock code
  only), `DebugControls` interface in `:app/src/main` with the mock implementation and a no-op in `src/remote`.
  Remote flavor binds the real client.
- Acceptance:
  - [x] Strict-decode test (in `:app/src/testMock`) for every fixture in every scenario passes.
  - [x] Link: `K7M4QX` → 200, `EXP123` → 410, other → 404.
  - [x] Unknown widget `MEDITATION_V2` present in default config fixture.

### T-024 DataStore and crypto
- Depends: T-021
- Modules: `:core:datastore`
- Scope: `SessionStore` (patientId, alias, tokens), `SettingsStore` (rating reminder time/on-off, moment prompt limit,
  quiet hours, only-record mode, consents, app-lock on, onboarding completed, learning start date), `CryptoProvider`
  interface with Keystore AES-GCM implementation and a fake for tests.
- Acceptance:
  - [x] Tests with the fake crypto: round trip, clear-all.
  - [x] `@TestInstallIn` module in `:core:testing` replaces the Keystore `CryptoProvider` with the fake.

### T-025 Room database
- Depends: T-020, T-008
- Modules: `:core:database`
- Scope: SPEC §7.3 entities, DAOs with `Flow` queries, type converters, `DatabaseFactory` (unencrypted for now; interface
  ready for SQLCipher), exported schema v1.
- Acceptance:
  - [x] DAO tests (in-memory, Robolectric) for each entity; outbox queries return PENDING rows; retention delete by timestamp.
  - [x] `@TestInstallIn` module in `:core:testing` provides an in-memory `DatabaseFactory`.

### T-026 Repositories
- Depends: T-022, T-023, T-024, T-025
- Modules: `:core:data`
- Scope: `SessionRepository` (link, logout/expire, state flow), `ConfigRepository` (offline-first, version check,
  widget set flow, unknown ignored), `RatingRepository` (local), `TaskRepository` (refresh + local completions + outbox),
  `NotesRepository` (local + share), `MomentRepository` (local moments + buckets), `SensorRepository` (implements
  `SensorBatchSink` from `:core:sensors`: ingest batches idempotently, windows), `WatchRepository` (connection state for
  features), `HelplineRepository` (config or bundled fallback). Fakes for each in `:core:testing`.
- Acceptance:
  - [x] Tests per repository; a test asserts `RatingRepository`, `NotesRepository` (except share), `MomentRepository`
        (except buckets) and `SensorRepository` have **no** dependency on network types (reflection/constructor test).

### T-027 Workers
- Depends: T-026
- Scope: `ConfigRefreshWorker`, `SyncWorker` (task completions, moment buckets), `RetentionWorker`; scheduling helper
  `WorkScheduler`. Hilt workers: `ThelpyApplication : Configuration.Provider` with injected `HiltWorkerFactory`; remove
  the default `androidx.work.WorkManagerInitializer` from `InitializationProvider` (`tools:node="remove"`);
  `ksp(androidx.hilt.compiler)`. Tests use `TestListenableWorkerBuilder` with a custom factory; add a `@TestInstallIn`
  WorkManager replacement (test `WorkManagerTestInitHelper`) for app-level Robolectric tests.
- Acceptance:
  - [x] `work-testing` tests: sync marks rows SYNCED on 2xx, keeps PENDING on failure and retries; retention deletes >7 days.

### T-028 Debug menu
- Depends: T-023, T-026
- Scope: debug source set in `:app`, talking to flavor code only through `DebugControls` (so `remoteDebug` compiles):
  scenario, latency, error injection (no-op in remote), clock override (`DebugClock` bound in debug),
  sensor scenario, "Symuluj moment", "Wypełnij przykładowymi danymi" (SPEC §9.2 seed), "Wyczyść dane", link to catalog (T-017).
- Acceptance:
  - [x] Not present in release (test that release source set has no debug menu class); `assembleRemoteDebug` compiles.

---

## M3 — PoC screens

### T-030 Navigation
- Depends: T-013, T-026, T-009
- Scope: type-safe routes for SPEC §5.1; `ThelpyNavHost`; root decision via `SessionRepository`; bottom bar items from
  `ConfigRepository`; Help & Profile reachable from every top bar; deep links scheme `thelpy://`; feature modules expose
  `xxxGraph()`; placeholder screens where features are not yet built.
- Acceptance:
  - [x] Compose/Robolectric tests: no session → onboarding; session → Dziś; config without HOMEWORK hides Terapia; unknown
        widget ignored; `thelpy://help` opens P28.

### T-031 Onboarding P01–P05
- Depends: T-030, T-014, T-015
- Scope: SPEC §5.2 P01–P05 (QR button navigates to P04 placeholder until T-080); errors per §6.
- Acceptance:
  - [x] Screenshots for all listed states; ViewModel tests for link success/invalid/expired/network error.
  - [x] UI test: enter `K7M4QX` → P05 shows "Marta Wiśniewska" and 4 widgets (unknown not shown).

### T-032 Today P10 and P20
- Depends: T-030, T-015
- Scope: greeting by time of day, SessionCard, widget cards for enabled widgets with live data (rating today, moments to
  describe count, today's tasks progress, notes snippet), "Oznacz moment" creates a MANUAL moment and shows P20 snackbar.
- Acceptance:
  - [x] Screenshots: no rating, rated, learning, single-widget, therapy ended, dark, fontScale 2.
  - [x] ViewModel tests for card derivation per widget set.

### T-033 Rating flow P11–P13
- Depends: T-030, T-014, T-016
- Scope: feelings step (rows layout default; wrap behind a const flag for comparison), face step, save (one rating per
  day, editable until midnight), saved screen with week history.
- Acceptance:
  - [x] UI test: select 3 feelings → face 4 → saved; restart ViewModel → today's rating present.
  - [x] Screenshots per state, incl. wrap variant.

### T-034 Help P28
- Depends: T-030, T-015
- Scope: helplines from `HelplineRepository` (config or bundled fallback), `ACTION_DIAL`, chat links, offline.
- Acceptance:
  - [x] Test: with network error and empty cache, the bundled list (SPEC §9.4) is shown in order with 112 first.

### T-035a Moments PoC — simulated pipeline
- Depends: T-026, T-061
- Scope: `SimulatedSensorSource` (scenarios, accelerated time), bound in `:app/src/mock`; wiring simulator →
  `SensorBatchSink` → windows (T-060) → `NaiveStressDetector` (T-061) → moment (no notifications yet, no rate
  limiting beyond what T-061 provides). Tests seed a fixed `Baseline` instead of simulating 7 learning days.
- Acceptance:
  - [x] With a seeded baseline, scenario `three-moments` at accelerated time creates exactly 3 moments; `bus-run` creates 0.

### T-035b Moments PoC — screens P16 and P17
- Depends: T-035a, T-016, T-030
- Scope: describe sheet P16; moments list P17 (list/empty/learning) as a **temporary standalone route** (reachable from
  the Dziś moments card) until T-050 moves it into the Notes tab.
- Acceptance:
  - [x] Screenshots P16 (empty/filled), P17 (list/empty/learning).

### T-036 PoC UI flows
- Depends: T-031, T-032, T-033, T-034, T-035b
- Scope: Robolectric Compose tests: (1) link → Dziś; (2) rating flow; (3) mark moment → describe → listed as described.
- Acceptance:
  - [x] All 3 flows pass in `testMockDebugUnitTest`.

### M3-GATE PoC report
- Depends: T-036, T-017, T-007, T-028
- Scope: check the PoC definition of done below; write `docs/agent/reports/POC_REPORT.md` (what works, screenshots list,
  known gaps, decisions); status `MILESTONE M-3`.
- PoC definition of done:
  - [x] All modules exist and build locally with `./scripts/verify.sh`; CI workflow defined (first CI run is
        `needs-human`: the agent never pushes); boundary check enforced.
  - [x] ThelpyTheme light/dark; ≥ 8 components with screenshots.
  - [x] Link with `K7M4QX` (mock), errors handled, tokens stored.
  - [x] Bottom bar and Dziś driven by config; `single-widget` scenario hides tabs.
  - [x] Rating persists across restarts.
  - [x] Help screen works offline.
  - [x] ViewModel tests for onboarding, Dziś, rating; 3 UI flows.
  - [x] `mockDebug` APK builds locally (path in the report); CI artifact upload configured.

---

## M4 — Remote backend and homework

### T-040 Remote flavor wiring
- Depends: M3-GATE
- Scope: `scripts/mock-server.sh` running Prism (`npx @stoplight/prism-cli mock contracts/openapi.yaml -p 4010`) if npm is
  available; document running `remoteDebug` against it; connection error UX (P10 error state with retry).
- Acceptance:
  - [x] If Prism can run in the agent environment: smoke test (JVM) hitting it for `GET /patient/config` decodes; otherwise
        mark the smoke part `needs-human` and keep the rest. (Prism 5.14.2 ran locally: `./scripts/mock-server.sh --smoke`
        → `PrismSmokeTest` green; skipped in the gate without `-Pthelpy.prismUrl`. Running `remoteDebug` on an
        emulator against it is `needs-human`: no emulator for the agent.)

### T-041 Homework P21–P22
- Depends: T-040, T-026
- Scope: Terapia tab, task detail, completion with optional note → outbox → `SyncWorker`; recurring logic (due today if day
  matches; once-task due date and "Czeka do …" state).
- Acceptance:
  - [x] Tests for "due today" logic across all kinds; screenshots P21 (3 states), P22 (2 states).

### T-042 Notifications and reminders
- Depends: T-041
- Modules: `:core:notifications`
- Scope: channels (SPEC §11), public versions, daily rating reminder (default 20:00, settings), task reminders, P23 action
  "Zrobione" (`exported=false` BroadcastReceiver in `:core:notifications` → `TaskDoneHandler` interface declared there,
  implemented in `:core:data`, bound in `:app`), deep links; reschedule on boot (`exported=false` BOOT_COMPLETED
  receiver) and on config refresh.
- Acceptance:
  - [x] Robolectric tests: notification content, public version without content, action marks task done.

### T-043 Onboarding P06–P09
- Depends: T-031, T-042
- Scope: P06 watch screen (connection state from `WatchRepository.connection` in `:core:data`; "Pomiń na razie"), P07 consents incl.
  POST_NOTIFICATIONS request, P08 app-lock choice (stores setting; enforcement in T-071), P09 learning (stores learning
  start date). Onboarding completion flag.
- Acceptance:
  - [x] Screenshots for all states; test: onboarding completed → app starts on Dziś next time.

### T-044 Rating history P14
- Depends: T-033
- Scope: 7/30 days, most frequent feelings, empty state.
- Acceptance:
  - [x] Screenshots week/month/little data; test for frequency calculation.

### T-045 Session expiry
- Depends: T-022, T-030
- Scope: on refresh failure: clear tokens (not local private data), navigate to P03 with message; keep outbox.
- Acceptance:
  - [x] Test: expired session keeps ratings/notes, shows P03.

---

## M5 — Notes and session day

### T-050 Notes P24
- Depends: M3-GATE, T-015
- Scope: Notes tab with sub-tabs (Notatka / Momenty / Archiwum) — move P17 from its temporary route (T-035b) into the
  Momenty sub-tab; active cycle creation; sections from config incl. custom;
  autosave (debounced 500 ms); privacy banner; `FLAG_SECURE` hook placeholder.
- Acceptance:
  - [x] Tests: autosave persists; custom section appears with "Od terapeuty"; screenshots empty/in progress/with items.

### T-051 Take to session
- Depends: T-050, T-035b
- Scope: TakeToSession from P16/P18 and from rating feelings → `note_item` in "O czym chcę porozmawiać"; snackbar with undo.
- Acceptance:
  - [x] Test: toggle adds and removes item; undo restores state.

### T-052 Session day and sharing
- Depends: T-050, T-021
- Scope: on session day show P25 once (first open after 00:00); modes Share / At session / Private; Share → `PUT shared-note`
  (handles 409 `NOT_SESSION_DAY`); at session start time archive cycle (read-only) and start a new one (worker or on-open check).
- Acceptance:
  - [x] Tests with TestClock: not session day → no sheet; session day → sheet once; after 17:00 → archived + new cycle; share
        payload contains only sections and items (no moments' timestamps or descriptions unless the user wrote them in sections).

### T-053 Archive P26 and preview P27
- Depends: T-052
- Scope: archive list/detail read-only; P27 preview built from local data with exactly what the server would get.
- Acceptance:
  - [x] Screenshots; test that P27 data equals the bucket payload + share payload builders' output.

### T-054 Session-day edge cases
- Depends: T-052
- Scope: tests only: DST days, two sessions in one week, session cancelled (removed from config), therapy ended mid-cycle.
- Acceptance:
  - [x] All edge-case tests pass; behaviours documented in DECISIONS.md.

---

## M6 — Sensing and moments (MVP)

### T-060 Signal pipeline
- Depends: T-020, T-008
- Note: picked up before M3 because T-035a depends on T-061.
- Modules: `:core:sensing`
- Scope: SPEC §10.3 steps 1–2 (cleaning, windows, validity), deterministic and allocation-light.
- Acceptance:
  - [x] Tests on synthetic signals: artefacts removed, RMSSD within 1 ms of reference implementation for known series, motion
        invalidates windows.

### T-061 Detector interface, naive detector, golden tests
- Depends: T-060
- Scope: finalize `StressDetector`, `BaselineCalculator`, `NaiveStressDetector` (SPEC §10.3 steps 3–4, params in a data class),
  golden-test runner over `src/test/resources/golden/*.csv` + `.expected.json`, two synthetic vectors, `README.md` in
  `:core:sensing` explaining how the team adds vectors and swaps the implementation (Hilt binding in `:core:data`).
- Acceptance:
  - [x] Golden tests pass; CODEOWNERS entry for `:core:sensing` and `:wear` (team placeholder handle `@thelpy/team`).

### T-062 Wear data receiver
- Depends: T-026, T-020
- Modules: `:core:sensors`
- Scope: `WearSensorSource` (`WearableListenerService`, paths and Data Layer requirements in SPEC §10.1–10.2: manifest
  intent filter `MESSAGE_RECEIVED` + `wear://*/thelpy` prefix, JSON parsing, ingest through `SensorBatchSink`, ack via
  `MessageClient` only after successful ingest), connection state via `CapabilityClient`/`NodeClient`; bound only in
  `:app/src/remote`.
- Acceptance:
  - [x] Unit tests for parsing, idempotency, malformed payload ignored; service compiles. Finish as `done` with
        `needs-human: on-device test with the team's :wear build (same applicationId + debug keystore)`.
        (On-device part still open: needs-human, B-002; the `:wear` app must also declare capability `thelpy_watch`.)

### T-063 Detection orchestration and moment notifications
- Depends: T-061, T-062, T-042, T-035a
- Scope: `DetectionWorker` (new windows → detector → moments), rate limiting (cooldown, daily limit, quiet hours, only-record,
  learning period), P15 notification with actions; watch marks → MANUAL moments.
- Acceptance:
  - [x] Tests with TestClock: cooldown respected; 4th moment in a day saved silently with limit 3; quiet hours silent; learning
        period → no automatic moments.
        (`DetectionOrchestratorTest`; mock flow simulated moment → P15 → P16 in `MomentNotificationFlowTest`.)

### T-064 Moment detail, settings, buckets
- Depends: T-063
- Scope: P18 (edit/delete), P19 settings, bucket aggregation on moment create/delete, `PUT moment-stats/{weekStart}` via outbox.
- Acceptance:
  - [x] Test: buckets for a week equal counts derived from moments; deleting a moment decrements; payload has no timestamps.
        (`MomentRepositoryTest`; P18/P19 in `:feature:moments` with ViewModel tests and screenshots.)

### T-065 Debug CSV export
- Depends: T-060
- Scope: debug build only — export `sensor_window` rows (and raw IBI optional) to CSV via share sheet for the algorithm team;
  consent dialog text; absent in release. This is the single allowed exception in CLAUDE.md's privacy rule.
- Acceptance:
  - [x] Test that release variant has no export entry point; CSV columns documented in `:core:sensing/README.md`.
        (`ReleaseHasNoDebugExportTest` runs in `:app:testMockReleaseUnitTest` / `testRemoteReleaseUnitTest`;
        `DebugExportReleaseGuardTest` checks the source sets in the gate.)

### T-066 Baseline and retention scheduling
- Depends: T-061, T-027
- Scope: `BaselineWorker` nightly; learning period end detection; retention for raw samples (7 days).
- Acceptance:
  - [x] Worker tests. (Retention itself shipped with T-027's `RetentionWorker`.)

---

## M7 — Security, settings, feature freeze

### T-070 Encrypted database
- Depends: T-025, T-024
- Scope: SQLCipher via `DatabaseFactory`, Keystore-wrapped random key, first-run key creation; tests keep the in-memory
  unencrypted path. Document that existing dev installs must be reinstalled.
- Acceptance:
  - [x] Unit test of key wrapping with fake crypto; Robolectric tests keep the in-memory `@TestInstallIn` factory;
        `assembleRemoteRelease` APK contains `lib/*/libsqlcipher.so` (checked by a test or script reading the APK);
        finish as `done` with `needs-human: on-device check`.
        (Key wrapping: `DatabaseKeyStoreTest`; APK: `:app:checkRemoteReleaseSqlCipherLibs`. Open: on-device check that
        the encrypted database opens and survives a restart — needs-human.)

### T-071 App lock
- Depends: T-043
- Scope: `BiometricPrompt` (`BIOMETRIC_WEAK or DEVICE_CREDENTIAL`, no `setNegativeButtonText` with DEVICE_CREDENTIAL;
  `MainActivity` is a `FragmentActivity`), lock on cold start and after 5 min in background, lock screen composable;
  respects setting from P08/P29.
- Acceptance:
  - [x] Tests for timeout logic with TestClock; screenshot of lock screen.
  - [ ] `needs-human`: real `BiometricPrompt` on a device (fingerprint/face, PIN fallback, cancel, lockout, rotation
        while the prompt is open, recents thumbnail); JVM tests use `FakeDeviceAuthenticator`.

### T-072 Privacy hardening
- Depends: T-063, T-052
- Scope: `FLAG_SECURE` on screens listed in SPEC §12; notifications public versions verified; release logging off; R8 keep
  rules for serialization/Hilt/Room; exported components audit.
- Acceptance:
  - [x] `assembleRemoteRelease -Pthelpy.baseUrl=https://example.invalid/` succeeds; APK contains SQLCipher native libs;
        merged `remoteRelease` manifest test: only allowed components exported (SPEC §12 incl. library components
        protected by `BIND_JOB_SERVICE`/`DUMP`). No Robolectric run of the release variant.
        (`:app:checkRemoteReleaseSqlCipherLibs` passed for all 4 ABIs; `MergedManifestTest` — plain JUnit fed the
        variant's merged manifest by `app/build.gradle.kts` — runs in the gate for mockDebug/remoteDebug and for
        release with `:app:testRemoteReleaseUnitTest --tests '*MergedManifestTest*' -Pthelpy.baseUrl=…`; it also
        allowlists permissions and checks the backup rules. Also: `FLAG_SECURE` via `SecureScreen` on P11–P14,
        P16–P18, P24 (+ P26/P27 through `SecureScreenEffect`); `OutboundDataAllowlistTest` in `:core:data`; R8 strips
        `Log`/Timber calls; notification public versions already covered by `ThelpyNotifierTest`; no extra R8 keep
        rules needed.)

### T-073 Settings P29–P31
- Depends: T-071, T-064
- Scope: profile, locked widget list, consents, watch data toggle (stops ingestion), app lock, notifications, P30 copy, P31
  delete-all (local wipe + cancel work + notifications + `DELETE /patient` best effort — allowed by CLAUDE.md — then onboarding).
- Acceptance:
  - [x] Test: after delete-all every table is empty and DataStore cleared; screenshots.

### T-074 Therapy ended P32
- Depends: T-073
- Scope: config `therapyStatus = ENDED` → read-only UI, reminders cancelled, banner, delete still available.
- Acceptance:
  - [x] Scenario `therapy-ended` screenshot and behaviour test.

### T-075 Privacy audit
- Depends: T-072, T-073
- Scope: write `docs/agent/reports/PRIVACY_AUDIT.md`: every outbound call (method, path, fields), every dependency with network
  capability, confirmation that private repositories have no network dependency (link to the test), forbidden-SDK scan of
  the resolved dependency tree (`play-services-wearable` and its transitive `play-services-base/-basement/-tasks` are
  allowed; anything else from `com.google.android.gms`, `com.google.firebase` or analytics vendors is a finding).
- Acceptance:
  - [x] Report written; any finding fixed or listed in BLOCKERS (`docs/agent/reports/PRIVACY_AUDIT.md`: one
        violation fixed — the debug CSV export survived delete-all; `ForbiddenDependenciesTest` added; open items
        N-1…N-6 to be filed in BLOCKERS by the lead).

### M7-GATE Feature freeze
- Depends: T-041, T-042, T-043, T-044, T-045, T-053, T-054, T-064, T-065, T-066, T-070, T-074, T-075
- Scope: write `docs/agent/reports/FREEZE_REPORT.md` (feature checklist vs SPEC §5.2 screens, open blockers); status `MILESTONE M-7`.

---

## M8 — Hardening to MVP

### T-080 QR scanning P04
- Depends: M7-GATE
- Scope: CameraX preview + ZXing decode (analyzer), camera permission flow, denied state; parser for `thelpy://link?code=XXXXXX`
  and raw 6-char codes.
- Acceptance:
  - [x] Parser tests (`QrLinkCodeTest`: link URI + raw codes, decoding of ZXing-generated frames incl. row padding,
        rotation, foreign QR, noise); permission flow + code hand-over with a fake camera (`QrScanScreenRouteTest`);
        screenshots of states (scanning, permission denied).
  - [ ] On-device check `needs-human`: real CameraX preview and decoding on a phone (back camera, permission dialog,
        "Otwórz ustawienia" round trip, scanned code links like a typed one). Not possible on the JVM.

### T-081 Accessibility pass
- Depends: M7-GATE
- Scope: fontScale 2 screenshots of every screen, TalkBack semantics (headings, live regions for counters), touch targets,
  contrast in custom drawings.
- Acceptance:
  - [x] Screenshot set complete; fixes committed; findings in `docs/agent/reports/A11Y.md`.

### T-082 Dark mode pass
- Depends: M7-GATE
- Scope: dark screenshots of every screen; fix issues.
- Acceptance:
  - [x] Screenshot set complete.

### T-083 Release build quality
- Depends: T-072
- Scope: `assembleRemoteRelease` size report, R8 mapping kept as CI artifact, baseline profile optional (skip if heavy).
- Acceptance:
  - [x] Report appended to PROGRESS notes.
        (Check-only build type `releaseCheck` (= `release`: R8 full mode, resource shrinking, same keep rules and
        `src/release`; fixed `https://example.invalid/`, never signed; only `remoteReleaseCheck` is enabled) so the gate
        checks the release build without Gradle properties; `remoteRelease` still requires `-Pthelpy.baseUrl` (D-006).
        `:app:checkReleaseBuild` = assemble + lint-vital + SQLCipher libs + `checkRemoteReleaseCheckR8Output` (runtime
        names kept, serializer lookups kept, no debug/other-flavor/debug-library class shipped) +
        `reportRemoteReleaseCheckApkSize` (breakdown, 20 MiB budget) + release unit tests (`MergedManifestTest`,
        `ReleaseHasNoDebugExportTest`, `BuildConfigTest`). Keep rules audited, none app-specific needed. Version
        code derived from `versionName` (`-Pthelpy.versionCode` override); optional release signing from out-of-repo
        `thelpy.signing.*` properties. CI uploads the mapping and size report. Baseline profile skipped.)

### T-084 Developer docs
- Depends: M7-GATE
- Scope: `README.md` (setup, flavors, running against Prism/backend, debug menu, tests), `docs/ARCHITECTURE.md` (modules,
  data ownership, sync, sensing), `docs/CONTRIBUTING.md` (team workflow for `:core:sensing` and `:wear`).
- Acceptance:
  - [x] Docs reviewed for accuracy against code.
        (`README.md`: setup, variants and Gradle properties, mock build + debug menu, Prism/backend, gate task by task,
        screenshots, troubleshooting; `docs/ARCHITECTURE.md`: module graph + boundary rule, data ownership + outbound
        allowlist and privacy guards, offline-first sync/outbox, sensing and watch path; `docs/CONTRIBUTING.md`:
        workflow, adding a screen/feature, privacy checklist, contract changes, `:core:sensing` and `:wear` team
        workflow. Task names checked against `./gradlew tasks --all`; facts checked against code and build-logic.)

### M8-GATE MVP report
- Depends: T-080, T-081, T-082, T-083, T-084
- Scope: `docs/agent/reports/MVP_REPORT.md`: MVP definition of done below, open blockers, list of `needs-human` checks
  (device tests, battery test, real backend integration); status `ALL_DONE` if nothing else remains.
- MVP definition of done:
  - [x] All pilot screens P01–P32 on `remote` flavor (against Prism or backend).
  - [x] Watch data path implemented (receiver + pipeline + detector), verified with simulator; device test listed.
  - [x] Outbound data limited to SPEC §7.1 (privacy audit).
  - [x] SQLCipher, backup disabled, app lock working.
  - [x] Delete-all wipes phone and calls server.
  - [x] Reports: POC, FREEZE, PRIVACY_AUDIT, A11Y, MVP.


---

## M9 — Wear OS (Galaxy Watch 8)

Built interactively by Wojtek with the agent (not the harness). `:wear` is now part of this repo; `:core:sensing`
algorithm internals stay team-owned. The watch is a background sensor: it packs 60 s of data per `SensorBatch`,
sends pending batches together every 5 minutes (`WearConfig.sendIntervalMinutes`, debug-overridable), and sends
"Oznacz moment" immediately. On-device checks live in `docs/agent/WEAR_DEVICE_CHECKS.md`.

### W-001 :wear module skeleton
- Depends: M8-GATE
- Scope: `thelpy.wear.application` convention plugin (Compose for Wear OS, Hilt, KSP, serialization, tests; no
  backend flavors); `:wear` enabled; flavor dimension `sensors` (`sim`, `samsung` with the gitignored Samsung `.aar`);
  `applicationId = "pl.thelpy.app"`, minSdk 30, compile/targetSdk = phone's; manifest (watch feature,
  `standalone=false`, INTERNET removed); Hilt `WearApplication` + placeholder screen; boundaries + CLAUDE.md.
- Acceptance:
  - [x] `:wear:assembleSimDebug` builds and the gate includes `:wear` tasks.
  - [x] Merged-manifest test asserts no INTERNET permission.
  - [x] With the `.aar` present `:wear:assembleSamsungDebug` builds (otherwise BLOCKERS + device check).

### W-002 Shared debug signing
- Depends: W-001
- Scope: `:app` and `:wear` sign debug builds with `thelpy.debugKeystore` (alias `thelpydebug`, passwords
  `android`), falling back to the default debug keystore; `scripts/check-signing.sh` compares SHA-256 certificate
  digests and prints MATCH or DIFFERENT.
- Acceptance:
  - [x] Both apps build without the property.
  - [x] Script exists and is documented in WEAR_DEVICE_CHECKS.
  - [ ] MATCH with the real shared keystore on Wojtek's machine (device: WEAR_DEVICE_CHECKS).

### W-003 Contract in :core:model
- Depends: W-001
- Scope: serializable SensorBatch/IbiSample/EdaSample/MotionSample/MomentMarkEvent, one `ThelpyWireJson`,
  `EdaSample.status: Int? = null`, `Ack(batchId)`, `WearPaths`, phone literals replaced, golden fixtures in
  `contracts/wear/`.
- Acceptance:
  - [x] Phone and watch tests decode/encode the same fixtures; phone gate green. (phone side W-003; `:wear` encode test `WireContractTest`, 1832323)

### W-004 Phone: capability and connection state
- Depends: W-003
- Scope: remote-flavor `wear.xml` declaring `thelpy_phone`; watch CONNECTED when a `thelpy_watch` node is reachable;
  `lastBatchAt`; stale threshold ≥ 15 min.
- Acceptance:
  - [x] Unit tests for state mapping and staleness threshold with a test clock.

### W-005 Phone: bundles and backlog
- Depends: W-004
- Scope: idempotent burst/backlog ingest (5 … 1440 batches), detection in window order, moments timestamped with
  window time, notification only for moments younger than 15 min, rate limits on the moment's own time.
- Acceptance:
  - [x] Burst of 5 batches → correct windows, at most one notification.
  - [x] Backlog of 300 batches with 3 detected moments → 0 notifications, 3 saved moments.
  - [x] Existing rate-limiting tests still pass.

### W-006 Watch: MotionReducer, BatchBuilder, BatchOutbox
- Depends: W-003
- Scope: §3 field mapping, 60 s windows, Room outbox with 24 h retention and a dropped counter.
- Acceptance:
  - [x] Tests: window boundaries, empty windows, variance vs a hand-computed example, IBI timestamp mapping.
  - [x] Robolectric Room tests: insert, delete-on-ack, 24 h retention, moment-mark queueing.

### W-007 Watch: FlushPolicy, PhoneLink, AckListenerService
- Depends: W-006
- Scope: 5-minute bundled send behind `MessageSender`; `DataLayerSender` (nearby `thelpy_phone` node only); acks.
- Acceptance:
  - [x] Nothing sent before 5 min; 5 batches together at the 5-minute mark.
  - [x] An ack deletes only its batch; unacked batches resent on the next flush.
  - [x] No nearby node → nothing sent, nothing lost.
  - [x] A moment mark sends immediately, then flushes; a 1-minute debug override works.

### W-008 Watch: "Oznacz moment" (tile + activity + in-app button)
- Depends: W-007
- Acceptance:
  - [x] Unit tests for the event build and send path (fake sender).
  - [x] Tile layout test with the tiles testing artifacts.
  - [x] Device check added (tile visible, mark reaches the phone within seconds). (device: WEAR_DEVICE_CHECKS W-008, to run)

### W-009 Watch: sensor abstraction, SimTrackers, SensingService, BootReceiver, settings
- Depends: W-007
- Acceptance:
  - [x] Robolectric: service starts/stops with the toggle; boot restarts only when enabled.
  - [x] Readings → buffer → batch → outbox wiring with SimTrackers and a test clock.

### W-010 Watch: SamsungTrackers (samsung flavor)
- Depends: W-009
- Acceptance:
  - [x] `:wear:assembleSamsungDebug` builds (with the `.aar`).
  - [x] Watchdog logic unit test.
  - [ ] Device checks: 5-minute seated test, 1 h screen off, permissions. (device: WEAR_DEVICE_CHECKS, checklist written)

### W-011 Watch: UI
- Depends: W-009
- Acceptance:
  - [x] Roborazzi screenshots on Wear round devices (large and small) for each state.
  - [x] Compose tests for the toggle and the delete confirmation.

### W-012 Watch: privacy and release hardening
- Depends: W-011
- Acceptance:
  - [x] `:wear:assembleSimRelease` builds (R8).
  - [x] Merged release manifest test: no INTERNET; exported only the tile service, AckListenerService, launcher.
  - [x] Delete-all empties the outbox (test).
  - [ ] Minified release on the watch: batches decode on the phone, no sensor values in logcat, delete empties the
    queue (device: WEAR_DEVICE_CHECKS).

### W-013 Device checklist and helper script
- Depends: W-012
- Acceptance:
  - [x] `scripts/wear-device.sh` (pair, connect, install-sim, install-samsung, logs, battery-reset, battery-report).
  - [x] `docs/agent/WEAR_DEVICE_CHECKS.md` complete (setup, per-feature checks, 24 h battery test ×2, end-to-end).

### W-014 M9 report
- Depends: W-013
- Acceptance:
  - [ ] `docs/agent/reports/WEAR_REPORT.md`; independent final review run and its findings fixed.
