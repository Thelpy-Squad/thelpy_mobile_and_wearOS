# Contributing

Workflow for the Thelpy Android team. Setup, build variants and the quality gate are in the root `README.md`; the
module graph and data rules in `docs/ARCHITECTURE.md`.

## 1. Everyday workflow

1. Branch from `agent/mobile` (integration branch) or `main`; open a pull request. CI runs `bash ./scripts/verify.sh`.
2. Inner loop: `bash ./scripts/verify.sh --fast` (+ extra tasks for the module you touch, e.g.
   `bash ./scripts/verify.sh --fast :feature:notes:verifyRoborazziDebug`). Run `./gradlew spotlessApply` before it.
3. Before pushing: the full `bash ./scripts/verify.sh`. HEAD must stay green.
4. Commits: Conventional Commits, with the task id when there is one: `feat(rating): add feelings step [T-033]`,
   `fix(notes): …`, `docs: …`. No history rewriting on shared branches.
5. Never commit `local.properties`, keystores, tokens, base URLs of real servers, `.agent/` logs or generated sources.

Docs to keep in step with code: `docs/agent/NAVIGATION.md` (routes), `docs/agent/MODULES.md` + `ModuleBoundaries.kt`
(module graph), `contracts/README.md` (contract rules), module READMEs.

### Code conventions (short form; the full list is in CLAUDE.md)

- Kotlin official style (ktlint through Spotless); `internal` by default, `public` only for the module API.
- Screen pattern: route composable (gets the ViewModel via `hiltViewModel()`) → stateless `XxxScreen(state, onEvent)`.
  `XxxViewModel` exposes `StateFlow<XxxUiState>` built with `stateIn(viewModelScope, WhileSubscribed(5_000), …)`;
  `XxxUiState` is a sealed interface (`Loading`, `Content`, `Error`, optional `Empty`); user actions are an
  `XxxEvent` sealed interface; one-off effects go through a `Channel` → `receiveAsFlow()`.
- Inject dispatchers (`@IoDispatcher`, `@DefaultDispatcher`) and `java.time.Clock`; zone `Europe/Warsaw`; repositories
  are main-safe; no `GlobalScope`, no `!!`, no `lateinit` in ViewModels, no business logic in composables.
- Compose: every public composable has `@Preview` light, dark (`UI_MODE_NIGHT_YES`) and `fontScale = 2f`, and
  `Modifier` as the first optional parameter; colours, type and sizes only from `ThelpyTheme` tokens; touch targets
  ≥ 48 dp; content descriptions on icon-only buttons.
- UI text: Polish, gender-neutral (SPEC §6), in the `strings.xml` of the module that uses it, plurals for counts.
  Stress is information, not an alarm: never the `error` colour, red, exclamation marks or alarm wording for stress.
- Tests: JUnit 4 + Turbine + `MainDispatcherRule` + fakes from `:core:testing` for ViewModels (no mocking libraries for
  our own interfaces); in-memory Room + MockWebServer or the fixture interceptor for repositories; Roborazzi for every
  SPEC §5 screen state; Compose UI tests for flows. No instrumented (`androidTest`) tests.
- No real personal data anywhere (fixtures, tests, screenshots): use persona P-27.

## 2. Adding a screen

Read `docs/agent/NAVIGATION.md` first (route table, exits, deep links).

1. **Route.** In `feature/<x>/src/main/kotlin/pl/thelpy/feature/<x>/navigation/`, add a public `@Serializable` route
   (`data object XxxRoute` or a `data class` with arguments) and register it in the feature's `xxxGraph()` with
   `composable<XxxRoute> { … }`. Arguments are read with `SavedStateHandle.toRoute<XxxRoute>()` in the ViewModel.
2. **State and ViewModel.** `XxxUiState`, `XxxEvent`, `XxxViewModel` (`@HiltViewModel`) using repositories from
   `:core:data` only. If the screen needs data the repositories do not offer, add it to `:core:data` (interface +
   implementation + fake in `:core:testing`), never a DTO or entity in the feature.
3. **Screen.** Stateless `XxxScreen(state, onEvent, modifier)` with its own `ThelpyTopBar` (Help/Profile come in as
   `onOpenHelp` / `onOpenProfile`), previews, strings. Screens that show private data call `SecureScreen()`
   (`FLAG_SECURE`, SPEC §12).
