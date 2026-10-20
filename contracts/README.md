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
- **Mock server:** Prism can serve the examples (`npx @stoplight/prism-cli mock contracts/openapi.yaml -p 4010`).
