"""Golden vectors for the phone's model alert filters (arousal test, spec 2.6).

Runs the real replay/filters.py classes (ActivityMute, Persistence, events_from_fire, Cooldown) with their default
configs on synthetic verdict sequences, and writes the alert times of every stage and of all 8 switch combinations.
ModelFiltersGoldenTest (Kotlin) must reproduce them exactly. Synthetic data only: nothing here reads the project's
data, notebooks or reports.

Run from the uni-ml-project root:
    cd /home/orion/Work/thelpy/uni-ml-project && uv run python <absolute path of this file>
"""

from __future__ import annotations

import json
import random
import subprocess
import sys
from dataclasses import asdict
from pathlib import Path

PROJECT_ROOT = Path.cwd().resolve()
if not (PROJECT_ROOT / "replay" / "filters.py").is_file():
    raise SystemExit("run from the uni-ml-project root: cd <uni-ml-project> && uv run python <this file>")
sys.path.insert(0, str(PROJECT_ROOT))

import numpy as np  # noqa: E402
import pandas as pd  # noqa: E402

from replay.config import CooldownCfg, MuteCfg, PersistenceCfg  # noqa: E402
from replay.filters import ActivityMute, Cooldown, Persistence, events_from_fire  # noqa: E402
from replay.stream import to_ns  # noqa: E402

OUT_PATH = Path(__file__).resolve().with_name("filter_golden.json")
SEED = 20261128
RANDOM_SEQUENCES = 150
MIN_STEPS = 50
MAX_STEPS = 400
STEP_MS = 30_000
NS_PER_MS = 1_000_000
# Only fired, worn and motion reach the filters; probability and motion are rounded so the JSON stays under 1 MB.
DECIMALS = 4
MOTION_SPIKES = (10.0, 10.0001, 11.5, 25.0)
# Pattern letters: F fired, _ worn and not fired, x not worn; "." is a missing step (no verdict at that time).
PATTERN_CODES = {"F": (True, True), "_": (False, True), "x": (False, False)}
MUTE = MuteCfg()
PERSISTENCE = PersistenceCfg()
COOLDOWN = CooldownCfg()


def rounded(value):
    return None if value is None else round(float(value), DECIMALS)


def make_row(t, fired=False, worn=True, motion=None, probability=None):
    """One verdict: (t_ms, fired, worn, probability, motion). Not worn means no probability."""
    if fired and not worn:
        raise ValueError("a fired step must be worn")
    if not worn:
        probability = None
    elif probability is None:
        probability = 0.8 if fired else 0.2
    return (t, fired, worn, rounded(probability), rounded(motion))


def pattern_rows(pattern, motion=None):
    """One verdict per 30 s character, from t = 0. Motion is keyed by the character index."""
    motion = motion or {}
    return [
        make_row(index * STEP_MS, *PATTERN_CODES[code], motion=motion.get(index))
        for index, code in enumerate(pattern)
        if code != "."
    ]


def timed_rows(entries):
    """Verdicts at given times: (t_ms, code) or (t_ms, code, motion)."""
    return [make_row(entry[0], *PATTERN_CODES[entry[1]], motion=entry[2] if len(entry) > 2 else None) for entry in entries]


