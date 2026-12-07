# Spec: per-person logit offset for MODEL prompts (arousal field test, debug only)

Branch `feat/arousal-personal-offset` (from `feat/model-prompt-limit-switches`). Debug builds only, like the rest of
the arousal field test (D-099). Decision D-102.

## Why

`uni-ml-project/reports/step7_app_models.md`: for the field model `app_field`, an intercept offset fitted on a person's
first labelled surveys gives about +0.015 to +0.025 balanced accuracy (N = 10…50). A per-person threshold hurts at
almost every N, so only the offset is ported; the threshold stays the model file's 0.51 (`MODEL_THRESHOLD`).

## Reference (the Python code is the truth)

`uni-ml-project/replay/personal.py` (`PersonalizedDetector`, `_labelled_surveys`, `_fit_offset`) with the defaults of
`replay/config.py`: `PersonalCfg(n_surveys=20, fit_offset=True, fit_threshold=False, offset_l2=1.0,
triggers=[RANDOM, ALERT, MANUAL])`, `ScoringCfg(hit_before_min=10, hit_after_min=3)`. `ref_at` per
`replay/loader.py::_zip_surveys`.

## Design (where it runs)

- **The phone fits and applies the offset; the watch is unchanged.** The phone already has everything: the survey
  answers (labels) and every verdict's probability `p` (Room `model_verdict`); the logit is `ln(p) − ln1p(−p)`. The
  phone also already decides MODEL prompts from the verdicts (`ModelPromptEvaluator` → `ModelFilters`), so the offset
  only changes which verdicts count as fired there. Sending the offset to the watch would add a new Data Layer message,
  a watch store and a version handshake for no gain, and the watch shows nothing anyway (hard rule: the watch never
  shows stress — untouched).
- **Fit once, then freeze.** Like the replay, the fit uses the first `N = 20` labelled surveys and never refits. Once
  ready it is stored (debug DataStore `thelpy_debug_model`, additive keys) so the 30-day verdict retention, a late
  slider edit or a late verdict cannot change it afterwards. No Room change at all.
