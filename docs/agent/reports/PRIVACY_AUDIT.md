# Privacy audit (T-075) — Thelpy Android

Date: 2026-10-21 · Tree: `agent/mobile` with T-072 (privacy hardening), T-073 (P29–P31), T-074 (therapy ended) and
T-080 (QR) merged · Gate: `./scripts/verify.sh` exit 0 · Release checks run by hand:
`./gradlew :app:testRemoteReleaseUnitTest -Pthelpy.baseUrl=https://example.invalid/` filtered to
`ForbiddenDependenciesTest`, `MergedManifestTest`, `ReleaseHasNoDebugExportTest`, `DebugMenuNotInReleaseTest`,
`LoggingTreesTest`, `DebugExportReleaseGuardTest` (all green; release variants are not in the gate, see N-6).

Scope: CLAUDE.md hard rules, SPEC §7.1 (data ownership) and §12 (security). Method: read the code paths, the merged
manifests and the resolved dependency tree, and cross-check each rule with the test that enforces it. Status:
**OK** = holds and is enforced by a test, **FIXED** = violation found and fixed in this task (with a test),
**needs-human** = not a code violation, but a decision or on-device check the team has to make.

## 1. Every outbound call

The server is reached only through the Retrofit interfaces generated from `contracts/openapi.yaml` (9 operations).
`OutboundDataAllowlistTest` (`:core:data`) reads the byte code of every `pl.thelpy` class on the `:core:data` test
classpath (`:core:network` with the generated API and every core module), lists each Retrofit method with every
path/query/header/body field it can send, and compares it with the allowlist below (D-045). It also fails if any class
outside `:core:network` references raw HTTP types (`OkHttpClient`, `Request.Builder`, `URL`, `HttpURLConnection`,
`Socket`, …). Features cannot reach the network at all (`checkModuleBoundaries`).

| Call | Fields sent | Who sends it | Gate / consent |
| --- | --- | --- | --- |
| `POST /patient/link` | body `code` | `DefaultSessionRepository.link` | P03/P04, patient action |
| `POST /patient/token/refresh` | body `refreshToken` | `TokenAuthenticator` (single flight) | on 401 |
| `GET /patient/config` | — | `OfflineFirstConfigRepository` | — |
| `GET /patient/tasks` | — | `OfflineFirstTaskRepository` | — |
| `POST /patient/tasks/{taskId}/completions` | path `taskId`; body `id`, `date`, `note` | `TaskCompletionUploader` (outbox) | patient marks "Zrobione"; optional note is typed for the therapist (D-038) |
| `PUT /patient/moment-stats/{weekStart}` | path `weekStart`; body `buckets[].{date, partOfDay, source, count}` | `MomentStatsUploader` (outbox) | consent "Liczniki momentów" (default off), checked on every upload |
| `PUT /patient/sessions/{sessionId}/shared-note` | path `sessionId`; body `cycleId`, `sections[].{key, title, text}`, `items[].{kind, label}` | `RemoteSharedNoteSender` via `NotesRepository.share` | only from P25 "Pokaż w widoku sesji"; server returns 409 outside session day; item labels are generic (D-039) |
| `DELETE /patient` | — | `DefaultSessionRepository.deleteAllData` | P31 |

Headers: `Authorization: Bearer <access token>` (`AuthInterceptor`) and OkHttp's default `User-Agent`; no custom
headers. The remote flavor contributes no OkHttp interceptors (`RemoteModule`); the mock flavor's `MockInterceptor`
answers locally. No HTTP cache is configured. `:app/src/main`, `remote` and `debug` contain no HTTP code (only
`app/src/mock` references OkHttp, for the fixture interceptor).

Phone → watch: only batch acknowledgements (`WatchPaths.ACK`, batch id) over the Wearable Data Layer
(`WearSensorSource`); nothing reaches a server.

Private repositories have no network dependency: `NoNetworkDependencyTest` (`:core:data`) checks that the rating,
notes (except the explicit share sender), moment and sensor repositories receive no `pl.thelpy.core.network`,
Retrofit, OkHttp, `java.net` or network-capable type.

## 2. Dependencies with network capability

