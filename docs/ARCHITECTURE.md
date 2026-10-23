# Architecture

How the Thelpy Android app is put together. The product spec is `docs/agent/SPEC.md`; this page explains the shape
of the code and the rules that keep it that way. Module table with packages and convention plugins:
`docs/agent/MODULES.md`. Routes and graphs: `docs/agent/NAVIGATION.md`.

## 1. Modules and the boundary rule

```
:app ─────────────► :feature:* , :core:designsystem, :core:data, :core:model, :core:common,
                     :core:notifications, :core:sensors, :core:network   (the last three: DI wiring,
                     mock flavor and debug menu only)
:feature:*  ──────► :core:data, :core:designsystem, :core:model, :core:common   (nothing else, never another feature)
:core:data  ──────► :core:network, :core:database, :core:datastore, :core:sensors, :core:sensing,
                     :core:notifications, :core:model, :core:common
:core:notifications ► :core:model, :core:common, :core:designsystem
:core:sensors ────► :core:model, :core:common
:core:network, :core:database, :core:datastore ► :core:model, :core:common
:core:designsystem ► nothing project-internal
:core:sensing (JVM) ► :core:model, :core:common
:core:common (JVM) ► :core:model
:core:model (JVM) ► nothing
:core:testing-jvm (JVM, test helpers) ► :core:model, :core:common
:core:testing (Android, test helpers) ► anything; re-exports :core:testing-jvm
```

| Layer | Modules | Holds |
| --- | --- | --- |
| App shell | `:app` | `ThelpyApplication` (Hilt, WorkManager `Configuration.Provider`), `MainActivity` (`FragmentActivity`, deep links), `ThelpyNavHost`, app lock, bottom bar, flavor bindings, debug menu |
| Features | `:feature:onboarding`, `today`, `rating`, `moments`, `tasks`, `notes`, `help`, `settings` | Screens P01–P32: a route composable (gets the ViewModel) → stateless `XxxScreen(state, onEvent)`, ViewModels, `NavGraphBuilder.xxxGraph()` |
| Data | `:core:data` | Repositories (the only API features see), mappers DTO/entity ↔ domain, workers, outbox uploaders, detection orchestration, reminder planning |
| Storage / IO | `:core:network`, `:core:database`, `:core:datastore`, `:core:sensors`, `:core:notifications` | Retrofit + generated DTOs; Room on SQLCipher; encrypted DataStore; Wear Data Layer receiver; notification channels and builders |
| Pure Kotlin | `:core:model`, `:core:common`, `:core:sensing` | Domain models, `AppError`, dispatcher qualifiers, `SessionCalendar`; the signal pipeline and stress detector |
| UI kit | `:core:designsystem` | `ThelpyTheme`, tokens, components, icons (`ds_` strings) |

Rules that follow from the graph:

- **Features never see DTOs, Room entities, Retrofit or Room.** They depend on repository interfaces and domain
  models only; mapping happens in `:core:data`. Features cannot reach the network at all.
- **Features never depend on other features.** Each one exposes `xxxGraph(navController, callbacks…)`; `:app`
  wires the callbacks in `ThelpyNavHost.kt`. Feature project dependencies come from the `thelpy.android.feature`
  convention plugin; a feature's `build.gradle.kts` adds none.
- **Upward calls go through interfaces** declared in the lower module, implemented in `:core:data`, bound in `:app` or
  `:core:data`: `TaskDoneHandler` (`:core:notifications`, notification action "Zrobione"), `SensorBatchSink`
  (`:core:sensors`, watch ingest), `AuthTokenStore` (`:core:network`), `DatabaseKeyProvider` (`:core:database`).
- **Flavors exist only in `:app`.** `src/mock` (MockInterceptor, fixtures, `MockSettings`, `SimulatedSensorSource`),
  `src/remote` (`WearSensorSource` binding, listener service manifest), `src/debug` (debug menu, catalog,
  `DebugClock`, CSV export). Code in `main` or `debug` reaches flavor code only through interfaces
  (`DebugControls`, `DebugSensorControls`; no-op in remote).
- **JVM modules never depend on Android modules.**

`checkModuleBoundaries` (root task, plugin `thelpy.module.boundaries`, rules in
`build-logic/convention/src/main/kotlin/pl/thelpy/convention/boundaries/ModuleBoundaries.kt`) enforces this on
production configurations (`api`, `implementation`, `compileOnly`, `runtimeOnly` and their variant/flavor forms);
test configurations may use `:core:testing*`. A module that declares project dependencies but has no rule fails the
check. When the graph legitimately changes, update `THELPY_MODULE_RULES`, `docs/agent/MODULES.md` and CLAUDE.md
together; never weaken the check.

## 2. Data ownership and privacy

Private data has **no remote code path at all**. SPEC §7.1:

