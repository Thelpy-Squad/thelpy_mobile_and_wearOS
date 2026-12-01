# Thelpy — Android client (agent instructions)

Thelpy is a native Android app (Kotlin, Jetpack Compose) for psychotherapy patients between sessions.
It pairs with a Samsung Galaxy Watch 8/9 (the Wear OS app `:wear` is in this repo and built here, M9), keeps all
private data on the phone, and talks to a Spring Boot backend through a shared OpenAPI contract. This repository is built by an autonomous
agent working in a loop. **Read `docs/agent/LOOP.md` for the iteration protocol.**

Source of truth, in this order:
1. `docs/agent/SPEC.md` — product, design tokens, components, screens, data model, API, fixtures.
2. `docs/agent/PLAN.md` — milestones and tasks with acceptance criteria.
3. `docs/agent/PROGRESS.md` — task status (the only file that says what is done).
4. `docs/agent/DECISIONS.md` — decisions taken during the build (append-only).
5. `docs/agent/BLOCKERS.md` — what needs a human.

If SPEC and PLAN disagree, SPEC wins and you log the conflict in DECISIONS.md.

## Hard rules (never break these)

- **Private data never leaves the phone.** Wellbeing ratings, notes, moment descriptions, raw sensor
  data, HRV windows and baselines have NO remote implementation. Only these go to the server:
  link/token calls, `GET /patient/config` (+ `/notes`, `/emotions`), `GET /patient/sessions/upcoming`,
  `GET /helplines`, `GET /patient/tasks`, `GET /patient/events` (change notifications, D-099), task completions, moment counters (date × part of day × source), a note
  the patient explicitly shares on session day (no backend endpoint yet, B-014), and `DELETE /patient` (delete-all). Adding any other outbound data path is forbidden. Single exception: the **debug-build-only**,
  user-initiated CSV export of sensor windows and raw watch samples via the share sheet (T-065, D-090) for the
  algorithm team; a test guarantees it does not exist in release.
- **No analytics, crash reporting or tracking SDKs** (no Firebase, Crashlytics, Sentry, Amplitude, …).
  No Google Play Services dependencies, with one exception: `play-services-wearable` (Wearable Data Layer)
  in `:core:sensors` and `:wear`, needed to exchange data between watch and phone (its transitive `play-services-base`,
  `-basement` and `-tasks` are allowed with it).
- **No AI/ML in the app**, with one exception: the team's on-watch arousal model (`:wear` `ArousalRunner`, bundled
  asset, SPEC §10.4, D-104) makes the automatic moments with the real watch. No other model, no ML library, no
  remote inference; the simulated watch keeps the explicit thresholds of SPEC §10.3.
- **No real personal data** anywhere (fixtures, tests, screenshots). Use the fixture persona P-27.
- **No secrets in the repo.** Base URLs come from Gradle properties; never commit tokens or keys.
- **Polish UI only** (all user-facing text in `strings.xml`, gender-neutral wording, see SPEC §6).
- **Stress is information, not an alarm:** never use `error` color, red, or alarm wording for stress data.
- **HEAD stays green.** Commit only after `./scripts/verify.sh` passes.
- **Never push to `main` or `master`** and never force-push: every change goes on its own branch off `main`, is
  pushed and lands through a pull request (short description; UI changes carry before/after screenshots). Never
  rewrite history (`--amend` included), never delete branches or stashes.
- **Protected files:** never edit `scripts/agent-loop.sh`, `scripts/verify.sh`, `.claude/**`, `gradle/wrapper/**`.
  `scripts/verify-tasks*.txt` are append-only.
- **Contract:** `contracts/openapi.yaml` is the mobile subset of the backend's `api-specification.yaml`
  (Thelpy-Squad/thelpy_backend, D-096). Change it only to follow the backend spec, and log a D-0xx decision;
  anything the app needs that the backend lacks goes to BLOCKERS.md as a proposal for the team.
- **Watch privacy (`:wear`, M9):** the watch sends data only to the paired phone node with `isNearby == true`
  over the Wear Data Layer, never to any server or the cloud relay; `:wear` has no INTERNET permission (removed
  with `tools:node="remove"`, guarded by its `MergedManifestTest`). The watch never shows stress information.
  No sensor values in release logs (debug: counts and timings only). Watch outbox retention is 24 h; the user can
  stop collection and delete the watch data at any time. The phone rules above are unchanged: raw sensor data
  never leaves the phone. The watch does no analysis except the arousal model's verdicts (D-104); everything else happens on the phone in
  `:core:sensing`. Verdicts stay on the phone like raw sensor data.
