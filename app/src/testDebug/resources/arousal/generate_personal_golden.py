"""Golden vectors for the per-person offset of the phone's model (arousal test, spec 3).

Runs the real replay/personal.py PersonalizedDetector with its default configs (PersonalCfg, ScoringCfg) on synthetic
cases. The base detector is a stub: score = p, fire = p >= 0.51, logit = log(p) - log1p(-p), NaN for a null p. Per case
it writes the recorded steps, the surveys (in the loader's order) and what the detector produced: labelled, fitted, fit
time, offset, used surveys and the fire flag of every recorded step. PersonalOffsetGoldenTest (Kotlin) must reproduce
them. Synthetic data only: nothing here reads the project's data, notebooks or reports.

Run from the uni-ml-project root:
    cd /home/orion/Work/thelpy/uni-ml-project && uv run python <absolute path of this file>
"""

from __future__ import annotations

import json
import math
import random
import subprocess
import sys
import types
from dataclasses import asdict
from pathlib import Path

PROJECT_ROOT = Path.cwd().resolve()
if not (PROJECT_ROOT / "replay" / "personal.py").is_file():
    raise SystemExit("run from the uni-ml-project root: cd <uni-ml-project> && uv run python <this file>")
sys.path.insert(0, str(PROJECT_ROOT))

import numpy as np  # noqa: E402
import pandas as pd  # noqa: E402

from replay.config import PersonalCfg, ScoringCfg  # noqa: E402
from replay.filters import BaseDetector  # noqa: E402
from replay.personal import PersonalizedDetector, _labelled_surveys  # noqa: E402

OUT_PATH = Path(__file__).resolve().with_name("personal_golden.json")
SEED = 20261207
PERSON = "synthetic"
THRESHOLD = 0.51
STEP_MS = 30_000
MINUTE_MS = 60_000
HOUR_MS = 60 * MINUTE_MS
T0_MS = 1_735_689_600_000  # 2025-01-01T00:00:00Z, on the 30 s grid
PERSONAL = PersonalCfg()
SCORING = ScoringCfg()
HIT_BEFORE_MS = round(SCORING.hit_before_min * MINUTE_MS)
HIT_AFTER_MS = round(SCORING.hit_after_min * MINUTE_MS)
PRE_FIT_MS = 5 * MINUTE_MS
POST_FIT_MS = 30 * MINUTE_MS
RANDOM_CASES = 20
MIN_RANDOM_SURVEYS = 25
MAX_RANDOM_SURVEYS = 40
DECIMALS = 6
LOGIT_NOISE = 1.2
RANDOM_NULL_RATE = 0.03
RANDOM_GAP_RATE = 0.15
MAX_JSON_BYTES = 1_000_000


class StubModel(BaseDetector):
    """A model detector whose probabilities come from the stream's column p."""

    name = "stub"
    threshold = THRESHOLD

    def run(self, rec, stream):
        p = stream["p"].to_numpy(dtype=float)
        with np.errstate(divide="ignore", invalid="ignore"):
            logit = np.log(p) - np.log1p(-p)
        fire = np.where(np.isnan(p), False, p >= self.threshold)
        return pd.DataFrame({"score": p, "fire": fire.astype(bool), "logit": logit}, index=stream.index)


def row(trigger, ref_ms, answered_ms, arousal):
    """One survey row as the JSON writes it (times in epoch ms, None for a missing value)."""
    return {"trigger": trigger, "ref_ms": ref_ms, "answered_ms": answered_ms, "arousal": arousal}


def ms_index(times):
    return pd.DatetimeIndex(pd.to_datetime(list(times), unit="ms", utc=True))


def nan_or(value):
    return np.nan if value is None else float(value)


def surveys_frame(surveys):
    """The surveys as the detector gets them: NaT where a time is missing, arousal NaN where it is missing."""
    return pd.DataFrame(
        {
            "trigger": [survey["trigger"] for survey in surveys],
            "ref_at": pd.to_datetime([nan_or(s["ref_ms"]) for s in surveys], unit="ms", utc=True),
            "answered_at": pd.to_datetime([nan_or(s["answered_ms"]) for s in surveys], unit="ms", utc=True),
            "arousal": [nan_or(s["arousal"]) for s in surveys],
        }
    )