| Data | Source of truth | Leaves the phone? | Repository |
| --- | --- | --- | --- |
| Config (widgets, sessions, note sections, helplines, therapy status) | Server, cached in Room | read only | `ConfigRepository` |
| Tasks | Server definitions; completions on the phone | completion (id, date, note) | `TaskRepository` |
| Wellbeing ratings + feelings | Phone | **never** | `RatingRepository` |
| Notes (cycles, sections, items) | Phone | only on explicit share on session day | `NotesRepository` |
| Moments (time, description, feelings) | Phone | **never** (only bucket counts) | `MomentRepository` |
| Moment bucket counts | Phone → server | date × part of day × source × count, with consent | `MomentRepository` |
| Raw IBI/EDA/motion, windows, baseline | Phone | **never** | `SensorRepository` |
| Tokens, settings | Phone (encrypted DataStore) | tokens in the auth header only | `SessionRepository`, `SettingsRepository` |

The complete outbound allowlist (D-045), enforced by `OutboundDataAllowlistTest` in `:core:data`:

| Call | Sends |
| --- | --- |
| `POST /patient/link` | body `code` |
| `POST /patient/token/refresh` | body `refreshToken` |
| `GET /patient/config`, `GET /patient/tasks`, `DELETE /patient` | nothing (auth header only) |
| `POST /patient/tasks/{taskId}/completions` | path `taskId`; body `id`, `date`, `note` |
| `PUT /patient/moment-stats/{weekStart}` | path `weekStart`; body `buckets[].{date, partOfDay, source, count}` |
| `PUT /patient/sessions/{sessionId}/shared-note` | path `sessionId`; body `cycleId`, `sections[].{key, title, text}`, `items[].{kind, label}` |

The test reads the byte code of every `pl.thelpy` class on the `:core:data` test classpath, lists each Retrofit method
with every path/query/header/body field, and compares it with this list. It also fails when a class outside
`:core:network` references raw HTTP types (`OkHttpClient`, `Request.Builder`, `URL`, `HttpURLConnection`, `Socket`).
**A new endpoint or field fails the build until it is added to the allowlist deliberately** (and to the contract, via
team review). The only other way data leaves the phone is the debug-build-only, user-initiated CSV export of sensor
windows (`core/sensing/README.md`).

Other privacy and security guards (all in the gate unless noted):

| Guard | Where | Checks |
| --- | --- | --- |
| `NoNetworkDependencyTest` | `:core:data` | Rating, notes (except the share sender), moment and sensor repositories receive no network-capable type |
| `ForbiddenDependenciesTest` | `:app` (`testMockDebugUnitTest`, `testRemoteDebugUnitTest`) | Resolved runtime graph: no analytics, crash reporting, ML or Play Services except `play-services-wearable` (+ `-base`, `-basement`, `-tasks`) |
| `MergedManifestTest` | `:app` (debug variants and `remoteReleaseCheck`) | Exported components, permission allowlist, no backup / device transfer / cleartext |
| `ReleaseHasNoDebugExportTest`, `DebugExportReleaseGuardTest`, `DebugMenuNotInReleaseTest`, `LoggingTreesTest` | `:app` | Debug export, debug menu and Timber tree absent from release |
| `checkRemoteReleaseCheckR8Output` | `:app:checkReleaseBuild` | No debug/mock source or OkHttp logging, Timber `DebugTree`, Compose tooling in the release dex |
| `NoErrorColorTest` | `:core:designsystem` | Stress data never renders in the error colour ("stress is information, not an alarm") |
| `SecureScreenTest` | `:core:designsystem` | `FLAG_SECURE` ref-counting; applied on P11–P14, P16–P18, P24–P27 |
| detekt | all modules | No `Log.*`, `print`, `GlobalScope`, clock-less `now()` |

The full audit with evidence per rule is `docs/agent/reports/PRIVACY_AUDIT.md`.

Storage security: Room runs on SQLCipher with a random 32-byte key wrapped by an Android Keystore key
(`core/database/README.md`); session and settings DataStore files are AES-256-GCM encrypted through `CryptoProvider`.
`allowBackup="false"` and data-extraction rules exclude everything. App lock: `BiometricPrompt` with
`BIOMETRIC_WEAK | DEVICE_CREDENTIAL`, re-lock after 5 minutes in the background. Delete-all (P31) calls
`DELETE /patient` first and erases nothing locally if that fails (the patient can still wipe only the phone); every
`LocalDataEraser` (database, DataStore, WorkManager, reminders, debug CSV) then runs.

## 3. Offline-first data flow and sync

```
Screen ◄── StateFlow<UiState> ── ViewModel ◄── Flow<domain> ── Repository (:core:data) ◄── Room Flow
                                     │ events                       │ refresh()            ▲
                                     └────────────► Repository ─────┼──► Retrofit ─────────┘ (writes the cache)
                                                                    └──► outbox rows (PENDING) ──► SyncWorker
```

- Screens observe Room `Flow`s through repositories; the network only refreshes Room. Once a config is cached, the
  app works offline (the help screen also has a bundled helpline list for the very first start).