- **Causal.** The offset applies only to verdicts with `t > fitTime`, `fitTime = max(last used answer, max used
  ref_at + 3 min)` (exactly the replay's tuning point). Verdicts at or before it keep the watch's own `fired`.
- **Settle margin.** The fit is frozen only when `now ≥ fitTime + 1 h` (app clock): the watch sends verdicts in
  batches, so the last hit window's verdicts may arrive minutes late. Until then the status is "pending" and nothing is
  personalised. (Replay has no delivery delay; this only delays the start.)
- **Switch** "Dopasowanie do osoby" (default OFF) in the debug menu → Model. OFF: prompts exactly as today. ON and
  fitted: the evaluator personalises the on-wrist steps before the filters. The status (labelled surveys, used surveys,
  offset, fit time) is shown whatever the switch, so the person can see it before turning it on.
- **Not changed:** the watch, the day chart, the "today" counts of the Model section (they keep showing the general
  model), Room schema, the export.

## 1. Pure core — `app/src/debug/kotlin/pl/thelpy/app/debug/model/PersonalOffset.kt`

```kotlin
internal data class PersonalSurvey(val trigger: SurveyTrigger, val refAtMs: Long?, val answeredAtMs: Long?, val arousal: Int?)
internal data class LogitStep(val tMs: Long, val logit: Double)
internal data class PersonalFit(val labelled: Int, val used: Int, val offset: Double, val fitTimeMs: Long?)
internal object PersonalOffset {
    const val N_SURVEYS = 20; const val OFFSET_L2 = 1.0
    const val HIT_BEFORE_MS = 600_000L; const val HIT_AFTER_MS = 180_000L
    const val NEWTON_STEPS = 50; const val NEWTON_TOLERANCE = 1e-9
    val TRIGGERS = setOf(RANDOM, ALERT, MANUAL)          // MODEL excluded, as the replay maps it to OTHER
    fun survey(response: SurveyResponse): PersonalSurvey  // refAt: ALERT/MANUAL scheduledAt; RANDOM, MODEL promptedAt ?: scheduledAt
    fun labelled(surveys: List<PersonalSurvey>): List<PersonalSurvey>
    fun fit(surveys: List<PersonalSurvey>, steps: List<LogitStep>): PersonalFit
    fun fitOffset(x: DoubleArray, y: DoubleArray, l2: Double = OFFSET_L2): Double
    fun sigmoid(x: Double): Double = 0.5 * (1.0 + tanh(0.5 * x))
    fun logit(p: Double): Double = ln(p) - ln1p(-p)
    fun personalise(steps: List<FilterStep>, fit: PersonalFit, threshold: Double): List<FilterStep>
}
```

Exact rules (each mirrors a line of `replay/personal.py`):

1. `labelled`: keep `refAtMs != null` (the loader drops rows without `ref_at`), `answeredAtMs != null`,
   `arousal != null`, `arousal != 50`, `trigger in TRIGGERS`. Order: stable sort by `refAtMs` (the loader's order),
   then stable sort by `answeredAtMs` (`sort_values("answered_at", kind="stable")`).
2. `fit`: `labelled.size < N_SURVEYS` → `PersonalFit(labelled.size, used = 0, offset = 0.0, fitTimeMs = null)`.
   Else `used = labelled.take(N_SURVEYS)`; `fitTimeMs = max(used.last().answeredAtMs, used.max(refAtMs) +
   HIT_AFTER_MS)`.
3. Per used survey, in order: `x` = the largest finite `logit` of the steps with
   `refAt − HIT_BEFORE_MS ≤ tMs ≤ refAt + HIT_AFTER_MS` (both ends inclusive, `searchsorted` left/right); `y` = 1.0
   when `arousal > 50` else 0.0. A survey with no finite logit in its window is skipped. `PersonalFit.used = x.size`.
4. `fitOffset`: empty → 0.0. `b = 0.0`; repeat up to `NEWTON_STEPS`: `p_i = sigmoid(x_i + b)`;
   `gradient = Σ(p_i − y_i) + 2·l2·b`; `curvature = Σ p_i(1 − p_i) + 2·l2`; if `curvature ≤ 0` stop;
   `step = gradient / curvature`; `b −= step`; if `|step| < NEWTON_TOLERANCE` stop. Return `b`.
5. `personalise`: not fitted (`fitTimeMs == null`) → the steps unchanged. Else each step with `tMs > fitTimeMs` gets
   `fired = probability != null && sigmoid(logit(probability) + offset) >= threshold` (a step without `p` never fires,
   as `NaN ≥ thr` is false in the replay); steps with `tMs ≤ fitTimeMs` are unchanged (the watch's `fired`).

Phone input (documented deviation): the fit's steps are the **on-wrist** verdicts with a probability (spec §2.7: only
on-wrist verdicts count on the phone), while the replay reads every worn step. Off-wrist steps on the charger carry
meaningless probabilities, and the filters already ignore them.

## 2. Phone integration

- `ModelSwitches.personal: Boolean = false`, key `personal`; `ModelSwitch.PERSONAL`; ToggleRow after the survey-gap
  row.
- `ModelSettingsStore` gains `val personalFit: Flow<StoredPersonalFit?>` and `suspend fun savePersonalFit(fit:
  StoredPersonalFit?)` (null clears). `StoredPersonalFit(offset: Double, fitTimeMs: Long, used: Int)`, keys
  `personal_offset` (double), `personal_fit_time` (long), `personal_used` (int); present only when all three are.
  Same DataStore file (one DataStore per file).
- `PersonalOffsetSource` (`@Singleton`, injects `ArousalTestRepository`, `ModelSettingsStore`, app `Clock`):
  `suspend fun status(): PersonalStatus` with
  `Collecting(labelled)`, `Pending(labelled, readyAt)`, `Fitted(labelled, used, offset, fitTime)`:
  1. `labelled` = `PersonalOffset.labelled(allResponses().map(::survey)).size` (live).
  2. A stored fit and `labelled ≥ N` → `Fitted` from the store. A stored fit and `labelled < N` (delete-all erased
     the surveys) → clear it and go on.
  3. `labelled < N` → `Collecting`.
  4. Else read the verdicts of each used survey's window (`verdictsBetween(ref − 10 min, ref + 3 min + 1 ms)`), keep
     on-wrist ones with a probability, distinct by `t`, map to `LogitStep(t, logit(p))`, run `fit`.
     `now < fitTime + SETTLE (1 h)` → `Pending(labelled, fitTime + SETTLE)`; else save and return `Fitted`.
- `ModelPromptEvaluator.decide`: with `switches.personal` and a `Fitted` status, the filter input is
  `PersonalOffset.personalise(history.onWristSteps(), fit, MODEL_THRESHOLD)`; otherwise unchanged. The status is read
  only with the switch on.
- Debug menu: `DebugModelSection.personal: PersonalStatus?` (null while loading), refreshed with the verdict flow.
  Lines under the switch (Polish, `strings_debug.xml`):
  - Collecting: "Ankiety z oceną pobudzenia: %1$d z %2$d. Przesunięcie: jeszcze brak."
  - Pending: "Ankiety z oceną pobudzenia: %1$d z %2$d. Dopasowanie o %3$s."
  - Fitted: "Ankiety użyte do dopasowania: %1$d. Przesunięcie: %2$s (od %3$s)." — offset with sign and 3 decimals.

## 3. Tests

- `PersonalOffsetTest`: every rule of §1 (filtering, order, inclusive window ends, skipped survey, fit time from the
  answer and from ref + 3 min, strict `>` at fitTime, l2 shrink, p = 0/1, < N).
- **Parity golden** (pattern of `filter_golden.json`): `app/src/testDebug/resources/arousal/generate_personal_golden.py`
  runs the real `PersonalizedDetector` (default configs, stub base detector whose score is `p`, fire `p ≥ 0.51`,
  logit `log(p) − log1p(−p)`) on synthetic cases and writes `personal_golden.json`; `PersonalOffsetGoldenTest`
  reproduces labelled, used, fit time, offset (abs 1e-9) and every step's fire flag exactly.
- `PersonalOffsetSourceTest`: Collecting / Pending / Fitted, freeze (retention removing verdicts does not change it),
  cleared after delete-all.
- `ModelPromptEvaluatorTest`: switch on + fitted → a verdict below 0.51 after fitTime prompts with a positive offset,
  one before fitTime does not; switch off → unchanged.
- `DataStoreModelSettingsStoreTest`, `DebugMenuViewModelTest`, Roborazzi re-recorded for the Model section.
