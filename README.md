# Thelpy — Android client

Native Android app (Kotlin, Jetpack Compose) for psychotherapy patients between sessions. It pairs with a Samsung
Galaxy Watch 8/9, keeps all private data on the phone and talks to the Spring Boot backend through the shared
OpenAPI contract in [`contracts/openapi.yaml`](contracts/README.md).

This README is for developers on the team. Deeper reading:

| Document | What it covers |
| --- | --- |
| [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) | Modules and the boundary rule, data ownership and privacy, offline-first sync, sensing and the watch |
| [`docs/CONTRIBUTING.md`](docs/CONTRIBUTING.md) | Day-to-day workflow, adding a screen or feature, team workflow for `:core:sensing` and `:wear` |
| [`docs/agent/SPEC.md`](docs/agent/SPEC.md) | Product spec: design tokens, components, screens, data model, API, fixtures (source of truth) |
| [`docs/agent/NAVIGATION.md`](docs/agent/NAVIGATION.md), [`docs/agent/MODULES.md`](docs/agent/MODULES.md) | Routes and graphs; module table |
| [`docs/agent/DECISIONS.md`](docs/agent/DECISIONS.md), [`docs/agent/BLOCKERS.md`](docs/agent/BLOCKERS.md) | Decisions taken during the build (`D-0xx`), things that need a human (`B-0xx`) |
| [`contracts/README.md`](contracts/README.md), [`core/database/README.md`](core/database/README.md), [`core/sensing/README.md`](core/sensing/README.md) | Contract rules and Prism; encrypted database; sensing pipeline and golden vectors |
| [`CLAUDE.md`](CLAUDE.md), [`AGENT_README.md`](AGENT_README.md) | Rules and harness of the autonomous build agent (the hard rules apply to humans too) |

Developer docs are in English; every user-facing string is Polish and lives in `strings.xml`.

## 1. Setup

| Tool | Version / note |
| --- | --- |
| JDK | **21** (Gradle runs on it and the Java/Kotlin toolchain is 21; bytecode targets 17). No toolchain auto-download is configured, so a JDK 21 must be installed and found by Gradle (`JAVA_HOME` or a standard install location). |
| Android SDK | Platform **36** (`compileSdk = targetSdk = 36`, `minSdk = 30`) and current build-tools. Set `ANDROID_HOME` or `sdk.dir` in `local.properties` (never committed). |
| Gradle | Use the committed wrapper (`./gradlew`, Gradle 8.14.6). Do not install or upgrade Gradle by hand. |
| Android Studio | Any version that supports AGP 8.13. **Settings → Build, Execution, Deployment → Build Tools → Gradle → Gradle JDK = a JDK 21** (the bundled JBR 21 or `JAVA_HOME`). |
| Node.js / npm | Optional, only for the Prism mock server (`scripts/mock-server.sh`). |
| Device / emulator | Optional. All tests run on the JVM (Robolectric + Roborazzi); no emulator is needed for the gate. |

```bash
# Git Bash on Windows, adjust the paths:
export JAVA_HOME="/c/Program Files/Java/jdk-21"
export ANDROID_HOME="$LOCALAPPDATA/Android/Sdk"
# macOS / Linux: export JAVA_HOME=$(/usr/libexec/java_home -v 21)  ·  export ANDROID_HOME=$HOME/Android/Sdk

./gradlew assembleMockDebug          # first build: downloads Gradle and dependencies
```

Toolchain versions and why they are pinned (AGP 8.13 line, Kotlin 2.3, Hilt 2.58, no alpha tooling) are in
`gradle/libs.versions.toml` and DECISIONS **D-004**. Gradle runs with configuration cache, build cache and parallel
execution on (`gradle.properties`).

## 2. Build variants

One flavor dimension `backend` (only in `:app`; library modules are unflavored) × three build types:

| Variant | applicationId | Backend (`BuildConfig.BASE_URL`) | Notes |
| --- | --- | --- | --- |
| `mockDebug` | `pl.thelpy.app.mock` | fixed `https://mock.thelpy.local/`, answered locally by `MockInterceptor` | **Default dev target.** Simulated watch, debug menu. Label "Thelpy Mock". |
| `remoteDebug` | `pl.thelpy.app` | `-Pthelpy.baseUrl`, default `http://10.0.2.2:4010/` (Prism on the emulator host) | Real network and real watch (Wear Data Layer). Cleartext allowed for `10.0.2.2` and `localhost` in debug builds only. |
| `remoteRelease` | `pl.thelpy.app` | **required** `-Pthelpy.baseUrl=https://…/` (HTTPS, trailing slash) | R8 full mode + resource shrinking. `validateRemoteReleaseBaseUrl` fails the build otherwise (checked at execution time, never during configuration, D-006). |
| `remoteReleaseCheck` | `pl.thelpy.app` | fixed `https://example.invalid/` | Check-only copy of `release` (same R8/shrink rules), **never signed, not installable**. Exists so the gate can check the release build without properties (D-047). |
| `mockRelease` | `pl.thelpy.app.mock` | mock | Exists but is never shipped. `mockReleaseCheck` is disabled. |