- **`:wear` is ours** (M9, built in this repo). **Do not touch `:core:sensing` algorithm internals** beyond what
  PLAN tasks specify; they are owned by the team (CODEOWNERS). Interfaces and test harnesses are yours.

## Commands

```bash
./scripts/verify.sh            # full gate: format, static analysis, boundaries, lint, unit + screenshot tests, builds
./scripts/verify.sh --fast     # inner loop: spotless + unit tests of changed modules
./gradlew assembleMockDebug    # app on mock data (default dev target)
./gradlew assembleRemoteDebug  # app against BASE_URL (Prism or backend)
./gradlew :app:installMockDebug -Pthelpy.realWatch=true   # mock backend + real watch (debug only, D-082)
./gradlew recordRoborazziDebug recordRoborazziMockDebug   # re-record screenshots after an intended UI change
./gradlew :core:network:openApiGenerate   # regenerate DTOs from the contract
./gradlew :wear:assembleSimDebug       # watch app on synthetic sensors (the gate's watch variant)
./gradlew :wear:installSimDebug        # install it on a connected watch (adb)
./gradlew :wear:testSimDebugUnitTest   # watch unit tests
./gradlew :wear:assembleSamsungDebug   # real trackers; needs wear/libs/samsung-health-sensor-api-1.4.1.aar
./gradlew :wear:assembleSimRelease     # minified watch release (R8); unsigned unless thelpy.signing.* is set
./scripts/check-signing.sh            # phone and watch debug APKs share one signing cert? MATCH / DIFFERENT
./gradlew :app:installMockRelease -Pthelpy.demo=true   # demo build for recording (real watch, no FLAG_SECURE, D-103)
```

The Samsung Health Sensor SDK `.aar` is never committed (`wear/libs/*.aar` is gitignored); without it the `samsung`
variants are disabled and the gate builds only `sim`.

`scripts/verify-tasks.txt` lists the Gradle tasks of the gate. When a task adds a check (detekt, lint, tests,
screenshots, boundaries), append it there and add it to one job in `scripts/ci-jobs.txt` (CI runs the gate as
parallel jobs; `bash ./scripts/ci-plan.sh` checks the split). Never remove or weaken an entry. Check real task names with
`./gradlew tasks --all` — flavored tasks (`testMockDebugUnitTest`) exist only in `:app` and `:wear` (`testSimDebugUnitTest`); libraries have
`testDebugUnitTest`/`verifyRoborazziDebug`; JVM modules have `test`.

Screenshot baselines live in `src/test/screenshots/` of each module (Roborazzi `outputDir`) and are committed.
Record them on Linux only (same as CI).

No emulator is available to the agent. All UI tests run on the JVM with Robolectric
(`createComposeRule`) and Roborazzi. Do not add instrumented (`androidTest`) tests unless a task says so.

## Architecture

Modules (Gradle paths) and allowed dependencies — see SPEC §2 for packages:

```
:app ─────────────► :feature:* , :core:designsystem, :core:data, :core:model, :core:common,
                     :core:notifications, :core:sensors, :core:network   (the last three for DI wiring,
                     mock flavor and debug menu only)
:feature:*  ──────► :core:data, :core:designsystem, :core:model, :core:common   (NOTHING else)
:core:data  ──────► :core:network, :core:database, :core:datastore, :core:sensors, :core:sensing,
                     :core:notifications, :core:model, :core:common
:core:notifications ► :core:model, :core:common, :core:designsystem
:core:sensors ────► :core:model, :core:common
:core:network, :core:database, :core:datastore ► :core:model, :core:common
:core:sensing (JVM) ► :core:model, :core:common
:core:common (JVM) ► :core:model
:core:model (JVM) ► nothing
:core:testing-jvm (JVM, test helpers) ► :core:model, :core:common
:core:testing (Android, test helpers) ► anything; re-exports :core:testing-jvm
:wear (Wear OS app) ► :core:model, :core:common   (nothing depends on :wear or :app)
```