def steps_frame(steps):
    """The recorded steps as the base detector reads them: a UTC index and the probability column p (NaN if null)."""
    return pd.DataFrame(
        {"p": [nan_or(value) for _, value in steps]},
        index=ms_index(t for t, _ in steps),
    )


def epoch_ms(timestamp):
    value = pd.Timestamp(timestamp).value
    assert value % 1_000_000 == 0, "fit time is not a whole millisecond"
    return value // 1_000_000


def run_detector(surveys, steps):
    """The real PersonalizedDetector over one case. Surveys are the loader's view: rows without ref_at dropped, sorted."""
    frame = surveys_frame(surveys)
    detector = PersonalizedDetector(StubModel(), PERSONAL, SCORING, name="personal")
    out = detector.run(types.SimpleNamespace(person=PERSON, surveys=frame), steps_frame(steps))
    fire = [int(flag) for flag in out["fire"].to_numpy()]
    assert len(fire) == len(steps)
    labelled = len(_labelled_surveys(frame, PERSONAL.triggers))
    if PERSON not in detector.fitted:
        return {"labelled": labelled, "fitted": False, "fit_time_ms": None, "offset": 0.0, "used": 0, "fire": fire}
    fitted = detector.fitted[PERSON]
    assert fitted["threshold"] == THRESHOLD, "the model threshold must stay unchanged"
    return {
        "labelled": labelled,
        "fitted": True,
        "fit_time_ms": epoch_ms(detector.fit_time[PERSON]),
        "offset": float(fitted["offset"]),
        "used": int(fitted["n_used"]),
        "fire": fire,
    }


def label_mu(arousal):
    """The centre of the synthetic probabilities: high labels lean high, low labels low, unlabelled sit at 0.5."""
    if arousal is None or arousal == 50:
        return 0.5
    return 0.6 if arousal > 50 else 0.4


def draw_p(rng, mu, noise, null_rate):
    """A probability around mu (logit noise), rounded and kept off 0 and 1; None for a not-worn step."""
    if null_rate and rng.random() < null_rate:
        return None
    logit = math.log(mu / (1 - mu)) + (rng.gauss(0.0, noise) if noise else 0.0)
    p = 1 / (1 + math.exp(-logit))
    return round(min(max(p, 1e-6), 1 - 1e-6), DECIMALS)


def grid(start, stop):
    """Every 30 s grid time from start to stop, both ends included (start and stop are on the grid)."""
    return list(range(start, stop + 1, STEP_MS))


def window_times(ref_ms):
    """The hit window with one grid step beyond each end, so the excluded neighbours are in the recorded steps."""
    return grid(ref_ms - HIT_BEFORE_MS - STEP_MS, ref_ms + HIT_AFTER_MS + STEP_MS)