def hand_made():
    return [
        ("empty", []),
        ("single_fired", pattern_rows("F")),
        ("persistence_FF_F", pattern_rows("FF_F")),
        ("persistence_FFF", pattern_rows("FFF")),
        ("persistence_F_FF", pattern_rows("F_FF")),
        ("persistence_FF__FF", pattern_rows("FF__FF")),
        ("persistence_FFF_F", pattern_rows("FFF_F")),
        ("gap_FF.F", pattern_rows("FF.F")),
        ("gap_F.FF", pattern_rows("F.FF")),
        ("gap_FF..FF", pattern_rows("FF..FF")),
        ("gap_FFF.F", pattern_rows("FFF.F")),
        ("run_breaks_at_60s_gap", timed_rows([(0, "F"), (30_000, "F"), (90_000, "F"), (120_000, "F")])),
        ("run_continues_at_30s", timed_rows([(0, "F"), (30_000, "F"), (60_000, "F")])),
        ("starts_with_gap", timed_rows([(0, "x"), (60_000, "F"), (90_000, "F"), (120_000, "F")])),
        ("not_worn_inside_run", pattern_rows("FxFF", motion={1: 3.0})),
        ("motion_exactly_10_not_high", pattern_rows("F", motion={0: 10.0})),
        ("motion_10_0001_mutes", pattern_rows("F", motion={0: 10.0001})),
        ("high_at_t_minus_10min_kept", timed_rows([(0, "_", 11.0), (600_000, "F")])),
        ("high_at_t_minus_10min_plus_30s_muted", timed_rows([(30_000, "_", 11.0), (600_000, "F")])),
        ("high_on_fired_step_muted", timed_rows([(0, "F", 11.0)])),
        ("high_on_not_worn_mutes_later", timed_rows([(0, "x", 11.0), (30_000, "F"), (60_000, "F")])),
        ("mute_persistence_FFF_FFF", pattern_rows("FFF_FFF", motion={0: 11.0, 1: 11.0, 2: 11.0, 3: 11.0})),
        (
            "cooldown_30min_exact",
            timed_rows([(0, "F"), (900_000, "F"), (1_800_000, "F"), (3_570_000, "F"), (5_400_000, "F")]),
        ),
        (
            "cooldown_29m30_dropped",
            timed_rows([(0, "F"), (1_770_000, "F"), (3_600_000, "F"), (5_370_000, "F"), (7_200_000, "F")]),
        ),
        ("cooldown_chain_30min", timed_rows([(0, "F"), (1_800_000, "F"), (3_600_000, "F"), (5_400_000, "F")])),
        ("shuffled_input", list(reversed(pattern_rows("FFF_FF_F")))),
    ]


def next_mode(rng):
    draw = rng.random()
    if draw < 0.10:
        return "burst", rng.randint(1, 8)
    if draw < 0.16:
        return "not_worn", rng.randint(1, 10)
    return "idle", rng.randint(1, 15)


def random_motion(rng, worn):
    if not worn:
        return None if rng.random() < 0.5 else rng.uniform(0.0, 12.0)
    draw = rng.random()
    if draw < 0.05:
        return None
    if draw < 0.09:
        return rng.choice(MOTION_SPIKES)
    return rng.uniform(0.0, 5.0)


def random_rows(rng):
    """A run of verdicts: bursts of fired steps, idle stretches, not-worn stretches, mostly 30 s apart."""
    rows = []
    t = 0
    mode, left = "idle", 0
    for _ in range(rng.randint(MIN_STEPS, MAX_STEPS)):
        if left == 0:
            mode, left = next_mode(rng)
        left -= 1
        worn = mode != "not_worn"
        fired = mode == "burst"
        probability = rng.uniform(0.6, 0.99) if fired else rng.uniform(0.0, 0.59) if worn else None
        rows.append(make_row(t, fired, worn, random_motion(rng, worn), probability))
        t += STEP_MS * rng.randint(2, 20) if rng.random() < 0.05 else STEP_MS
    return rows


def frames(rows):
    """The steps and the stream DataFrames of the replay, sorted by time (the replay's order)."""
    ordered = sorted(rows, key=lambda row: row[0])
    index = pd.DatetimeIndex(pd.to_datetime([row[0] for row in ordered], unit="ms", utc=True))
    steps = pd.DataFrame(
        {
            "fire": np.array([row[1] for row in ordered], dtype=bool),
            "score": np.array([np.nan if row[3] is None else row[3] for row in ordered], dtype=float),
        },
        index=index,
    )
    stream = pd.DataFrame(
        {"motion": np.array([np.nan if row[4] is None else row[4] for row in ordered], dtype=float)},
        index=index,
    )
    return steps, stream