Gradle properties (pass with `-P…` or put them in `~/.gradle/gradle.properties`, never in the repo):

| Property | Used by |
| --- | --- |
| `thelpy.baseUrl` | `remoteDebug` (optional override), `remoteRelease` (required, HTTPS) |
| `thelpy.signing.storeFile`, `thelpy.signing.storePassword`, `thelpy.signing.keyAlias`, `thelpy.signing.keyPassword` | Release signing. All four or none (a partial set fails configuration). Without them `remoteRelease` is built unsigned. |
| `thelpy.versionCode` | Optional CI override; by default `versionCode` is derived from `versionName` in `app/build.gradle.kts` (`major*10000 + minor*100 + patch`). |
| `thelpy.prismUrl` | Enables `PrismSmokeTest` in `:core:network` (set by `scripts/mock-server.sh --smoke`). |

```bash
./gradlew assembleMockDebug                     # APK: app/build/outputs/apk/mock/debug/
./gradlew installMockDebug                      # on a connected device/emulator
./gradlew installRemoteDebug -Pthelpy.baseUrl=http://localhost:4010/
./gradlew assembleRemoteRelease -Pthelpy.baseUrl=https://api.example.org/ \
  -Pthelpy.signing.storeFile=/path/outside/repo/release.jks -Pthelpy.signing.storePassword=… \
  -Pthelpy.signing.keyAlias=… -Pthelpy.signing.keyPassword=…
```

A shipped `remoteRelease` build must archive `app/build/outputs/mapping/remoteRelease/` to deobfuscate stack traces.

## 3. Running the mock build

`mockDebug` needs no server. Install it and open **Thelpy Mock**:

1. Onboarding P01–P05: link with code **`K7M4QX`** (shown as `K7M-4QX`). `EXP123` answers `410` (expired), any
   other code `404`. P06–P09 (watch, consents, app lock, learning period) follow; then Dziś.
2. Persona **P-27** with therapist "Marta Wiśniewska", sessions every Thursday 17:00 (SPEC §9.2). Fixtures live in
   `app/src/mock/assets/api/<scenario>/` with date placeholders (`{{today}}`, `{{nextSessionAt}}`, …) resolved with the
   app clock; a strict-decoding test (`FixtureContractTest`) keeps them in line with the contract.

### Debug menu

Debug builds install two extra launcher entries: **"Thelpy · debug"** (debug menu, `DebugMenuActivity`) and
**"Thelpy · eksport CSV"** (sensor-window export, see `core/sensing/README.md`). There is no long-press entry on
Dziś; the menu is only reachable from its launcher icon (D-024). Sections:

| Section | Controls | Flavor |
| --- | --- | --- |
| Backend (mock) | Scenario, response latency (0 / 300 / 1500 ms), forced error (none / HTTP 500 / offline) | mock only |
| Zegarek (symulator) | "Zegarek połączony" toggle; play a sensor scenario `calm-day` (no moment), `three-moments` (3 moments), `bus-run` (motion, no moment) at accelerated time ending now; stop | mock only |
| Zegar aplikacji | −1 dzień, +1 godz., +1 dzień, "Czwartek 16:30" (this or next Thursday, just before the session), "Czas systemowy" (reset) | mock and remote debug |
| Dane na telefonie | "Symuluj moment", "Wypełnij przykładowymi danymi" (seed of SPEC §9.2), "Wyczyść dane" | mock and remote debug |
| Katalog komponentów | Every design-system component in every state | mock and remote debug |

Mock scenarios (directory names under `app/src/mock/assets/api/`, missing files fall back to `default/`):
`default`, `single-widget` (only the rating widget, no bottom bar), `session-day` (session today 17:00),
`therapy-ended`, `empty-tasks`, `server-error` (every call 500), `expired-code` (the valid code answers 410 too),
`session-expired` (everything except linking answers 401, so the app shows P03 with the expiry banner).
A scenario applies to the next request; the config is refetched on app start and after linking, so force-stop and
reopen the app after switching.

The **debug clock** (`DebugClock`, debug builds only) shifts "now" for the whole app, fixtures included, and is
persisted across restarts. Production code always reads time through the injected `java.time.Clock`, which is what
makes this work (never call `Instant.now()` / `LocalDate.now()` without it; detekt rejects it).

### Demo build (ZPI Day recording, D-103)

A release build for recording the demo with the real watch, without a backend:

```bash
./gradlew :wear:installSamsungRelease -Pthelpy.demo=true   # watch (needs wear/libs/*.aar)
./gradlew :app:installMockRelease -Pthelpy.demo=true       # phone
```

`-Pthelpy.demo=true` turns `mockRelease` into the demo: minified release UI (no debug menu, label "Thelpy", app icon),
the mock backend (link with `K7M-4QX`), the real Galaxy Watch (applicationId `pl.thelpy.app`), no `FLAG_SECURE` so the
screen can be recorded, and four weeks of sample ratings, moments and a note on the first start (only on a phone
without ratings or moments of its own). Both release builds
are signed with the debug key, so build phone and watch on the same machine (`./scripts/check-signing.sh`). A demo
build is never shipped; without the property every build is unchanged. Before recording: Health Sensor developer mode
on the watch, and turn the app lock off in Profil if the prompt should not appear.

## 4. Running against Prism or a backend

```bash
./scripts/mock-server.sh                 # Prism 5.14.2 on 127.0.0.1:4010 (needs npx), Ctrl+C stops
./gradlew installRemoteDebug             # emulator: default BASE_URL http://10.0.2.2:4010/
adb reverse tcp:4010 tcp:4010            # physical device instead:
./gradlew installRemoteDebug -Pthelpy.baseUrl=http://localhost:4010/
./scripts/mock-server.sh --smoke         # start Prism, run PrismSmokeTest (link, config, tasks decode), stop
```

Prism serves the contract examples; any code that matches the schema links (use `K7M4QX`). Against a real backend
pass its origin: `-Pthelpy.baseUrl=https://host/` (the backend serves the contract paths from the root, D-096). Only `10.0.2.2` and `localhost` may be cleartext, and only in debug builds. Without a cached config and
without a reachable server, Dziś shows the connection error with "Spróbuj ponownie".

remoteDebug logs every API call (request, response or failure, pretty JSON, tokens and link code masked) to Logcat:
`adb logcat -s ThelpyApi` (D-098). Mock and release builds do not log network traffic.

## 5. Quality gate

`./scripts/verify.sh` is the single gate for humans, CI and the agent. Run it before every commit; HEAD must stay
green. The script is committed without the executable bit, so call it through `bash` where that matters (CI does):

```bash
bash ./scripts/verify.sh               # full gate: the tasks in scripts/verify-tasks.txt
bash ./scripts/verify.sh --fast        # inner loop: scripts/verify-tasks-fast.txt (spotless + unit tests)
bash ./scripts/verify.sh --fast :core:data:testDebugUnitTest   # fast list + extra tasks
./gradlew spotlessApply                # fix formatting before running the gate
```

It runs `./gradlew --continue --build-cache <tasks>`. `--fast` always runs the same fixed list; unchanged modules
are skipped by Gradle's up-to-date checks and the build cache. What the full gate runs:

| Task(s) | Checks |
| --- | --- |
| `:build-logic:convention:check` | Unit tests of the convention plugins (boundary rules, R8 mapping parser, APK size) |
| `spotlessCheck` | ktlint formatting (Kotlin + Gradle Kotlin DSL) over `app/`, `core/`, `feature/`, `build-logic/` and the root scripts; LF line endings |
| `:core:{model,common,sensing,testing-jvm}:detektMain`, `detektDebug`, `:app:detektMockDebug`, `:app:detektRemoteDebug` | detekt with type resolution (`config/detekt/detekt.yml`: no `Log.*`, `print`, `GlobalScope`, `Instant.now()`/`LocalDate.now()`, API-34 `ofInstant`) |
| `lintMockDebug` | Android lint of `:app` with `checkDependencies = true`, so it covers the library modules (`config/lint/lint.xml`) |
| `checkModuleBoundaries` | Production project dependencies against the module graph (report: `build/reports/module-boundaries.txt`) |
| `testDebugUnitTest`, `testMockDebugUnitTest`, `:app:testRemoteDebugUnitTest`, `:core:{model,common,testing-jvm,sensing}:test` | Unit, Robolectric, Compose UI flow and privacy tests (Android libraries, `:app` both flavors, JVM modules) |
| `verifyRoborazziDebug`, `verifyRoborazziMockDebug` | Screenshot comparison against the committed baselines (libraries, `:app` mock) |
| `assembleDebug`, `assembleMockDebug`, `assembleRemoteDebug` | Debug APKs build |
| `:core:network:openApiValidate` | `contracts/openapi.yaml` is a valid OpenAPI document |
| `:app:checkMockDebugSqlCipherLibs` | The APK packages `libsqlcipher.so` |
| `:app:checkReleaseBuild` | On `remoteReleaseCheck`: minified APK builds, `lintVital`, SQLCipher libs, R8 output (no debug sources, no logging/tooling classes, Room/Worker names kept), APK size budget (20 MiB), release unit tests (`MergedManifestTest`, `ReleaseHasNoDebugExportTest`, `BuildConfigTest`) |

