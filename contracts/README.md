# Contracts

`openapi.yaml` is the HTTP contract (OpenAPI 3.0.3) of the Thelpy patient app: the mobile subset of the backend's
`api-specification.yaml` (Thelpy-Squad/thelpy_backend, API 1.1.0, D-096). No base path (`servers: - url: /`);
content follows mobile SPEC §8.

- **Owner:** the backend spec. When it changes, update this subset to match (same paths, schemas and enum values).
  Mobile-only differences: enums are extracted as named schemas, and the task-completion `201` declares no body.
- **Changes:** only via pull request, reviewed and approved by both mobile and backend (web is informed when
  the change touches data it shows). Bump `info.version` in the same PR.
- **Compatibility:** additive changes only within v0 (new optional/nullable fields, new endpoints, new enum
  values — clients tolerate unknown enum values and unknown widget types). Removing or renaming fields needs a
  new major version.
- **Privacy:** private patient data (wellbeing ratings, notes, moment descriptions, raw sensor data, HRV windows,
  baselines) must never get an endpoint. Only link/token calls, config, tasks, task completions, moment counters,
  note sections, emotions, upcoming sessions, helplines, the change-notification stream (`/patient/events`, D-099)
  and account deletion are part of the contract (the backend has no shared-note endpoint yet, B-014).
- **Examples:** use the fixture persona P-27 only; never real personal data.
- **Validation:** `./gradlew :core:network:openApiValidate` (part of `./scripts/verify.sh`).
- **Mock server:** `./scripts/mock-server.sh` serves the examples with Prism on `127.0.0.1:4010` (needs Node/npm).
  `./scripts/mock-server.sh --smoke` also runs the JVM smoke test
  (`:core:network` `PrismSmokeTest`: link, config and tasks decode with the generated DTOs).
- **App against the mock:** start the script, then `./gradlew installRemoteDebug` (emulator; default `BASE_URL`
  `http://10.0.2.2:4010/`) or `./gradlew installRemoteDebug -Pthelpy.baseUrl=http://localhost:4010/` on a device after
  `adb reverse tcp:4010 tcp:4010`. Cleartext is allowed for these two hosts in debug builds only. Without a cached
  config and without a reachable server, Dziś shows the connection error with "Spróbuj ponownie".

## Watch ↔ phone messages (`wear/`)

The Wear Data Layer messages between the `:wear` app and the phone (mobile SPEC §10.1) are not HTTP and never reach
the backend. Their types are the `@Serializable` classes in `:core:model` (`Watch.kt`), encoded on both ends with
`ThelpyWireJson`; paths and capability names are in `WatchPaths`.

- `wear/sensor-batch.example.json` (`/thelpy/sensor-batch`), `wear/moment-mark.example.json` (`/thelpy/moment-mark`),
  `wear/ack.example.json` (`/thelpy/ack`): golden payloads, byte-for-byte what the shared serializer writes for the
  synthetic examples in `:core:testing-jvm` `WearContractExamples` (UTF-8, no trailing newline, no persona data).
- Checked by `:core:model` `WatchWireContractTest` (encode = fixture) and `:core:sensors` `WatchContractFixturesTest`
  (the phone decodes them). Regenerate only for an intended contract change:
  `./gradlew :core:model:test -Pthelpy.recordWearContracts=true` (the decode test fails in that one run when a file
  was missing), then rerun without the property.
- Changes are additive only (new optional fields with defaults): unknown fields are ignored on both ends.