def ms_list(times):
    if len(times) == 0:
        return []
    return [int(ns) // NS_PER_MS for ns in to_ns(times)]


def run_filters(steps, stream, mute, persistence, cooldown):
    """Alert times (epoch ms) in the replay's order: mute, persistence, rising edges, cooldown."""
    current = steps
    if mute:
        current = ActivityMute(MUTE).apply(current, stream)
    if persistence:
        current = Persistence(PERSISTENCE).apply(current, stream)
    events = events_from_fire(current)
    if cooldown:
        events = Cooldown(COOLDOWN).apply(events)
    return ms_list(events["t"])


def golden_entry(name, rows):
    steps, stream = frames(rows)
    combos = {}
    for mute in (False, True):
        for persistence in (False, True):
            for cooldown in (False, True):
                key = f"m{int(mute)}p{int(persistence)}c{int(cooldown)}"
                combos[key] = run_filters(steps, stream, mute, persistence, cooldown)
    stages = {
        "raw": combos["m0p0c0"],
        "persistence": combos["m0p1c0"],
        "mute_persistence": combos["m1p1c0"],
        "mute_persistence_cooldown": combos["m1p1c1"],
    }
    if run_filters(steps, stream, False, False, False) != stages["raw"]:
        raise RuntimeError(f"{name}: raw stage is not the plain edges")
    return {
        "name": name,
        "steps": [[row[0], int(row[1]), int(row[2]), row[3], row[4]] for row in rows],
        "scored": sum(1 for row in rows if row[2]),
        "fired": sum(1 for row in rows if row[1]),
        **stages,
        "combos": combos,
    }


def compact(value):
    return json.dumps(value, sort_keys=True, separators=(",", ":"), allow_nan=False)


def provenance():
    commit = subprocess.run(
        ["git", "rev-parse", "HEAD"], cwd=PROJECT_ROOT, capture_output=True, text=True, check=True
    ).stdout.strip()
    return {
        "generator": "generate_filter_golden.py",
        "uni_ml_project_commit": commit,
        "numpy": np.__version__,
        "pandas": pd.__version__,
        "python": sys.version.split()[0],
        "seed": SEED,
        "step_ms": STEP_MS,
        "t_ms": "relative to each sequence's origin; the filters use only differences and the grid from the first step",
        "rounding": f"probability and motion rounded to {DECIMALS} decimals before use",
        "configs": {
            "mute": asdict(MUTE),
            "persistence": asdict(PERSISTENCE),
            "cooldown": asdict(COOLDOWN),
        },
    }


def write(entries):
    lines = ['{"provenance":' + compact(provenance()) + ",", '"sequences":[']
    for number, entry in enumerate(entries):
        separator = "," if number < len(entries) - 1 else ""
        lines.append(compact(entry) + separator)
    lines.append("]}")
    OUT_PATH.write_text("\n".join(lines) + "\n", encoding="utf-8")


def main():
    rng = random.Random(SEED)
    cases = hand_made() + [(f"random_{number:03d}", random_rows(rng)) for number in range(RANDOM_SEQUENCES)]
    entries = [golden_entry(name, rows) for name, rows in cases]
    write(entries)
    stages = ("raw", "persistence", "mute_persistence", "mute_persistence_cooldown")
    print(f"sequences={len(entries)} steps={sum(len(entry['steps']) for entry in entries)}")
    print(f"scored={sum(entry['scored'] for entry in entries)} fired={sum(entry['fired'] for entry in entries)}")
    for stage in stages:
        print(f"{stage}: alerts={sum(len(entry[stage]) for entry in entries)}")
    for key in entries[0]["combos"]:
        print(f"combo {key}: alerts={sum(len(entry['combos'][key]) for entry in entries)}")
    print(f"wrote {OUT_PATH.name}: {OUT_PATH.stat().st_size} bytes")


if __name__ == "__main__":
    main()