Reports land in each module's `build/reports/` (tests, lint, detekt, roborazzi); the release reports in
`app/build/reports/release/remoteReleaseCheck/`. Coverage of feature ViewModels: `./gradlew :feature:<x>:koverHtmlReport`
(no thresholds). `scripts/verify-tasks*.txt` are append-only: add a line when you add a check, never remove or weaken
one.

CI (`.github/workflows/android.yml`, Ubuntu, JDK 21) runs `bash ./scripts/verify.sh` on pushes to `main` and
`agent/mobile` and on pull requests, and uploads the mockDebug APK, the R8 mapping and size report, and on failure the
Roborazzi diffs and test reports.

## 6. Screenshot tests

Every screen state listed in SPEC §5 and every component has a Roborazzi screenshot in three variants
(`<name>_light.png`, `<name>_dark.png`, `<name>_font2x.png`, 412×915 dp) rendered on the JVM with Robolectric
(`captureAllVariants` / `captureLight` from `:core:testing`). Baselines are committed in each module's
`src/test/screenshots/`.

```bash
./gradlew recordRoborazziDebug recordRoborazziMockDebug    # re-record after an intended UI change
./gradlew :feature:help:recordRoborazziDebug               # one library module
./gradlew :app:recordRoborazziMockDebug                    # app screenshots (mock flavor only)
./gradlew verifyRoborazziDebug verifyRoborazziMockDebug    # what the gate runs
```

On a failure, the diff images are in `<module>/build/outputs/roborazzi/` (CI uploads them). Review the changed PNGs in
the diff before committing them. **Record on Linux** (like CI): font rendering differs between OSes, so baselines
recorded on Windows or macOS may fail on CI. The current baselines were recorded on Windows (BLOCKERS **B-005**); if
CI fails on `verifyRoborazzi*`, re-record on Linux and commit the PNGs.

## 7. Troubleshooting

| Symptom | Cause and fix |
| --- | --- |
| The mock build crashes on a device with `PatternSyntaxException` although every JVM test passes | Android's ICU regex engine rejects a bare `}` that the JVM accepts. Escape braces in every `Regex` (`"""\{\{(\w+)\}\}"""`, D-040). |
| `:app` Robolectric tests fail with Keystore / SQLCipher errors, or failures leak into later tests | `ThelpyApplication` schedules reminders that open the Keystore-keyed SQLCipher database, which does not exist on the JVM. `:app` tests run on a plain `Application` through `app/src/test/resources/pl/thelpy/app/robolectric.properties`; Hilt tests use `@Config(application = HiltTestApplication::class)` and the `@TestInstallIn` replacements from `:core:testing` (`TestDatabaseModule`, `TestCryptoModule`, `TestWorkManagerModule`). Do not add another root-level `robolectric.properties` (D-010). |
| Every Robolectric test fails with "Failed to interact with raw FileDescriptor internals" | Missing JVM flags; the convention plugin adds `--add-exports=java.base/jdk.internal.access=ALL-UNNAMED --add-opens=java.base/java.io=ALL-UNNAMED`. Run tests through Gradle (or let Android Studio delegate to Gradle). |
| `spotlessCheck` hangs or touches locked files | A root-level Spotless target walks the whole checkout, including `.gradle/` and `.claude/worktrees/` (full repo copies). Keep Spotless targets rooted in subdirectories (D-027). |
| `spotlessCheck` fails on every file on Windows | CRLF checkout. `.gitattributes` forces LF; re-checkout or run `./gradlew spotlessApply` (D-007). |
| Lint or KSP crashes with an internal error | Seen only when several Gradle builds run in parallel on one machine (e.g. multiple worktrees). Rerun the gate on its own; it passes. |
| `remoteRelease` fails with "remoteRelease needs -Pthelpy.baseUrl=https://.../" | Pass an HTTPS base URL with a trailing slash. For a local release check use `./gradlew :app:checkReleaseBuild` instead. |
| Database errors on a dev device after an update | Builds before T-070 wrote a plaintext DB; reinstall: `adb uninstall pl.thelpy.app.mock` (or `pl.thelpy.app`). See `core/database/README.md`. |
| Dziś shows the connection error on `remoteDebug` | Prism/backend not reachable: start `scripts/mock-server.sh`, use `10.0.2.2` on the emulator, `adb reverse` + `localhost` on a device. |
| The phone never shows the watch as connected / receives no data | See [Watch integration](docs/CONTRIBUTING.md#7-wear-team-workflow-wear): same applicationId, same debug keystore, capability `thelpy_watch`, `remote` flavor only. |