- The boundary check looks at production configurations only (`api`, `implementation`, `compileOnly`,
  `runtimeOnly` and their variant/flavor forms). Test configurations may use `:core:testing*`.
- **Upward calls go through interfaces.** When a lower module needs something from a higher one, declare a small
  interface in the lower module, implement it in `:core:data`, bind it in `:app`. Examples: `TaskDoneHandler` in
  `:core:notifications` (notification action "Zrobione"), `SensorBatchSink` in `:core:sensors` (watch data ingest).
- Product flavors (`mock`/`remote`) exist **only in `:app`**. Library modules are unflavored. `:wear` has its own
  dimension `sensors` (`sim`, `samsung`) and no backend flavors; its tests use `:core:testing-jvm`, not the phone's
  `:core:testing`. Mock-only code
  (MockInterceptor, fixtures, MockSettings, simulated sensor binding) lives in `:app/src/mock`; remote bindings in
  `:app/src/remote`. Code in `main` or `debug` talks to flavor code only through interfaces (e.g. `DebugControls`).

- Features never see DTOs, Room entities, Retrofit or Room. Mapping happens in `:core:data`.
- Features never depend on other features. Each feature exposes `NavGraphBuilder.xxxGraph()`.
- `checkModuleBoundaries` (part of verify) enforces this. Never weaken the check.
- DI: Hilt. Each core module owns its `@Module`. `:app` flavor source sets swap the OkHttp interceptor (mock vs
  real) and the sensor source (simulated vs watch).
- Offline-first: screens observe Room `Flow`s; network refreshes Room. Outbox pattern for uploads.

## Code conventions

- Kotlin official style (ktlint via Spotless), explicit API visibility: `internal` by default in modules.
- Screen pattern per feature: `XxxRoute` (gets ViewModel) → stateless `XxxScreen(state, onEvent)`;
  `XxxViewModel` exposes `StateFlow<XxxUiState>` built with `stateIn(viewModelScope, WhileSubscribed(5_000), …)`;
  `XxxUiState` is a sealed interface (`Loading`, `Content`, `Error`, optional `Empty`);
  `XxxEvent` sealed interface for user actions; one-off effects via `Channel` → `receiveAsFlow()`.
- Coroutines: inject dispatchers (`@IoDispatcher`, `@DefaultDispatcher`); never `GlobalScope`;
  repositories are main-safe.
- Time: inject `java.time.Clock`; never call `Instant.now()`/`LocalDate.now()` without the clock.
  Zone for business logic: `Europe/Warsaw`.
- Errors: repositories return `Result<T>` or throw `AppError` subclasses mapped from HTTP/IO; UI shows
  Polish messages from `strings.xml` keyed by error code.
- Compose: every public composable has `@Preview` (light, dark, fontScale 2f) and `Modifier` as first
  optional param; no hardcoded colors/dimensions — use `ThelpyTheme` tokens; touch targets ≥ 48.dp;
  content descriptions for icon-only buttons.
- No `!!`, no `lateinit` in ViewModels, no business logic in composables.
- Strings: `strings.xml` in the module that uses them; plurals for counts.

## Testing conventions

- ViewModels: JUnit + Turbine + `MainDispatcherRule` + fakes from `:core:testing` (no mocking libraries
  for our own interfaces; MockK only for framework types if unavoidable).
- Robolectric tests that start the app use `HiltTestApplication` with `@TestInstallIn` replacements for
  Keystore crypto, SQLCipher and WorkManager (neither Keystore nor SQLCipher native libs exist on the JVM).
- JVM modules (`:core:model`, `:core:common`, `:core:sensing`) use `TestClock` and signal builders from
  `:core:testing-jvm`.
- Repositories: in-memory Room (Robolectric) + MockWebServer or the fixture interceptor.
- Screens: Roborazzi screenshot per state listed in SPEC §5; Compose UI tests for flows listed in PLAN.
- `:core:sensing`: pure JVM tests with synthetic signals + golden vectors in `src/test/resources/golden/`.
- A task is not done without tests for its acceptance criteria.

## Git

- Conventional Commits with task id: `feat(rating): add feelings step [T-033]`.
- Small commits inside a task are fine; the last commit of a task updates PROGRESS.md.
- Never commit `.agent/` logs, `local.properties`, keystores or generated sources.