| Dependency | Where | Network use |
| --- | --- | --- |
| `com.squareup.okhttp3:okhttp`, `com.squareup.retrofit2:retrofit` (+ kotlinx-serialization converter) | `:core:network` | the 9 calls above, HTTPS only (`network_security_config.xml`: no cleartext, system CAs) |
| `com.google.android.gms:play-services-wearable` 20.0.1 (+ `-base` 18.5.0, `-basement` 18.9.0, `-tasks` 18.2.0) | `:core:sensors` only (`core/sensors/build.gradle.kts`) | Wearable Data Layer (Bluetooth/Play Services IPC to the paired watch); no server of ours |
| `androidx.work`, `androidx.camera` (+ `media3` muxer pulled by `camera-video`), Room/SQLCipher, DataStore | various | none (local only; the camera feeds ZXing in memory, no image is stored or sent, no `RECORD_AUDIO`) |

## 3. Findings

| # | Rule (source) | Evidence | Status |
| --- | --- | --- | --- |
| 1 | Private data never leaves the phone; only the allowlisted calls (CLAUDE.md, SPEC §7.1) | §1; `OutboundDataAllowlistTest`, `NoNetworkDependencyTest`; contract has exactly the 9 allowlisted operations | OK |
| 2 | No analytics, crash reporting, tracking SDKs; no Play Services except `play-services-wearable` (+ base/basement/tasks) in `:core:sensors` (CLAUDE.md) | `:app:dependencies --configuration remoteReleaseRuntimeClasspath`: 207 external modules, the only `com.google.android.gms` artifacts are the four allowed ones, reached only through `project :core:sensors`; no `com.google.firebase`, `com.google.android.play`, `datatransport` or vendor SDK. **New guard:** `ForbiddenDependenciesTest` (`:app`, every variant, in the gate via `testMockDebugUnitTest`/`:app:testRemoteDebugUnitTest`) reads the variant's resolved runtime graph (written by `write<Variant>RuntimeModules` in `app/build.gradle.kts`) | OK (guard added) |
| 3 | No AI/ML (CLAUDE.md) | No ML Kit/TensorFlow/MediaPipe in the tree (same test); QR decoding is ZXing; stress detection uses thresholds (`:core:sensing`) | OK |
| 4 | No logging of private data (SPEC §12) | No `Log.*` (detekt `ForbiddenImport`/`ForbiddenMethodCall`), no Timber call sites at all, Timber tree planted only in debug (`LoggingTreesTest`), no OkHttp logging interceptor dependency; no `println`/`printStackTrace` in production code | OK |
| 5 | FLAG_SECURE on P11–P14, P16–P18, P24–P27 (SPEC §12) | `SecureScreen()` in `FeelingsScreen` (P11), `FaceScreen` (P12), `SavedScreen` (P13), `RatingHistoryScreen` (P14), `DescribeMomentScreen` (P16), `MomentListScreen` (P17), `MomentDetailScreen` (P18), `NotesScreen` (P24, hosts the P25 sheet), `ArchiveScreens` (P26 list + cycle), `SessionPreviewScreen` (P27); read-only variants (T-074) keep it; ref-counting tested in `SecureScreenTest` | OK |
| 6 | No backup, no device transfer (SPEC §2.2/§7.1) | `allowBackup="false"`, `backup_rules.xml` and `data_extraction_rules.xml` exclude every domain incl. device-protected storage; `MergedManifestTest.noBackupNoDeviceTransferNoCleartext`, `backupRulesExcludeEveryDomain` | OK |
| 7 | Exported components (SPEC §12) | Merged `remoteRelease` manifest: exported = `MainActivity`, `WearSensorListenerService` (filter `MESSAGE_RECEIVED`, `wear://*/thelpy`), WorkManager `SystemJobService` (`BIND_JOB_SERVICE`), `DiagnosticsReceiver` and `ProfileInstallReceiver` (`DUMP`); our receivers `exported="false"`; deep links not `BROWSABLE`; `MergedManifestTest` (debug and release) | OK |
| 8 | Permissions | Release: `INTERNET`, `ACCESS_NETWORK_STATE`, `POST_NOTIFICATIONS`, `RECEIVE_BOOT_COMPLETED`, `WAKE_LOCK`, `FOREGROUND_SERVICE`, `USE_BIOMETRIC`, `USE_FINGERPRINT`, `CAMERA` (T-080, `required="false"` feature), `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`; no location, contacts, accounts, audio; allowlist in `MergedManifestTest` | OK |
| 9 | SQLCipher-encrypted Room, Keystore-wrapped key; encrypted DataStore (SPEC §12) | `ThelpyDatabase` → `KeyedOpenHelperFactory` → `SupportOpenHelperFactory` with a raw 32-byte key (D-037); `:app:checkMockDebugSqlCipherLibs` in the gate; session/settings DataStore encrypted with `KeystoreCryptoProvider` (AES-256-GCM, D-025) | OK (on-device check: needs-human, N-5) |
| 10 | Delete-all semantics (SPEC §7.3, D-026) | `deleteAllData`: `DELETE /patient` first, nothing erased if it fails (P31 offers "Usuń tylko z telefonu"), 401 → local wipe; `LocalDataWiper`: reminders + WorkManager erasers, `clearAllTables()` (Room checkpoints the WAL and VACUUMs), session + settings DataStore; `DataHiltTest` (delete-all, server failure), `SettingsFlowTest` (P31 end to end), `LocalStoreCleanerTest` | **FIXED** (debug builds): the CSV of sensor windows written by the T-065 export stayed in `cacheDir/debug-export` after delete-all. `DebugExportEraser` (debug source set, `@IntoSet LocalDataEraser`) now deletes it; `SensorCsvExportFlowTest.deletingAllDataRemovesTheExportedCsv` |
| 11 | Debug-only CSV export absent from release (CLAUDE.md, T-065) | Code in `app/src/debug` only; user-initiated, consent dialog before writing; `ReleaseHasNoDebugExportTest` (release: no classes, activity or provider), `DebugExportReleaseGuardTest` (source sets) | OK |
| 12 | Consent "Dane z czujników" (P07/P29) | One gate after the T-072/T-073 merge, in `LocalSensorRepository.ingest`: no consent → batch acked, nothing stored, no detection; unreadable settings → nothing stored, no ack; `DetectionOrchestrator` finds nothing without it; watch "mark" taps stay MANUAL moments (D-045); `SensorRepositoryTest`, `DetectionOrchestratorTest`, `SimulatedPipelineTest` | OK |
| 13 | Consent "Liczniki momentów" | `MomentStatsUploader` returns before any call without it; buckets stay PENDING; default off (`Consents`) | OK (semantics: N-2, N-3) |
| 14 | Consent "Powiadomienia" | `ReminderPlanner` plans nothing without it (or after therapy ended); `DetectionOrchestrator` saves moments silently without it or without the system permission; notifications are `VISIBILITY_PRIVATE` with a neutral public version on the lock screen | OK |
| 15 | No real personal data (CLAUDE.md) | Fixtures use persona P-27 and the fictional therapist from SPEC §9.2; no e-mail addresses or phone numbers other than helplines in sources | OK |
| 16 | No secrets in the repo | Base URL from `-Pthelpy.baseUrl` (`validateRemoteReleaseBaseUrl` requires HTTPS); no keys or tokens committed | OK |
| 17 | Release hardening (SPEC §12: R8, no logging) | `isMinifyEnabled = true` for release in the application convention plugin; R8 rules / release signing are T-083 | OK here; release config owned by T-083 |

