# Progress

Single source of truth for task status. Statuses: `todo`, `in_progress`, `done`, `blocked`, `skipped`.
Tags go at the start of the Summary column: `needs-human: <what>` (on `done` tasks — still satisfies dependencies),
`attempt N`, stash names. Every task in PLAN.md has exactly one row here, in PLAN order.
Update this file in the last commit of every task.

| Task | Title | Status | Date | Summary / files / follow-ups |
| --- | --- | --- | --- | --- |
| T-001 | Gradle project skeleton | done | 2026-10-20 | `settings.gradle.kts` (pluginManagement + `includeBuild("build-logic")`, repos with Google content filter, FAIL_ON_PROJECT_REPOS), root `build.gradle.kts` (all plugins `apply false`), `gradle/libs.versions.toml` (SPEC §2.3 + build-logic plugin artifacts), `build-logic/settings.gradle.kts`, `gradle.properties`, `.editorconfig`, `.gitignore` extended. Versions in D-004 (AGP 8 line, no alpha). Follow-ups: T-002 needs `-Xskip-metadata-version-check` in build-logic for Roborazzi; T-005 detekt 1.23.8 type-resolution caveat (D-004). |
| T-002 | Convention plugins | done | 2026-10-20 | `build-logic/convention`: 8 plugins from SPEC §2.2 (`thelpy.android.application` with `backend` flavors mock/remote + lint checkDependencies, `.library`, `.library.compose`, `.feature`, `.hilt`, `.room`, `.test`, `thelpy.jvm.library` JUnit 5); shared config in `pl/thelpy/convention/` (SDK 36/min 30, JDK 21 toolchain, target 17, Robolectric resources + JVM args, Compose BOM + ui-test-manifest). Verified on throwaway modules (deps, Robolectric+Roborazzi record into `src/test/screenshots`, both flavors assemble), then removed. Gate: `:build-logic:convention:check` appended. D-005. Follow-ups: T-004 BuildConfig/BASE_URL; `createComposeRule` v1 is deprecated in Compose 1.11 (use `junit4.v2.createComposeRule` in T-008). |
| T-003 | Module skeleton | done | 2026-10-20 | 20 modules from SPEC §2.1 included in `settings.gradle.kts` (`:wear` reserved as commented include); per-module `build.gradle.kts` with namespace + project deps per CLAUDE.md, `internal object Placeholder` in each package, `app/src/main/AndroidManifest.xml` baseline (libraries need none: namespace from DSL). All 8 convention plugins applied (`.room` in `:core:database`, `.library.compose` in `:core:designsystem`, `.feature` in features, `.jvm.library` in JVM modules). `docs/agent/MODULES.md` hand-written. `./gradlew assemble` green; `assembleDebug` appended to gate. Follow-ups: T-004 manifest/BuildConfig; T-006 boundary check reads MODULES.md rules. |
| T-004 | Flavors, BuildConfig, manifest baseline | done | 2026-10-20 | Flavor labels via `resValue app_name` + release R8/shrink in `AndroidApplicationConventionPlugin`; `app/build.gradle.kts`: `BASE_URL` per variant through `androidComponents.onVariants` (lazy `thelpy.baseUrl`), `validateRemoteReleaseBaseUrl` (HTTPS + trailing slash) wired into `preRemoteReleaseBuild`; manifest (allowBackup=false, data extraction + full-backup rules excluding all, cleartext off, network security config main=HTTPS only, `src/debug` override for 10.0.2.2/localhost); `ThelpyApplication` (@HiltAndroidApp), `MainActivity : FragmentActivity` (edge-to-edge, empty Compose root); `proguard-rules.pro` placeholder; `BuildConfigTest`. Gate: `testMockDebugUnitTest`, `:app:testRemoteDebugUnitTest` appended. D-006. Verified `assembleRemoteRelease` fails at execution without property, succeeds with `-Pthelpy.baseUrl=https://example.invalid/`. |
| T-005 | Static analysis | done | 2026-10-20 | Root Spotless (ktlint 1.8.0, `.kt` + `.gradle.kts` under app/core/feature/build-logic, LF) + `.gitattributes` (eol=lf); `configureDetekt()` in build-logic applied by app/library/jvm plugins: `config/detekt/detekt.yml` (ForbiddenImport Log/GlobalScope, ForbiddenMethodCall `Instant.now()`/`LocalDate.now()`/`Log.*`/print, Compose-friendly overrides), compose-rules plugin, `build/` sources excluded, detekt classpath pinned to Kotlin 2.0.21; `configureThelpyLint()` + `config/lint/lint.xml` (Security + Accessibility = error, no baseline, version checks off); Kover in features (ViewModels filter), `:core:data`, `:core:sensing`. Verified locally: detekt flags `Log.d`, qualified `Log.i`, `Instant.now()`, `LocalDate.now()`, GlobalScope, Compose rules (not `now(clock)`); lint fails on ContentDescription + WorldReadableFiles; samples removed. Gate: spotlessCheck, JVM `detektMain` ×4, `detektDebug`, `:app:detektMockDebug`/`detektRemoteDebug`, `lintMockDebug`. D-007. |
| T-006 | Module boundary check | done | 2026-10-20 | Root plugin `thelpy.module.boundaries` (`ModuleBoundariesConventionPlugin`) registers `:checkModuleBoundaries` (config-cache safe: edges collected into string inputs, report `build/reports/module-boundaries.txt`) and makes every module's `check` depend on it. Rule engine `pl/thelpy/convention/boundaries/ModuleBoundaries.kt`: `THELPY_MODULE_RULES` (CLAUDE.md graph), production-config filter, JVM→Android guard, unknown-module = violation. 10 JUnit 5 tests in build-logic (run by `:build-logic:convention:check`). Verified end-to-end with injected feature→feature and JVM→Android edges (reported; `testImplementation` ignored). Gate: `checkModuleBoundaries` appended. D-008. Follow-up: `:wear` needs a rule when the team adds it. |
| T-007 | verify.sh and CI | done | 2026-10-20 | Gate lists filled with real task names, bootstrap `help` removed: full adds `testDebugUnitTest`, `:core:{model,common,testing-jvm,sensing}:test`, `verifyRoborazziDebug`, `verifyRoborazziMockDebug`, `assembleMockDebug`, `assembleRemoteDebug` (kept earlier entries); fast = spotlessCheck + unit tests. `.github/workflows/android.yml` (ubuntu, Temurin 21, setup-android, setup-gradle cache, `bash ./scripts/verify.sh`, upload mockDebug APK + Roborazzi outputs/test reports on failure). actionlint not installed → reviewed manually + YAML parsed. Full and `--fast` exit 0 locally. Note: harness `verify=130` after T-006 was an interrupted run (log cut mid-`spotlessKotlin`); HEAD f9deb3a re-verified green. D-009. |
| T-008 | Testing infrastructure | done | 2026-10-20 | needs-human: B-005 baselines recorded on Windows (check CI on Linux). `:core:testing-jvm`: `TestClock` (shared-state `withZone`, DST-tested), `WARSAW`, deterministic `syntheticSignal { stress/motion/artefacts/gap }` (IBI/EDA/motion sample types mirroring SPEC §10.1). `:core:testing`: `MainDispatcherRule`, Roborazzi helpers `captureLight/Dark/Font2x/AllVariants` (412×915 dp, `<name>_<variant>.png`), `fakes/CallRecorder`, shared `src/main/resources/robolectric.properties` (sdk 36, NATIVE), `api` test libs incl. `hilt-android-testing`. `thelpy.android.test` now adds `testImplementation(project(":core:testing"))`. Samples: `SampleViewModelTest`, `ScreenshotsTest`, `RobolectricConfigTest`, `:app` `AppScreenshotTest` + `HiltTestSetupTest` (HiltTestApplication template). Gate already had the Roborazzi tasks (T-007); nothing appended. D-010. |
| T-009 | App shell | done | 2026-10-20 | `ThelpyApp` (root composable) → `ThelpyNavHost` with type-safe placeholder `ShellPlaceholderRoute` (kotlin.serialization plugin in `:app`); `MainActivity` calls `installSplashScreen()` (core-splashscreen 1.2.0) with launch theme `Theme.Thelpy.Starting`, splash + window background = `@color/thelpy_background` (SPEC §3.1 `background`, light/night); `ThelpyApplication.onCreate` → `plantLoggingTrees(BuildConfig.DEBUG)` (Timber DebugTree in debug only). Tests: `AppLaunchSmokeTest` (Hilt + `createAndroidComposeRule<MainActivity>`, launch + recreate), `LoggingTreesTest`. D-011. Follow-ups: T-012 wraps `ThelpyApp` in `ThelpyTheme` and keeps `thelpy_background` in sync; T-030 replaces the placeholder route; `AppScreenshotTest` sample still to be replaced. |
| T-010 | Contract v0 | done | 2026-10-20 | `contracts/openapi.yaml` (OpenAPI 3.0.3, server `/api/v1`, 8 operations of SPEC §8, bearer auth except link/refresh, Problem `application/problem+json` for every listed error + shared `Unauthorized`/`default` responses, enums as named schemas, P-27 examples incl. unknown widget `MEDITATION_V2`) + `contracts/README.md` (owner shared, PR review mobile + backend). `:core:network` applies the openapi-generator plugin with `openApiValidate` (recommend on); `:core:network:openApiValidate` appended to the gate; verified it fails on a broken `$ref`. Dry-run `kotlin`/`jvm-retrofit2` generation succeeded (scratch only). B-001 updated. D-012. Follow-up T-022: generated models use `@Contextual` UUID/LocalDate/enums → register serializers or map `format: uuid` to String. |
| T-011 | Colors and typography | done | 2026-10-20 | Color tokens light/dark, Figtree variable font (+ OFL.txt), typography, tokens sheet + screenshots, all Material color slots mapped to Thelpy tokens (test). D-013. Commit fe599cc. Parallel run (D-017); baselines recorded on Windows (B-005). |
| T-012 | Theme, shapes, spacing | done | 2026-10-20 | `ThelpyTheme(darkTheme)` + `ThelpyTheme.colors/typography/spacing/shapes/sizes`, `ThelpySpacing`/`ThelpyShapes`/`ThelpySizes`, `rememberReducedMotion()`, tokens sheet extended, `ThelpyApp` wrapped in theme. D-014. Commit ac61a41. |
| T-013 | Components A — actions and navigation | done | 2026-10-20 | `ThelpyButton` (variants/sizes, loading with static arc under reduced motion), `HelpButton`, `TakeToSessionButton`, `ThelpyTopBar`, `ThelpyBottomBar`+`NavItem`, `StepDots`, `ThelpyIcons`; screenshots light/dark/font2x. D-022. Commit a542ab7. |
| T-014 | Components B — input | done | 2026-10-20 | `EmotionChip`, `EmotionGroup`(+Layout), `FaceScale`, `CodeInput`(+`sanitizeCode`), `ToggleRow`, `NoteSection`+`NoteItem`. D-022. Commit 971feae. |
| T-015 | Components C — content | done | 2026-10-20 | `WidgetCard`, `SessionCard`, `MomentCard`, `TaskItem`, `HelplineRow`, `EmptyState`+`LeafIllustration`, `ThelpyBanner`, `ThelpySnackbarHost`, `ThelpyBottomSheet`; `NoErrorColorTest` guards stress-is-not-alarm. D-023. Commit 726bdae. |
| T-016 | Components D — data viz | done | 2026-10-20 | `TensionChart` (Canvas, axis/compact), `MoodHistory`+`DayMood` (week/month), one summarising content description each. D-023. Commit ffe331a. |
| T-017 | Design system catalog | done | 2026-10-20 | Component branches merged + consolidated (one `ThelpyIcons`, `ThelpyButton` everywhere, single `ds_face_*` set, all DS strings `ds_`-prefixed, commit 15977d9); `ThelpyCatalog.entries` + `:app` debug `DebugMenuActivity` (own debug launcher "Thelpy · debug") → catalog → component page. D-024. Commit efdc348; merged f6e08b8, gate green. |
| T-020 | Domain models | done | 2026-10-20 | Domain models (SPEC §7.2, §10.1) in `:core:model`: config/widgets (`WidgetType.fromWire`), feelings keys, rating, tasks, moments (`MomentBucket`), `PartOfDay.of`, watch messages (`WatchPaths`, `SensorBatchAck`, `WatchConnection`). D-015. Commit 7eaf032. |
| T-021 | Common utilities | done | 2026-10-20 | `:core:common`: `@IoDispatcher`/`@DefaultDispatcher`, `AppError` + `toAppError()`/`appResultOf`, Warsaw clock helpers, `weekStart`, `SessionCalendar`/`Cycle`; new lib `javax.inject` (api). D-016. Commit e253fe5; merged at 02e0d80, gate green. |
| T-022 | Network layer and code generation | done | 2026-10-20 | `:core:network`: openapi-generator DTOs + API interfaces (generated into build/), hand-built Retrofit/OkHttp, `AuthTokenStore` interface, single-flight token refresh, `AuthEvents.sessionExpired`, Problem JSON → `AppError`. MockWebServer tests. OkHttp 5.4.0 (5.5.0 needs compileSdk 37). D-020. Commit 6214aef. |
| T-023 | MockInterceptor and fixtures | done | 2026-10-20 | `:app/src/mock` MockInterceptor + P-27 fixtures (`<name>.<status>.json`, scenarios incl. `session-day`, `server-error`), `K7M4QX`→200, `EXP123`→410; strict-decode test over every fixture × 5 clocks (both DST changes). Contract unchanged and now frozen (B-001). D-021. Commit 8218d19; merged fef8754, gate green. |
| T-024 | DataStore and crypto | done | 2026-10-20 | `:core:datastore`: encrypted session + settings JSON documents on Okio storage, `KeystoreCryptoProvider` (AES-256-GCM, version+IV+ciphertext), undecryptable file → signed-out defaults; lib `datastore-core-okio`. D-025. Commit c018b8d. |
| T-025 | Room database | done | 2026-10-20 | `:core:database`: Room schema v1 (exported in `core/database/schemas/`), DAOs, `DatabaseFactory` (SQLCipher-ready seam). D-025. Commit 8e5e9c3. |
| T-026 | Repositories | done | 2026-10-20 | `:core:data` repositories (Session, Settings, Config, Helpline, Rating, Task, Notes, Moment, Sensor, Watch), outbox uploaders, `AuthTokenStore` impl, fakes + P-27 `TestData` in `:core:testing`; `AppSettings`/`Consents`/notes models moved to `:core:model`. D-026. Commit 30128be. |
| T-027 | Workers | done | 2026-10-20 | WorkManager workers + `WorkScheduler` (outbox upload, config/tasks refresh, retention), no expedited work (API 30), hilt-work. D-026. Commit 2dd038e; merged ff60307, gate green. |
| T-028 | Debug menu | todo | | |
| T-030 | Navigation | todo | | |
| T-031 | Onboarding P01–P05 | todo | | |
| T-032 | Today P10 and P20 | todo | | |
| T-033 | Rating flow P11–P13 | todo | | |
| T-034 | Help P28 | todo | | |
| T-035a | Moments PoC — simulated pipeline | todo | | |
| T-035b | Moments PoC — screens P16 and P17 | todo | | |
| T-036 | PoC UI flows | todo | | |
| M3-GATE | PoC report | todo | | |
| T-040 | Remote flavor wiring | todo | | |
| T-041 | Homework P21–P22 | todo | | |
| T-042 | Notifications and reminders | todo | | |
| T-043 | Onboarding P06–P09 | todo | | |
| T-044 | Rating history P14 | todo | | |
| T-045 | Session expiry | todo | | |
| T-050 | Notes P24 | todo | | |
| T-051 | Take to session | todo | | |
| T-052 | Session day and sharing | todo | | |
| T-053 | Archive P26 and preview P27 | todo | | |
| T-054 | Session-day edge cases | todo | | |
| T-060 | Signal pipeline | done | 2026-10-20 | `:core:sensing` IBI cleaning (status≠0 dropped, jump rejection with reference reset) and epoch-aligned 60 s windows (HRV/HR/EDA/motion, accepted ratio); `SensorWindow`/`Baseline`/`MomentCandidate` in `:core:model`; synthetic converters in `:core:testing-jvm`. 20 tests. D-018. Commit 4f92952. |
| T-061 | Detector interface, naive detector, golden tests | done | 2026-10-20 | `StressDetector` interface, `NaiveStressDetector` (median + k·1.4826·MAD, explicit thresholds, no ML), golden runner + 2 deterministic vectors, `core/sensing/README.md`, `.github/CODEOWNERS`. D-019; thresholds need tuning (B-006). Commit babd7e7; merged f92ce94, gate green. |
| T-062 | Wear data receiver | todo | | |
| T-063 | Detection orchestration and moment notifications | todo | | |
| T-064 | Moment detail, settings, buckets | todo | | |
| T-065 | Debug CSV export | todo | | |
| T-066 | Baseline and retention scheduling | todo | | |
| T-070 | Encrypted database | todo | | |
| T-071 | App lock | todo | | |
| T-072 | Privacy hardening | todo | | |
| T-073 | Settings P29–P31 | todo | | |
| T-074 | Therapy ended P32 | todo | | |
| T-075 | Privacy audit | todo | | |
| M7-GATE | Feature freeze | todo | | |
| T-080 | QR scanning P04 | todo | | |
| T-081 | Accessibility pass | todo | | |
| T-082 | Dark mode pass | todo | | |
| T-083 | Release build quality | todo | | |
| T-084 | Developer docs | todo | | |
| M8-GATE | MVP report | todo | | |

## Notes

- (iteration notes, stashes, orphaned work)
