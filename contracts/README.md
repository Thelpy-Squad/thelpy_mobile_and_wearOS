# Contracts

`openapi.yaml` is the shared HTTP contract (OpenAPI 3.0.3) between the Thelpy patient app and the backend.
Base path `/api/v1`; content follows mobile SPEC §8.

- **Owner:** shared — mobile + backend.
- **Changes:** only via pull request, reviewed and approved by both mobile and backend (web is informed when
  the change touches data it shows). Bump `info.version` in the same PR.
- **Compatibility:** additive changes only within v0 (new optional/nullable fields, new endpoints, new enum
  values — clients tolerate unknown enum values and unknown widget types). Removing or renaming fields needs a
  new major version.
- **Privacy:** private patient data (wellbeing ratings, notes, moment descriptions, raw sensor data, HRV windows,
  baselines) must never get an endpoint. Only link/token calls, config, tasks, task completions, moment counters,
  an explicitly shared note and account deletion are part of the contract.
- **Examples:** use the fixture persona P-27 only; never real personal data.
- **Validation:** `./gradlew :core:network:openApiValidate` (part of `./scripts/verify.sh`).
- **Mock server:** `./scripts/mock-server.sh` serves the examples with Prism on `127.0.0.1:4010` (needs Node/npm).
  Prism ignores the relative server URL, so the script serves a copy of this file with `/api/v1` prefixed to every
  path (`build/prism/openapi.yaml`). `./scripts/mock-server.sh --smoke` also runs the JVM smoke test
  (`:core:network` `PrismSmokeTest`: link, config and tasks decode with the generated DTOs).
- **App against the mock:** start the script, then `./gradlew installRemoteDebug` (emulator; default `BASE_URL`
  `http://10.0.2.2:4010/`) or `./gradlew installRemoteDebug -Pthelpy.baseUrl=http://localhost:4010/` on a device after
  `adb reverse tcp:4010 tcp:4010`. Cleartext is allowed for these two hosts in debug builds only. Without a cached
  config and without a reachable server, Dziś shows the connection error with "Spróbuj ponownie".