4. **Exits.** Navigation inside the feature uses the `NavController`; every exit to another feature is a callback
   parameter of `xxxGraph()`, wired in `app/src/main/kotlin/pl/thelpy/app/navigation/ThelpyNavHost.kt`. A deep link
   is declared on the destination with `navDeepLink<XxxRoute>(basePath = …)`, its host added to the `MainActivity`
   intent filter.
5. **Tests.** ViewModel test; screenshot test per state with `captureAllVariants("<name>") { ThelpyTheme { … } }`
   (disable animations as in `HelpScreenshotTest`); a flow test in `app/src/testMock` if the screen is part of a SPEC
   flow. Record: `./gradlew :feature:<x>:recordRoborazziDebug`; review the PNGs; commit them.
6. Update the route table in `docs/agent/NAVIGATION.md`; run the full gate.

## 3. Adding a feature module

1. `feature/<x>/build.gradle.kts`:

   ```kotlin
   plugins {
       id("thelpy.android.feature")
   }

   android {
       namespace = "pl.thelpy.feature.<x>"
   }
   ```

   The convention plugin adds the only allowed project dependencies (`:core:data`, `:core:designsystem`,
   `:core:model`, `:core:common`), Compose, Hilt, navigation, serialization, the test stack and Kover. Add no project
   dependencies yourself; `checkModuleBoundaries` would reject them anyway.
2. `include(":feature:<x>")` in `settings.gradle.kts`; `implementation(project(":feature:<x>"))` in
   `app/build.gradle.kts`; call `<x>Graph(…)` in `ThelpyNavHost`.
3. Add the module row to `docs/agent/MODULES.md`. The `:feature:*` boundary rule already covers it.
4. The gate's unqualified tasks (`testDebugUnitTest`, `detektDebug`, `verifyRoborazziDebug`, `lintMockDebug` through
   `checkDependencies`) pick the module up automatically; nothing to add to `scripts/verify-tasks.txt`.

A new **core** module also needs a rule in `THELPY_MODULE_RULES`
(`build-logic/convention/src/main/kotlin/pl/thelpy/convention/boundaries/ModuleBoundaries.kt`), a row in MODULES.md
and the CLAUDE.md graph; a pure JVM module needs its `:<path>:test` and `:<path>:detektMain` appended to
`scripts/verify-tasks.txt` (JVM modules have no `testDebugUnitTest` / `detektDebug`).

## 4. Privacy checklist for every change

- Does the change send anything new off the phone? If yes, it needs a contract change (below), a team decision and an
  updated `OutboundDataAllowlistTest`; private data (ratings, notes, moment descriptions, sensor data, HRV windows,
  baselines) can never get an endpoint.
- New dependency? No analytics, crash reporting, tracking, ML or Google Play Services (only `play-services-wearable`
  in `:core:sensors`). `ForbiddenDependenciesTest` checks the resolved runtime graph.
- No `Log.*`, no logging of private data, no OkHttp logging in release.
- New permission or exported component? Update the allowlist in `MergedManifestTest` deliberately.
- New local store holding private data? Register a `LocalDataEraser` so delete-all wipes it.

## 5. Changing the API contract

`contracts/openapi.yaml` is shared with the backend and web teams. Changes go through a pull request reviewed by
mobile and backend, with `info.version` bumped; within v0 only additive changes (`contracts/README.md`). After a
change: `./gradlew :core:network:openApiGenerate` regenerates the DTOs (never commit generated sources), update the
mock fixtures in `app/src/mock/assets/api/` (strict decoding in `FixtureContractTest` fails otherwise) and the
outbound allowlist if a request changed.

## 6. Sensing team workflow (`:core:sensing`)

The algorithm internals of `:core:sensing` belong to the team (`.github/CODEOWNERS`: `/core/sensing/`). The module is
pure Kotlin/JVM: no Android, no clock, no randomness, no AI/ML — explicit, deterministic thresholds only.

- **Contract with the app:** the `StressDetector` interface (`version`, `computeBaseline`, `detect`), `SensorWindow`,
  `Baseline`, `MomentCandidate`. Rate limiting, quiet hours, the learning period and the baseline history window are
  app policy in `:core:data` (`DetectionOrchestrator`, `BaselineWorker`), not part of the detector.
- **Swap the detector:** implement `StressDetector` with its own `version` (stored with every moment as
  `detectorVersion`), add a golden-test subclass of `StressDetectorGoldenTest`, change the `@Provides` of
  `StressDetector` in `core/data/src/main/kotlin/pl/thelpy/core/data/di/DataModule.kt`. Step by step in
  `core/sensing/README.md`.