## 4. Open items (needs-human)

These are not violations of a hard rule; they need a team decision or a device. **For the lead:** add them to
`BLOCKERS.md` (this task does not edit it).

| # | Item | Why it matters | Proposal |
| --- | --- | --- | --- |
| N-1 | Withdrawing "Dane z czujników" in P29 stops ingestion and detection, but samples (≤ 7 days), windows and baselines already on the phone stay | Patients may expect withdrawal to erase sensor data | Decide: keep (current, data never leaves the phone) or erase sensor tables on withdrawal (`SensorRepository` wipe + confirmation copy) |
| N-2 | Buckets recorded while "Liczniki momentów" was off stay PENDING and are uploaded once the consent is given (the whole week is PUT) | Consent applies retroactively to counts made before it | Decide: retroactive (current) or only counts from the consent date |
| N-3 | Withdrawing "Liczniki momentów" stops uploads but counters already on the server stay; the contract has no per-type delete | Withdrawal vs. server data | Contract proposal (B-001): `DELETE /patient/moment-stats` or document that only delete-all removes them |
| N-4 | Shared notes are sent only from the P25 sheet; the session-day check is server-side (409) | Defence in depth | Optional client-side check of the session day before `share` |
| N-5 | On-device checks: FLAG_SECURE (screenshots/recents blank on P11–P27), SQLCipher file unreadable without the key, Keystore failure path (D-037 recreates an empty DB), Wear listener only receives our app's messages | Not possible on the JVM | Manual test on a phone + Galaxy Watch |
| N-6 | Release-variant privacy tests (`MergedManifestTest`, `ForbiddenDependenciesTest`, `ReleaseHasNoDebugExportTest`) run only by hand: `verify-tasks.txt` has debug variants only | A release-only regression would not stop the gate | Append `:app:testRemoteReleaseUnitTest` (needs `-Pthelpy.baseUrl`) to the gate or CI with T-083 |