def build_case(name, rng, surveys, *, overrides=None, skipped=(), noise=0.0, null_rate=0.0, gap_rate=0.0):
    """One case: steps around each survey, then the stretch after the fit, then the gaps. The expected output comes
    from the detector run on exactly the recorded steps."""
    overrides = overrides or {}
    ordered = sorted((s for s in surveys if s["ref_ms"] is not None), key=lambda s: s["ref_ms"])
    values = {}

    def value(t, mu):
        if t not in values:
            values[t] = overrides[t] if t in overrides else draw_p(rng, mu, noise, null_rate)
        return values[t]

    for survey in ordered:
        if survey["ref_ms"] in skipped:
            continue
        for t in window_times(survey["ref_ms"]):
            value(t, label_mu(survey["arousal"]))
    first = run_detector(ordered, [(t, values[t]) for t in sorted(values)])
    if first["fitted"]:
        fit_ms = first["fit_time_ms"]
        start = -(-(fit_ms - PRE_FIT_MS) // STEP_MS) * STEP_MS
        for t in grid(start, fit_ms + POST_FIT_MS):
            value(t, 0.5)
    kept = [t for t in sorted(values) if not gap_rate or rng.random() >= gap_rate]
    steps = [(t, values[t]) for t in kept]
    assert steps, f"{name}: no steps recorded"
    return {
        "name": name,
        "steps": [[t, p] for t, p in steps],
        "surveys": ordered,
        "expected": run_detector(ordered, steps),
    }


def hourly(count, *, triggers=("RANDOM", "ALERT", "MANUAL"), answer_after=MINUTE_MS, arousal=None):
    """count valid surveys one hour apart; two in three are high, so the fitted offset is not zero by symmetry."""
    rows = []
    for index in range(count):
        ref = T0_MS + index * HOUR_MS
        label = arousal(index) if arousal else (20 if index % 3 == 0 else 80)
        rows.append(row(triggers[index % len(triggers)], ref, ref + answer_after, label))
    return rows


def ref_of(index):
    return T0_MS + index * HOUR_MS


def exclusions_surveys():
    """Twenty valid surveys with excluded rows interleaved half an hour after valid ones."""
    extras = [
        row("RANDOM", ref_of(4) + 30 * MINUTE_MS, ref_of(4) + 31 * MINUTE_MS, 50),
        row("ALERT", ref_of(9) + 30 * MINUTE_MS, ref_of(9) + 31 * MINUTE_MS, 50),
        row("MODEL", ref_of(6) + 30 * MINUTE_MS, ref_of(6) + 31 * MINUTE_MS, 90),
        row("OTHER", ref_of(12) + 30 * MINUTE_MS, ref_of(12) + 31 * MINUTE_MS, 10),
        row("RANDOM", ref_of(15) + 30 * MINUTE_MS, None, None),
        row("MANUAL", ref_of(17) + 30 * MINUTE_MS, None, None),
        row("ALERT", ref_of(2) + 30 * MINUTE_MS, None, 70),
        row("MANUAL", ref_of(14) + 30 * MINUTE_MS, ref_of(14) + 31 * MINUTE_MS, None),
    ]
    return hourly(20) + extras


def grid_overrides(start, stop, value):
    return {t: value for t in grid(start, stop)}


def hand_made_cases(rng):
    """Cases written by hand, one per rule of the spec, plus the boundary cases."""
    cases = []

    def add(name, surveys, **options):
        cases.append(build_case(name, rng, surveys, **options))

    add("twelve_labelled", hourly(12))
    add("nineteen_labelled", hourly(19))
    add("twenty_with_exclusions", exclusions_surveys())
    add("window_without_steps", hourly(20), skipped={ref_of(3), ref_of(7), ref_of(11)})
    add("all_high_labels", hourly(20, arousal=lambda i: 60 + 2 * i))
    add("all_low_labels", hourly(20, arousal=lambda i: 2 * i))
    add("fit_time_from_ref_plus_3min", hourly(20, answer_after=MINUTE_MS))
    add("fit_time_from_answer", hourly(20, answer_after=20 * MINUTE_MS))

    # Survey 0: the window's end steps are in, the steps just outside are high and must not count.
    edge = {t: 0.2 for t in window_times(ref_of(0))}
    edge[ref_of(0) - HIT_BEFORE_MS] = 0.9
    edge[ref_of(0) + HIT_AFTER_MS] = 0.7
    edge[ref_of(0) - HIT_BEFORE_MS - STEP_MS] = 0.999
    edge[ref_of(0) + HIT_AFTER_MS + STEP_MS] = 0.9999
    add("window_edges", hourly(20), overrides=edge)

    # Survey 19 is answered 30 min after its prompt: the fit time is that answer, and the next steps are shifted.
    boundary = hourly(20, arousal=lambda i: 90)
    boundary[19]["answered_ms"] = ref_of(19) + 30 * MINUTE_MS
    add("fit_time_boundary", boundary)

    # Surveys 19 and 20 share an answer time: the answer order (then the ref order) decides which one is used.
    ties = hourly(21)
    ties[19]["answered_ms"] = ref_of(20) + MINUTE_MS
    ties[20]["answered_ms"] = ref_of(20) + MINUTE_MS
    add("answered_ties", ties)

    fit_ms = ref_of(19) + HIT_AFTER_MS
    zero_one = {}
    zero_one.update(grid_overrides(window_times(ref_of(0))[0], window_times(ref_of(0))[-1], 1.0))
    zero_one.update(grid_overrides(window_times(ref_of(1))[0], window_times(ref_of(1))[-1], 0.0))
    zero_one.update(grid_overrides(window_times(ref_of(2))[0], window_times(ref_of(2))[-1], 0.0))
    zero_one[ref_of(2)] = 0.99
    zero_one[ref_of(2) - 5 * MINUTE_MS] = 1.0
    zero_one.update({fit_ms + 30_000: 0.0, fit_ms + 60_000: 1.0, fit_ms + 90_000: 0.0, fit_ms + 120_000: 1.0})
    add("zero_and_one_probabilities", hourly(20), overrides=zero_one)

    nulls = {}
    nulls.update({t: None for t in window_times(ref_of(2))})
    for offset, t in enumerate(window_times(ref_of(3))):
        nulls[t] = None if offset % 2 == 0 else 0.7
    nulls[ref_of(4) - HIT_BEFORE_MS] = None
    nulls.update({fit_ms + 30_000: None, fit_ms + 60_000: None, fit_ms + 90_000: 0.7})
    add("null_probabilities", hourly(20), overrides=nulls)

    model_rows = [
        row("MODEL" if index % 2 else "OTHER", ref_of(index), ref_of(index) + MINUTE_MS, 90 if index % 3 else 20)
        for index in range(25)
    ]
    add("only_model_and_other", model_rows)
    return cases


def random_surveys(rng):
    """25 to 40 surveys with mixed triggers, ties in the reference time, some missing answers and some dropped rows."""
    rows = []
    ref = T0_MS + rng.randrange(0, 48) * 30 * MINUTE_MS
    for index in range(rng.randint(MIN_RANDOM_SURVEYS, MAX_RANDOM_SURVEYS)):
        if index == 0 or rng.random() >= 0.1:
            ref += rng.randint(20, 180) * MINUTE_MS
        trigger = rng.choices(["RANDOM", "ALERT", "MANUAL", "MODEL", "OTHER"], weights=[40, 20, 20, 10, 10])[0]
        if rng.random() < 0.03:
            rows.append(row(trigger, None, ref + MINUTE_MS, rng.randint(0, 100)))
        elif rng.random() < 0.04:
            rows.append(row(trigger, ref, None, None))
        else:
            arousal = 50 if rng.random() < 0.12 else rng.randint(0, 100)
            rows.append(row(trigger, ref, ref + rng.randint(1, 20) * MINUTE_MS, arousal))
    return rows


def random_cases(rng):
    return [
        build_case(
            f"random_{number:02d}",
            rng,
            random_surveys(rng),
            noise=LOGIT_NOISE,
            null_rate=RANDOM_NULL_RATE,
            gap_rate=RANDOM_GAP_RATE,
        )
        for number in range(RANDOM_CASES)
    ]


def compact(value):
    return json.dumps(value, sort_keys=True, separators=(",", ":"), allow_nan=False)


def provenance():
    commit = subprocess.run(
        ["git", "rev-parse", "HEAD"], cwd=PROJECT_ROOT, capture_output=True, text=True, check=True
    ).stdout.strip()
    return {
        "generator": "generate_personal_golden.py",
        "uni_ml_project_commit": commit,
        "numpy": np.__version__,
        "pandas": pd.__version__,
        "python": sys.version.split()[0],
        "seed": SEED,
        "step_ms": STEP_MS,
        "threshold": THRESHOLD,
        "rounding": f"probabilities rounded to {DECIMALS} decimals",
        "configs": {"personal": asdict(PERSONAL), "scoring": asdict(SCORING)},
        "steps": "the recorded steps are the detector's input: the hit windows with one step beyond each end, the "
        "stretch from 5 min before to 30 min after the fit time, and random gaps",
    }


def write(cases):
    lines = ['{"provenance":' + compact(provenance()) + ",", '"cases":[']
    for number, case in enumerate(cases):
        separator = "," if number < len(cases) - 1 else ""
        lines.append(compact(case) + separator)
    lines.append("]}")
    text = "\n".join(lines) + "\n"
    OUT_PATH.write_text(text, encoding="utf-8")


def main():
    rng = random.Random(SEED)
    cases = hand_made_cases(rng) + random_cases(rng)
    write(cases)
    fitted = sum(1 for case in cases if case["expected"]["fitted"])
    steps = sum(len(case["steps"]) for case in cases)
    print(f"cases={len(cases)} fitted={fitted} steps={steps}")
    print(f"used={sorted(case['expected']['used'] for case in cases if case['expected']['fitted'])}")
    size = OUT_PATH.stat().st_size
    assert size < MAX_JSON_BYTES, f"{OUT_PATH.name} is {size} bytes"
    print(f"wrote {OUT_PATH.name}: {size} bytes")


if __name__ == "__main__":
    main()
