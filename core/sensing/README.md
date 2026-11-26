# `:core:sensing`

Pure Kotlin/JVM, deterministic stress sensing (SPEC §10.3). No Android, no clock, no randomness, no AI/ML —
explicit thresholds only. Everything here is private data and never leaves the phone.

| Step | Class | Notes |
| --- | --- | --- |
| 1. IBI cleaning | `IbiCleaner` | `status == 0`, 300–2000 ms, ≤ 20 % change from the previous accepted beat |
| 2. Windows | `SignalPipeline` | 60 s every 30 s, aligned to the epoch; `rmssd`, `meanHr`, `motion`, `edaLevel`, `valid` |
| 3. Baseline | `BaselineCalculator` | median + MAD (×1.4826) of valid windows |
| 4. Detection | `StressDetector` → `NaiveStressDetector` | ≥ 2 consecutive valid windows with low RMSSD **and** high HR |

Parameters live in `SignalPipelineParams` and `NaiveDetectorParams`. Rate limiting, quiet hours, the learning period
and choosing the baseline history (learning period, later rolling 14 days) are done in `:core:data`.

## Swapping the detector

1. Implement `pl.thelpy.core.sensing.StressDetector` in this module (pure, deterministic). Give it its own `version`
   (stored in every moment as `detectorVersion`).
2. Add a golden-test subclass next to `NaiveStressDetectorGoldenTest`:

   ```kotlin
   class TeamStressDetectorGoldenTest : StressDetectorGoldenTest() {
       override fun detector(): StressDetector = TeamStressDetector()
   }
   ```

3. Change the binding in `:core:data` (the Hilt module that provides `StressDetector`):

   ```kotlin
   @Provides fun stressDetector(): StressDetector = TeamStressDetector()   // was NaiveStressDetector()
   ```

4. Run `./scripts/verify.sh`. Every golden vector must pass for every implementation.

## Golden vectors (`src/test/resources/golden/`)

Each vector is a pair `<name>.csv` + `<name>.expected.json`; the runner (`StressDetectorGoldenTest`) picks up every
`*.csv` automatically.

`<name>.csv` — `sensor_window` rows, the same columns as the debug CSV export (T-065), times in UTC ISO-8601, empty
cell = `null`:

```
window_start,rmssd,mean_hr,eda_level,motion,valid
2026-03-02T08:00:00Z,37.269,74.932,2.008,0.023,true
```

`<name>.expected.json`:

```json
{
  "description": "what the recording contains",
  "detectFrom": "2026-03-02T10:00:00Z",
  "baseline": null,
  "toleranceSeconds": 120,
  "candidates": [ { "startedAt": "2026-03-02T10:15:00Z" } ]
}
```

- Windows before `detectFrom` are the history for `computeBaseline` (which must return a baseline); windows from
  `detectFrom` on go to `detect`.
- `baseline` (optional) — `{ "rmssdMedian", "rmssdMad", "hrMedian", "hrMad" }` to use a fixed baseline instead.
- `candidates` — the ground truth: the test requires exactly this many candidates, each `startedAt` within
  `toleranceSeconds` (default 120) of the expected one (both lists sorted).

### Adding a vector

- From a real (team-member, consented, non-patient) recording: export the windows with the debug CSV export, cut the
  part you need, save as `golden/<name>.csv`, write `<name>.expected.json` with the labelled episodes. Never commit
  patient data.
- Synthetic: add a scenario to `SyntheticGoldenVectorGenerator` and run

  ```bash
  THELPY_REGENERATE_GOLDEN=true ./gradlew :core:sensing:test --tests '*SyntheticGoldenVectorGenerator*' --rerun
  ```

  The generator writes both files from the scenario's ground truth (episode starts), not from any detector's output.

Synthetic vectors: `synthetic-two-episodes` (2 h rest, then two seated stress episodes → 2 candidates) and
`synthetic-exercise-no-moment` (2 h rest, then 15 min of exercise with high HR, low RMSSD and motion → 0 candidates).

## Debug CSV export (T-065)

Debug builds only: launcher entry **"Thelpy · eksport CSV"** (`SensorCsvExportActivity` in `app/src/debug`). After a
consent dialog it writes every stored `sensor_window` row to `cache/debug-export/thelpy-sensor-windows-<UTC time>.csv`
and opens the share sheet (read-only `DebugExportFileProvider`, temporary read grant). This is the single allowed way for private data to leave
the phone (CLAUDE.md); release builds contain no export code, activity or provider (`ReleaseHasNoDebugExportTest`,
`DebugExportReleaseGuardTest`). Export only recordings of consenting team members, never patient data.

On the arousal-test branch (`feat/arousal-test`, `BuildConfig.AROUSAL_TEST`, debug builds only) the export is one zip,
`thelpy-arousal-<UTC time>.zip`, instead of the separate CSV files: `manifest.csv`, `sensor_windows.csv` (the table
below), `ibi.csv`, `eda.csv`, `motion.csv`, `moments.csv`, `survey_responses.csv`, `phone_battery.csv`, `raw_files.csv`
and one stored (uncompressed) `raw/<windowStartMs>_<fileId>.csv.gz` per raw watch minute. The format is in the
arousal-test export format document kept with the ML project (`docs/test-export-format.md` in `uni-ml-project`).
Raw watch files arrive over a Data Layer channel and are kept 30 days on this branch.

| Column | Type | Meaning |
| --- | --- | --- |
| `window_start` | ISO-8601 instant, UTC (`2026-03-02T08:00:00Z`) | inclusive start of the 60 s window (step 30 s) |
| `rmssd` | decimal (ms) or empty | RMSSD of the accepted inter-beat intervals |
| `mean_hr` | decimal (bpm) or empty | mean heart rate of the accepted beats |
| `eda_level` | decimal or empty | median EDA level; empty when the watch sent no EDA |
| `motion` | decimal or empty | 90th percentile of the per-second accelerometer variances in the window (D-093) |
| `valid` | `true` / `false` | enough clean beats and no significant motion |

Rows are sorted by `window_start` (oldest first), the decimal separator is always `.`, an empty cell means `null`.
The file has exactly the golden-vector format above, so a cut of it can be saved as `golden/<name>.csv`.

The same export also shares the raw watch samples still kept on the phone (7 days, D-090), one file each, `ts` as
ISO-8601 UTC, oldest first:

| File | Columns | Meaning |
| --- | --- | --- |
| `thelpy-sensor-ibi-*.csv` | `ts,ibi_ms,status` | every beat interval with the Samsung IBI status (0 = ok; `IbiCleaner` keeps only 0); beats of one data point share `ts` |
| `thelpy-sensor-eda-*.csv` | `ts,value` | every EDA sample |
| `thelpy-sensor-motion-*.csv` | `ts,variance` | variance of \|a\| in (m/s²)² per second, computed on the watch from the 25 Hz accelerometer |

## Known limitation of the naive rule

`median ± 1.5 MAD` sits near the 7th/93rd percentile, so on long stationary rest the rule still fires now and then
(on synthetic rest about one false candidate per 45 h with the defaults; real data with correlated HR/RMSSD is
likely worse). Tune `k`, `m` and `minConsecutiveWindows` with real recordings.