- **Uploads use an outbox:** a task completion or a moment bucket is written to Room as `SyncState.PENDING`, then
  `SyncRequester.requestSync()` enqueues the unique `SyncWorker` (network required, exponential backoff,
  `APPEND_OR_REPLACE`). The uploaders (`TaskCompletionUploader`, `MomentStatsUploader` in `core/data/.../sync/`)
  mark rows `SYNCED`; permanent 4xx failures are dropped; a bucket is marked synced only if its count did not change
  during the upload. Moment buckets upload only with the "Liczniki momentów" consent.
- The shared note is not queued: it is sent directly from the P25 sheet (`RemoteSharedNoteSender`), and the server
  rejects it outside session day (409).
- Background work (`core/data/.../work/WorkScheduler.kt`): `ConfigRefreshWorker` periodic 6 h plus a one-off on app
  start (not expedited: API 30 would need a foreground notification); `SyncWorker` as above; `DetectionWorker`
  unique one-off after each stored sensor batch; `BaselineWorker` and `RetentionWorker` periodic 24 h with
  device-idle. Reminders use one inexact `AlarmManager` alarm (no exact alarms).
- Auth: access token in the `Authorization` header; refresh is single-flight in the outermost OkHttp interceptor; a
  rejected refresh clears tokens and the session becomes `Expired` (P03 with a banner, local data kept).
- Errors: repositories return `Result<T>` or throw `AppError` subclasses mapped from HTTP/IO; the UI maps error codes
  to Polish messages in `strings.xml`.
- Time: everything reads the injected `java.time.Clock`; business dates use `Europe/Warsaw`
  (`SessionCalendar` in `:core:common`: a cycle is `[previous session start, next session start)`).

## 4. Sensing and the watch

```
Galaxy Watch (:wear, M9)                          Phone
  /thelpy/sensor-batch  ── Wear Data Layer ──►  WearSensorListenerService (:core:sensors, remote flavor)
  /thelpy/moment-mark                              │ WatchMessageCodec (JSON) → WearSensorSource
  ◄── /thelpy/ack {batchId} (after storing)        ▼
                                              SensorBatchSink = SensorRepository (:core:data)
                                                │ consent "Dane z czujników"? idempotent by batchId → Room raw samples
                                                ▼
                                              DetectionWorker → DetectionOrchestrator
                                                │ SignalPipeline + StressDetector (:core:sensing, pure JVM)
                                                ▼
                                              moments (Room) → rate limiting, quiet hours → notification "Opisz teraz"
```

- `SensorDataSource` (`batches`, `marks`, `connection`) is bound per flavor: `WearSensorSource` in `remote`,
  `SimulatedSensorSource` (scenarios `calm-day`, `three-moments`, `bus-run`) in `mock`. Features read the connection
  through `WatchRepository`, never from the source.
- The pipeline (`:core:sensing`) is deterministic, with explicit thresholds and no AI/ML: IBI cleaning → 60 s windows
  every 30 s → baseline (median + scaled MAD) → `NaiveStressDetector` (≥ 2 consecutive valid windows with low RMSSD and
  high HR). Details, parameters and the golden-vector format: `core/sensing/README.md`.
- Policy lives in `:core:data`, not in the detector: no automatic moments during the learning period (`learningPeriodDays` from config,
  counted from the first window), no new moment within 30 min of another one, daily prompt limit, quiet hours (saved silently), "only record" mode, and nothing
  stored or detected without the sensor-data consent. Raw samples are kept 7 days (`RetentionWorker`).
- The receiver only works between apps with the **same applicationId (`pl.thelpy.app`) and signing certificate**, so
  only the `remote` flavor talks to a watch; the watch app must advertise the capability `thelpy_watch`. Requirements
  for the team's watch app: `docs/CONTRIBUTING.md`.

## 5. Navigation, DI and testing seams

- Navigation Compose with type-safe `@Serializable` routes in `pl.thelpy.feature.<x>.navigation`. Root decision
  (onboarding / setup / main) in `ThelpyAppViewModel`; tabs come from config widgets. Deep links `thelpy://help`,
  `rating`, `moment/{id}`, `task/{id}` (not `BROWSABLE`). See `docs/agent/NAVIGATION.md`.
- Hilt everywhere; each core module owns its `@Module`. `:app` provides `@BaseUrl`, the `Clock` (replaced by
  `DebugClock` in debug builds through `@ClockOverride`) and the flavor bindings (OkHttp `@AppInterceptors`, sensor
  source, `DebugControls`).
- Tests run on the JVM only: Robolectric for Android code, Roborazzi for screenshots, Compose UI tests for flows,
  in-memory Room (`InMemoryDatabaseFactory`), `FakeCryptoProvider`, `TestClock`, fakes in `:core:testing`. Hilt tests
  replace Keystore crypto, SQLCipher and WorkManager with the `@TestInstallIn` modules from `:core:testing`.