- **Golden vectors** (`core/sensing/src/test/resources/golden/<name>.csv` + `<name>.expected.json`) must pass for
  every implementation. Real recordings come only from consenting team members, exported with the debug CSV export
  ("Thelpy · eksport CSV" launcher in debug builds); never patient data. Synthetic vectors are regenerated with
  `THELPY_REGENERATE_GOLDEN=true ./gradlew :core:sensing:test --tests '*SyntheticGoldenVectorGenerator*' --rerun`.
- **Tuning** (`k`, `m`, minimum run length, `motionThreshold`): parameters are in `SignalPipelineParams` and
  `NaiveDetectorParams`; the current defaults give about one false candidate per 45 h of synthetic rest (B-006).
- Quick loop: `./gradlew :core:sensing:test :core:sensing:detektMain`; then the full gate (the `:core:data` detection
  tests and the mock-flavor `SimulatedPipelineTest` also exercise the detector).

## 7. Wear team workflow (`:wear`)

Since M9 the Wear OS app is built in this repository (`:wear`, PLAN W-001…W-014, convention plugin
`thelpy.wear.application`, flavors `sim` and `samsung`; the Samsung SDK `.aar` stays out of git in `wear/libs/`).
Requirements for it to talk to the phone (SPEC §10.1, BLOCKERS **B-002**):

| Requirement | Why / where |
| --- | --- |
| `applicationId = "pl.thelpy.app"` | The Wear Data Layer delivers messages only between apps with the same package. The phone's `remote` flavor has exactly this id; `mock` (`pl.thelpy.app.mock`) never receives watch data and uses the simulator. |
| Same signing certificate | Debug builds of the phone (`remoteDebug`) and the watch app must be signed with the **same debug keystore**. Both read the Gradle property `thelpy.debugKeystore` (path to the shared team keystore, alias `thelpydebug`, store and key password `android`); set it in your user-level `~/.gradle/gradle.properties`, never in the repository. Without it AGP's per-machine `~/.android/debug.keystore` is used (fine for CI and for building one machine's pair). `./scripts/check-signing.sh` builds both apps and prints `MATCH` or `DIFFERENT` (W-002, D-052). Release builds use the release key (`thelpy.signing.*`). |
| Capability `thelpy_watch` | Declare in the watch app's `res/values/wear.xml`: `<string-array name="android_wear_capabilities"><item>thelpy_watch</item></string-array>`. The phone shows a watch as connected only when a reachable node advertises it (`WatchPaths.CAP_WATCH` in `:core:model`). The phone's `remote` flavor declares `thelpy_phone` (`WatchPaths.CAP_PHONE`, `app/src/remote/res/values/wear.xml`); the watch sends only to a nearby node advertising it. |
| Message paths and JSON | `WatchPaths` in `:core:model`: `/thelpy/sensor-batch` (`SensorBatch`, 60 s each, sent in bundles every 5 min), `/thelpy/moment-mark` (`MomentMarkEvent`, tile "Oznacz moment"), phone → watch `/thelpy/ack` `{ batchId }` after the batch is stored. UTF-8 JSON with ISO-8601 instants and UUID strings; unknown fields are ignored, `eda`/`motion` optional; a malformed message is dropped without an ack (`WatchMessageCodec`). The types are `@Serializable` and both ends encode with `ThelpyWireJson` (`:core:model`); golden examples in `contracts/wear/*.example.json`. Ingestion is idempotent by `batchId`, so the watch can safely resend a batch until it is acked. |
| Distinct `versionCode` | Phone and watch APKs share the package, so their version codes must differ (the phone derives its code from `versionName`, D-047). |
| Samsung Health Sensor SDK | Developer mode on the watch; Partner Program for distribution. |

`:wear` is included in `settings.gradle.kts`, has its rule in `THELPY_MODULE_RULES` and `docs/agent/MODULES.md`
(`:core:model`, `:core:common` only; nothing depends on it), and its sim build/test/lint/detekt tasks are in
`scripts/verify-tasks.txt` (W-001). The phone side (`WearSensorListenerService`, `WearSensorSource`, `GmsWatchLink`) is
compile- and JVM-tested only; the end-to-end test needs a Galaxy Watch 8/9 and is still open (B-002).
