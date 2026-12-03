"""Golden fixtures for the Kotlin arousal engine (wear/src/debug/.../arousal/engine), from the uni-ml-project reference.

Run from uni-ml-project (it imports replay.* and sensor_features from there):

    cd /home/orion/Work/thelpy/uni-ml-project && uv run python <abs path>/generate_golden.py

Writes into golden/ next to this file. Synthetic data only: nothing is read from uni-ml-project's data/.
Part 1 (this section): filter constants with provenance and the numerics cases (golden/constants.json,
golden/numerics.json.gz). Part 2: the synthetic raw scenarios run through the real replay code path.
"""

from __future__ import annotations

import bisect
import gzip
import json
import math
import platform
import subprocess
import sys
import tempfile
import zipfile
from collections.abc import Callable
from dataclasses import dataclass, field
from decimal import ROUND_HALF_UP, Decimal
from pathlib import Path

import numpy as np
import pandas as pd
import scipy
from scipy import signal

REF = Path("/home/orion/Work/thelpy/uni-ml-project")
sys.path.insert(0, str(REF))
sys.path.insert(0, str(REF / "src"))

import sensor_features as sf  # noqa: E402
from replay import app_rule  # noqa: E402
from replay import detectors, model_spec, raw_features  # noqa: E402
from replay import pdev as pdev_mod  # noqa: E402
from replay import stream as stream_mod  # noqa: E402
from replay.config import RawCfg  # noqa: E402
from replay.rawstore import STREAMS, RawStore  # noqa: E402

OUT = Path(__file__).resolve().parent / "golden"


# ---------------------------------------------------------------------------------------------------------------------
# JSON helpers: NaN is written as null (strict JSON), floats with repr (round-trip exact)
# ---------------------------------------------------------------------------------------------------------------------
def _clean(value):
    if isinstance(value, dict):
        return {k: _clean(v) for k, v in value.items()}
    if isinstance(value, (list, tuple)):
        return [_clean(v) for v in value]
    if isinstance(value, np.ndarray):
        return _clean(value.tolist())
    if isinstance(value, (np.floating, float)):
        f = float(value)
        return None if math.isnan(f) else f
    if isinstance(value, (np.integer,)):
        return int(value)
    if isinstance(value, (np.bool_,)):
        return bool(value)
    return value


def _write_json(path: Path, data, gz: bool = False) -> None:
    text = json.dumps(_clean(data), allow_nan=False, separators=(",", ":"))
    if gz:
        path.write_bytes(gzip.compress(text.encode(), mtime=0))
    else:
        path.write_text(text + "\n", encoding="utf-8")


def _commit() -> str:
    try:
        return subprocess.run(["git", "-C", str(REF), "rev-parse", "HEAD"], capture_output=True, text=True,
                              check=True).stdout.strip()
    except (OSError, subprocess.CalledProcessError):
        return "unknown"


# ---------------------------------------------------------------------------------------------------------------------
# Part 1: constants and numerics
# ---------------------------------------------------------------------------------------------------------------------
SOS_GRAVITY = signal.butter(sf.ACC_GRAVITY_ORDER, sf.ACC_GRAVITY_CUT_HZ, btype="low", fs=sf.ACC_GRID_HZ, output="sos")
SOS_PPG = signal.butter(3, sf.PPG_BAND_HZ, btype="bandpass", fs=sf.PPG_FS, output="sos")


def constants() -> dict:
    return {
        "provenance": {
            "numpy": np.__version__, "pandas": pd.__version__, "scipy": scipy.__version__,
            "python": platform.python_version(), "uni_ml_project_commit": _commit(),
            "generator": "wear/src/testDebug/resources/arousal/generate_golden.py",
            "sos_gravity": "scipy.signal.butter(2, 0.3, btype='low', fs=50, output='sos')",
            "sos_ppg": "scipy.signal.butter(3, (0.7, 3.5), btype='bandpass', fs=25, output='sos')",
            "zi": "scipy.signal.sosfilt_zi(sos)",
        },
        "sos_gravity": SOS_GRAVITY, "sos_gravity_zi": signal.sosfilt_zi(SOS_GRAVITY),
        "sos_ppg": SOS_PPG, "sos_ppg_zi": signal.sosfilt_zi(SOS_PPG),
    }


def _grid_cases() -> list[dict]:
    """pandas' grid offsets: index[0] + to_timedelta(np.arange(0.0, t_last + 1e-9, step), unit='s') - index[0]."""
    cases = []
    for step in (1.0 / sf.ACC_GRID_HZ, 1.0 / sf.PPG_FS):
        for t_last in (0.0, 0.019, 0.02, 0.5, 10.02, 87.654, 149.96, 149.98, 149.999):
            grid_t = np.arange(0.0, t_last + 1e-9, step)
            offsets = pd.to_timedelta(grid_t, unit="s").as_unit("ns").asi8
            cases.append({"step_s": step, "t_last_s": t_last, "offsets_ns": offsets})
    return cases


def _resample_cases(rng: np.random.Generator) -> list[dict]:
    """sensor_features._resample on irregular epoch-ms stamps with gaps and NaN rows (2 columns)."""
    cases = []
    base_ms = 1_764_662_400_000
    for step, n, gap_every in ((0.02, 900, 97), (0.04, 600, 61), (0.02, 1, 0), (0.02, 2, 0), (0.04, 40, 7)):
        deltas = rng.integers(15, 26, n).astype(np.int64)
        if gap_every:
            deltas[::gap_every] += rng.integers(400, 1500, deltas[::gap_every].size)
        ms = base_ms + np.cumsum(deltas)
        values = rng.normal(0.0, 1.0, (n, 2)).round(4)
        if n > 10:
            values[rng.integers(0, n, max(1, n // 50)), rng.integers(0, 2)] = np.nan
        index = pd.DatetimeIndex(pd.to_datetime(ms, unit="ms")).as_unit("ns")
        grid, out = sf._resample(index, values, step)
        cases.append({"step_s": step, "ts_ns": index.asi8, "values": values.T, "grid_ns": grid.as_unit("ns").asi8,
                      "out": out.T})
    return cases


def _sosfilt_cases(rng: np.random.Generator) -> list[dict]:
    cases = []
    for name, sos in (("gravity", SOS_GRAVITY), ("ppg", SOS_PPG)):
        for n in (10, 600):
            x = np.cumsum(rng.normal(0.0, 1.0, n)) + 9.81
            cases.append({"filter": name, "x": x, "y": sf._causal_filter(sos, x)})
    return cases


def _peak_cases(rng: np.random.Generator) -> list[dict]:
    """scipy.signal.find_peaks(x, distance=d, prominence=p): random, plateaus, edges and equal heights."""
    fixed = [
        ("plateau even", [0, 1, 1, 0, 2, 2, 2, 2, 0]),
        ("plateau odd", [0, 1, 1, 1, 0, 3, 3, 3, 0]),
        ("edge plateaus", [1, 1, 0, 2, 0, 1, 1]),
        ("edge peaks", [5, 0, 1, 0, 5]),
        ("flat", [2, 2, 2, 2, 2]),
        ("plateau then rise", [0, 2, 2, 3, 0]),
        ("plateau dip", [0, 2, 2, 1, 2, 2, 0]),
        ("equal heights", [0, 1, 0, 1, 0, 1, 0, 1, 0, 1, 0]),
        ("equal heights wide", [0, 5, 0, 0, 5, 0, 0, 5, 0, 0, 5, 0]),
        ("nested prominence", [0, 3, 1, 2, 1, 5, 0, 4, 2, 4, 0]),
        ("short", [1, 2]),
        ("empty", []),
    ]
    long_ties = np.round(np.sin(np.arange(400) * 2 * np.pi / 7.3) * 3.0)
    random_x = [np.round(rng.normal(0.0, 1.0, 300), 2), np.cumsum(rng.normal(0.0, 1.0, 1000)), long_ties]
    cases = []
    for note, x in fixed:
        for distance in (1, 2, 3):
            for prominence in (0.0, 0.5):
                cases.append((note, np.asarray(x, dtype=float), distance, prominence))
    for k, x in enumerate(random_x):
        for distance in (1, 3, 8):
            for prominence in (0.0, 0.5 * float(np.std(x))):
                cases.append((f"random {k}", x, distance, prominence))
    out = []
    for note, x, distance, prominence in cases:
        peaks, _ = signal.find_peaks(x, distance=distance, prominence=prominence)
        out.append({"note": note, "x": x, "distance": distance, "prominence": prominence, "peaks": peaks})
    return out


def _stats_cases(rng: np.random.Generator) -> list[dict]:
    """numpy mean (pairwise sum), std ddof 0 and 1, percentile (linear) and median, as sensor_features uses them."""
    out = []
    for n in (1, 2, 3, 7, 8, 9, 16, 127, 128, 129, 300, 1000, 7500):
        x = rng.normal(0.0, 1.0, n) * 10.0 ** rng.integers(-2, 4)
        out.append({"x": x, "mean": sf._mean(x), "std0": sf._std(x), "std1": sf._std(x, ddof=1),
                    "p10": sf._pct(x, 10), "p50": sf._pct(x, 50), "p90": sf._pct(x, 90), "median": float(np.median(x))})
    return out


def _group_cases(rng: np.random.Generator) -> list[dict]:
    """pandas Series.groupby(index.floor('s')).var(ddof=0) and .std(ddof=1), on a sorted ns index."""
    out = []
    for n in (1, 5, 400, 3000):
        ns = 1_764_662_400_000_000_000 + np.cumsum(rng.integers(5, 60, n)) * 1_000_000
        values = rng.normal(0.0, 1.0, n) * 3.0
        if n > 10:
            values[rng.integers(0, n, n // 40)] = np.nan
        index = pd.DatetimeIndex(pd.to_datetime(ns, unit="ns"))
        s = pd.Series(values, index=index)
        groups = s.groupby(index.floor("s"))
        var0 = groups.var(ddof=0)
        std1 = groups.std(ddof=1)
        out.append({"ts_ns": ns, "values": values, "keys_ns": pd.DatetimeIndex(var0.index).as_unit("ns").asi8,
                    "var0": var0.to_numpy(float), "std1": std1.to_numpy(float)})
    return out


def _rank_cases(rng: np.random.Generator) -> list[dict]:
    out = []
    for n in (0, 1, 2, 10, 59, 60):
        x = rng.normal(0.0, 1.0, n)
        for p in (0.5, 0.9, 1.0):
            out.append({"x": x, "p": p, "value": app_rule.percentile_nearest_rank(x, p)})
    return out


def numerics() -> dict:
    rng = np.random.default_rng(20261128)
    return {"grid": _grid_cases(), "resample": _resample_cases(rng), "sosfilt": _sosfilt_cases(rng),
            "find_peaks": _peak_cases(rng), "stats": _stats_cases(rng), "group_var": _group_cases(rng),
            "nearest_rank": _rank_cases(rng)}


def write_part1() -> None:
    OUT.mkdir(parents=True, exist_ok=True)
    _write_json(OUT / "constants.json", constants())
    _write_json(OUT / "numerics.json.gz", numerics(), gz=True)


# ---------------------------------------------------------------------------------------------------------------------
# Part 2: synthetic raw scenarios through the real replay code (RawStore, raw_features, pdev, model_spec)
# ---------------------------------------------------------------------------------------------------------------------
MODEL_PATH = Path(__file__).resolve().parents[3] / "debug" / "assets" / "arousal" / "app_field.json"
WARSAW = "Europe/Warsaw"
MINUTE_MS = 60_000
STEP_MS = 30_000
RAW_HEADER = "file_ms,stream,ts,v0,v1,v2"
ZIP_HEADER = "stream,ts," + ",".join(f"v{i}" for i in range(16))
GRAVITY = 9.8067  # m/s^2 of the synthetic watch
WALK_HZ = 2.0  # cadence of the synthetic wearer
PRESSURE_HPA = 1013.2
PULSE_BASE = 2_100_000.0  # PPG green counts without a beat
PULSE_AMP = 2000.0
PULSE_SIGMA_S = 0.1
PULSE_NOISE = 25.0
PPG_REACH = 12  # samples either side of a beat that get its bump (4.5 sigma at 25 Hz, rounded up)
DUP_DELTA = {"acc": 0.37, "acc_s": 0.37, "gyr": 0.37, "grav": 0.37, "ppg": 11.0, "prs": 0.25, "lux": 3.0,
             "stp": 1.0}  # value change of a same-timestamp duplicate
HOUR_BURSTS = tuple((m * 60.0, m * 60.0 + 180.0) for m in (0, 12, 24, 36, 48, 60, 72))
CHARGER_OFF_WRIST = ((240.0, 600.0),)  # the charger plan's off-wrist span (seconds from its first file minute)
CHARGER_WALKS = ((60.0, 90.0), (660.0, 690.0))
Spans = tuple[tuple[float, float], ...]


def fmt4(value) -> str:
    """A value as the watch writes it: at most 4 decimals (half-up), trailing zeros dropped, no exponent, no -0."""
    text = format(Decimal(repr(float(value))).quantize(Decimal("0.0001"), rounding=ROUND_HALF_UP), "f")
    if "." in text:
        text = text.rstrip("0").rstrip(".")
    return "0" if text in ("", "-0") else text


def _cell(value) -> str:
    number = float(value)
    return "NaN" if math.isnan(number) else repr(number)


def _warsaw_ms(day: str, clock: str) -> int:
    """Epoch ms of a Warsaw wall-clock time."""
    return pd.Timestamp(f"{day} {clock}", tz=WARSAW).value // 1_000_000


def _timeline(t0_ms: int, seconds: float, hz: float) -> np.ndarray:
    """Epoch ms of the samples of one stream at hz, from t0 (whole ms for 50, 25, 1 and 0.2 Hz)."""
    n = round(seconds * hz)
    return t0_ms + np.round(np.arange(n) * 1000.0 / hz).astype(np.int64)


def _spans_in(rel: np.ndarray, spans: Spans) -> np.ndarray:
    """True where a time (seconds from the scenario start) lies in one of the [start, stop) spans."""
    inside = np.zeros(rel.shape, dtype=bool)
    for start, stop in spans:
        inside |= (rel >= start) & (rel < stop)
    return inside


def _take(column, index):
    return column if isinstance(column, str) else np.asarray(column)[index]


def _shift(column, delta):
    return column if isinstance(column, str) else np.asarray(column) + delta


class Recorder:
    """The raw rows of one scenario. A row goes in the file of its own minute, or in the next file when late."""

    def __init__(self) -> None:
        self._parts: list[pd.DataFrame] = []
        self._seq = 0

    def add(self, stream: str, ts_ms: np.ndarray, *columns, late: bool = False) -> None:
        """Rows of one stream: epoch ms, then up to three value columns (arrays, or one string for a constant)."""
        ts = np.asarray(ts_ms, dtype=np.int64)
        n = ts.size
        if n == 0:
            return
        cells = {}
        for i in range(3):
            if i >= len(columns):
                cells[f"v{i}"] = [""] * n
            elif isinstance(columns[i], str):
                cells[f"v{i}"] = [columns[i]] * n
            else:
                cells[f"v{i}"] = [fmt4(v) for v in np.asarray(columns[i], dtype=float)]
        file_ms = ts - ts % MINUTE_MS + (MINUTE_MS if late else 0)
        self._parts.append(pd.DataFrame({"file_ms": file_ms, "ts": ts, "late": late,
                                         "seq": np.arange(self._seq, self._seq + n), "stream": stream, **cells}))
        self._seq += n

    def table(self) -> pd.DataFrame:
        """Every row in file order: a file's rows by ts (ties in arrival order), its late rows last in arrival order."""
        frame = pd.concat(self._parts, ignore_index=True)
        ts_key = np.where(frame["late"], 0, frame["ts"])
        frame = frame.assign(ts_key=ts_key).sort_values(["file_ms", "late", "ts_key", "seq"], kind="stable")
        return frame.drop(columns="ts_key").reset_index(drop=True)


@dataclass
class Plan:
    """One synthetic recording. Times are seconds from the first file minute."""

    name: str
    description: str
    day: str  # Warsaw calendar day
    start: str  # Warsaw clock time of the first file minute
    minutes: int  # file minutes; the step grid runs one minute further
    refresh_ms: int
    walk: Callable[[np.ndarray], np.ndarray]  # walking amplitude 0..1 by time
    hr: Callable[[np.ndarray], np.ndarray]  # heart rate in bpm by time
    prs_slope: float = 0.0  # hPa per second
    stp_base: int = 1234
    stp_rate: float = 0.0  # steps per second
    stp_reset: tuple[float, int] | None = None  # the counter drops to this value at this time, then rises
    lux: tuple[tuple[float, float | None], ...] = ()  # (time, lux); None draws a value
    holes: Spans = ()  # no file at all
    off: dict[str, Spans] = field(default_factory=dict)  # spans where one stream sends nothing
    dense: Spans | None = None  # spans where acc, gyr, grav, acc_s and ppg send (None: always)
    acc_s: Spans | None = None  # spans where acc_s sends (None: as dense)
    no_ppg: bool = False
    dup_spans: Spans = ()  # rows sent twice: same ts, other values
    exact_spans: Spans = ()  # rows sent twice in the same file
    exact_late_spans: Spans = ()  # rows sent again in the next file
    late_spans: Spans = ()  # rows that arrive in the next file, last first
    off_wrist: Spans = ()  # spans off the wrist, seconds from the first file minute, [start, stop): a step t is off the
    # wrist when (t - first) / 1000 lies in one of them; only on-wrist steps feed the person baseline (record)


def _add(rec: Recorder, plan: Plan, t0: int, stream: str, ms: np.ndarray, columns: list) -> None:
    """One stream's rows with the plan's quirks: late rows, same-ts duplicates, exact duplicates."""
    rel = (ms - t0) / 1000.0
    late = _spans_in(rel, plan.late_spans)
    on_time = np.flatnonzero(~late)
    rec.add(stream, ms[on_time], *[_take(c, on_time) for c in columns])
    dup = np.flatnonzero(_spans_in(rel, plan.dup_spans) & ~late)
    rec.add(stream, ms[dup], *[_shift(_take(c, dup), DUP_DELTA[stream]) for c in columns])
    same = np.flatnonzero(_spans_in(rel, plan.exact_spans) & ~late)
    rec.add(stream, ms[same], *[_take(c, same) for c in columns])
    again = np.flatnonzero(_spans_in(rel, plan.exact_late_spans) & ~late)
    rec.add(stream, ms[again], *[_take(c, again) for c in columns], late=True)
    late_idx = np.flatnonzero(late)[::-1]
    rec.add(stream, ms[late_idx], *[_take(c, late_idx) for c in columns], late=True)


def _motion(rel: np.ndarray, walk: np.ndarray, rng: np.random.Generator):
    """acc (gravity, walking, noise), gyr (rad/s) and grav (gravity, noise) at the times rel; values as written."""
    phase = 2 * np.pi * WALK_HZ * rel
    tilt = 0.04 * np.sin(2 * np.pi * rel / 25.0)
    gravity = np.column_stack([GRAVITY * np.sin(tilt), np.zeros_like(rel), GRAVITY * np.cos(tilt)])
    walking = walk[:, None] * np.column_stack([2.0 * np.sin(phase), 1.2 * np.cos(phase), 0.8 * np.sin(phase + 0.7)])
    spin = walk[:, None] * np.column_stack([0.8 * np.sin(phase), 0.6 * np.cos(phase), 0.3 * np.sin(phase)])
    n = rel.size
    acc = np.round(gravity + walking + rng.normal(0.0, 0.03, (n, 3)), 2)
    gyr = np.round(spin + rng.normal(0.0, 0.01, (n, 3)), 2)
    grav = np.round(gravity + rng.normal(0.0, 0.004, (n, 3)), 4)
    return acc, gyr, grav


def _beats(hr: Callable[[np.ndarray], np.ndarray], seconds: float, rng: np.random.Generator) -> np.ndarray:
    """Beat times (seconds from the start): the heart rate with about 12 ms of beat-to-beat jitter."""
    times, t = [], 0.0
    while t < seconds:
        times.append(t)
        t += 60.0 / float(hr(np.array([t]))[0]) + rng.normal(0.0, 0.012)
    return np.asarray(times)


def _pulse(beats: np.ndarray, rel: np.ndarray, rng: np.random.Generator) -> np.ndarray:
    """The PPG green channel at the times rel: a Gaussian bump per beat on a DC baseline, integer counts."""
    bumps = np.zeros(rel.size)
    idx = np.searchsorted(rel, beats)
    for offset in range(-PPG_REACH, PPG_REACH + 1):
        j = idx + offset
        ok = (j >= 0) & (j < rel.size)
        jj = j[ok]
        dt = rel[jj] - beats[ok]
        bumps[jj] += PULSE_AMP * np.exp(-0.5 * (dt / PULSE_SIGMA_S) ** 2)
    return np.round(PULSE_BASE + bumps + rng.normal(0.0, PULSE_NOISE, rel.size)).astype(np.int64)


def _generate(plan: Plan, seed: int) -> Recorder:
    """The rows of one plan: each stream sampled at its rate, cut by the holes, gaps and spans of the plan."""
    rng = np.random.default_rng(seed)
    t0 = _warsaw_ms(plan.day, plan.start)
    seconds = plan.minutes * 60.0
    rec = Recorder()

    def emit(stream: str, ms: np.ndarray, columns: list, *, dense: bool = False, only: Spans | None = None) -> None:
        rel = (ms - t0) / 1000.0
        keep = ~_spans_in(rel, plan.holes) & ~_spans_in(rel, plan.off.get(stream, ()))
        if dense and plan.dense is not None:
            keep &= _spans_in(rel, plan.dense)
        if only is not None:
            keep &= _spans_in(rel, only)
        _add(rec, plan, t0, stream, ms[keep], [_take(c, keep) for c in columns])

    ms50 = _timeline(t0, seconds, 50)
    rel50 = (ms50 - t0) / 1000.0
    acc, gyr, grav = _motion(rel50, plan.walk(rel50), rng)
    emit("acc", ms50, list(acc.T), dense=True)
    emit("gyr", ms50, list(gyr.T), dense=True)
    emit("grav", ms50, list(grav.T), dense=True)

    ms25 = _timeline(t0, seconds, 25)
    rel25 = (ms25 - t0) / 1000.0
    acc_s, _, _ = _motion(rel25, plan.walk(rel25), rng)
    emit("acc_s", ms25, list(acc_s.T), dense=True, only=plan.acc_s)
    if not plan.no_ppg:
        beats = _beats(plan.hr, seconds, rng)
        emit("ppg", ms25, [_pulse(beats, rel25, rng), "0"], dense=True)

    ms1 = _timeline(t0, seconds, 1)
    rel1 = (ms1 - t0) / 1000.0
    prs = PRESSURE_HPA + plan.prs_slope * rel1 + rng.normal(0.0, 0.004, rel1.size)
    emit("prs", ms1, [np.round(prs, 4)])

    pairs = [*plan.lux, (seconds - 1.5, None)]  # the last one lies just before the last step (light self-check)
    lux_ms = t0 + np.round(np.array([at for at, _ in pairs]) * 1000.0).astype(np.int64)
    lux_val = np.array([rng.uniform(40.0, 900.0) if value is None else value for _, value in pairs], dtype=float)
    emit("lux", lux_ms, [np.round(lux_val, 1)])

    ms5 = _timeline(t0, seconds, 0.2)
    rel5 = (ms5 - t0) / 1000.0
    counter = plan.stp_base + np.floor(plan.stp_rate * rel5)
    if plan.stp_reset is not None:
        at, low = plan.stp_reset
        counter = np.where(rel5 >= at, low + np.floor(plan.stp_rate * (rel5 - at)), counter)
    emit("stp", ms5, [counter])
    return rec


def _zip_store(table: pd.DataFrame, folder: Path) -> RawStore:
    """The rows as one export zip (one gzip CSV per file minute), read back through RawStore like the app's export."""
    zip_path = folder / "export.zip"
    listing = []
    with zipfile.ZipFile(zip_path, "w") as archive:
        for number, (file_ms, block) in enumerate(table.groupby("file_ms", sort=True)):
            file_id = f"file-{number:04d}"
            path = f"raw/{int(file_ms)}_{file_id}.csv.gz"
            archive.writestr(path, gzip.compress(("\n".join([ZIP_HEADER, *_zip_lines(block)]) + "\n").encode(),
                                                 mtime=0))
            listing.append({"file_id": file_id, "window_start": pd.Timestamp(int(file_ms), unit="ms", tz="UTC"),
                            "zip_no": 0, "path": path})
    return RawStore([zip_path], pd.DataFrame(listing))


def _zip_lines(block: pd.DataFrame) -> list[str]:
    """stream, ts, then 16 value cells (3 written, the rest empty), as the watch's export writes them."""
    return (block["stream"] + "," + block["ts"].astype(str) + "," + block["v0"] + "," + block["v1"] + ","
            + block["v2"] + "," * 13).tolist()


def _raw_lines(table: pd.DataFrame) -> list[str]:
    """The golden raw rows: file_ms, stream, ts, v0, v1, v2."""
    return (table["file_ms"].astype(str) + "," + table["stream"] + "," + table["ts"].astype(str) + ","
            + table["v0"] + "," + table["v1"] + "," + table["v2"]).tolist()


def _parse_check(store: RawStore, table: pd.DataFrame) -> int:
    """Every value the store returns equals float() of the text the watch wrote (same rows, same order, same values)."""
    checked = 0
    for stream, columns in STREAMS.items():
        block = table[table["stream"] == stream]
        if block.empty:
            continue
        ts = block["ts"].to_numpy(np.int64)
        values = np.column_stack([block[f"v{i}"].map(float).to_numpy() for i in range(len(columns))])
        seen, keep = set(), []
        for i in np.argsort(ts, kind="stable"):
            key = (int(ts[i]), tuple(values[i].tolist()))
            if key not in seen:
                seen.add(key)
                keep.append(int(i))
        keep = np.asarray(keep, dtype=np.int64)
        got = store.scan(stream)
        assert np.array_equal(pd.DatetimeIndex(got["ts"]).asi8 // 1_000_000, ts[keep]), stream
        assert np.array_equal(got[list(columns)].to_numpy(float), values[keep]), f"{stream}: store != float(text)"
        checked += int(keep.size) * len(columns)
    return checked


def _light_seconds(ts_ms: np.ndarray, values: np.ndarray) -> dict[int, float]:
    """Lux per clock second, as the store keeps the samples: by time (ties in arrival order), exact duplicates
    dropped (first kept), and the last sample of a second wins. Keys: second start in ms."""
    seen, per_second = set(), {}
    for i in np.argsort(ts_ms, kind="stable"):
        key = (int(ts_ms[i]), float(values[i]))
        if key in seen:
            continue
        seen.add(key)
        per_second[key[0] // 1000 * 1000] = key[1]
    return per_second


def _live_light(labels: list[int], values: list[float], t_ms: int) -> list[tuple[int, float]]:
    """engine-semantics.md B: the LIGHT rows of step t. Each second L in [t - 150 s, t) takes the value of the latest
    label L' <= L, when L - L' <= 300 s; labels are the second's end (second + 1 s)."""
    rows = []
    for label in range(t_ms - 150_000, t_ms, 1000):
        k = bisect.bisect_right(labels, label) - 1
        if k >= 0 and label - labels[k] <= 300_000:
            rows.append((label, values[k]))
    return rows


def _light_check(store: RawStore, table: pd.DataFrame, grid_ns: np.ndarray) -> tuple[list[int], int]:
    """Steps whose LIGHT table from the reference (raw_features, one Warsaw day at a time) differs from the live
    semantics; and how many steps have light rows at all."""
    cfg = RawCfg()
    lux = table[table["stream"] == "lux"]
    per_second = _light_seconds(lux["ts"].to_numpy(np.int64), lux["v0"].map(float).to_numpy())
    labels = sorted(second + 1000 for second in per_second)
    values = [per_second[label - 1000] for label in labels]
    mismatched, with_light = [], 0
    for first, stop in raw_features.warsaw_day_runs(grid_ns):
        lo = int(grid_ns[first]) - raw_features._lead_ns(cfg)
        hi = int(grid_ns[stop - 1])
        tables = raw_features._chunk_tables(store, lo, hi, ["LIGHT"], cfg)
        for pos in range(first, stop):
            t_ns = int(grid_ns[pos])
            window = raw_features._window(tables, t_ns)
            reference = []
            if "LIGHT" in window:
                frame = window["LIGHT"]
                reference = list(zip((frame.index.asi8 // 1_000_000).tolist(), frame["light_level"].tolist()))
            with_light += bool(reference)
            if reference != _live_light(labels, values, t_ns // 1_000_000):
                mismatched.append(t_ns // 1_000_000)
    return mismatched, with_light


def _spans_const(value: float) -> Callable[[np.ndarray], np.ndarray]:
    return lambda t: np.full(t.shape, value)


def _sine(mean: float, amp: float, period: float) -> Callable[[np.ndarray], np.ndarray]:
    return lambda t: mean + amp * np.sin(2 * np.pi * t / period)


def _during(spans: Spans, amp: float) -> Callable[[np.ndarray], np.ndarray]:
    return lambda t: np.where(_spans_in(t, spans), amp, 0.0)


def _junk_during(spans: Spans, junk: float,
                 base: Callable[[np.ndarray], np.ndarray]) -> Callable[[np.ndarray], np.ndarray]:
    """base by time, except where the time lies in one of the spans: there the value is junk (a pulse off the wrist)."""
    return lambda t: np.where(_spans_in(t, spans), junk, base(t))


def _hour_walk(t: np.ndarray) -> np.ndarray:
    """Walking in every other burst of the hour (bursts 0, 2, 4, 6)."""
    return np.where(_spans_in(t, HOUR_BURSTS[0::2]), 1.0, 0.0)


def _hour_hr(t: np.ndarray) -> np.ndarray:
    return 66.0 + 5.0 * np.sin(2 * np.pi * t / 2400.0) + 25.0 * _hour_walk(t)


def _plans() -> list[Plan]:
    return [
        Plan(name="rest", description="8 min at rest: gravity only, 60 bpm, lux on change, constant steps",
             day="2026-12-01", start="09:00", minutes=8, refresh_ms=180_000, walk=_spans_const(0.0),
             hr=_sine(60.0, 1.5, 900.0), prs_slope=1e-4,
             lux=((0.5, 120.0), (95.0, 180.5), (250.0, 96.2), (400.0, 240.0))),
        Plan(name="walk", description="8 min of 2 Hz walking at 110 bpm, steps rising 2/s, pressure falling, light",
             day="2026-12-02", start="09:00", minutes=8, refresh_ms=180_000, walk=_spans_const(1.0),
             hr=_sine(110.0, 2.0, 60.0), prs_slope=-1e-3, stp_base=5000, stp_rate=2.0,
             lux=tuple((45.0 * k + 3.0, None) for k in range(11))),
        Plan(name="gaps", description="9 min: acc and ppg gaps, a short ppg run, no grav in a minute, a 3 min hole",
             day="2026-12-03", start="09:00", minutes=9, refresh_ms=180_000, walk=_spans_const(0.5),
             hr=_sine(70.0, 2.0, 120.0), prs_slope=-5e-4, lux=tuple((70.0 * k + 5.0, None) for k in range(8)),
             holes=((240.0, 420.0),),
             off={"acc": ((20.0, 21.0), (90.0, 91.6), (200.0, 201.2)),
                  "ppg": ((45.0, 47.0), (54.0, 56.0), (100.0, 102.0)),
                  "grav": ((120.0, 180.0),)},
             acc_s=()),
        Plan(name="noppg", description="5 min without ppg (HR excess NaN), acc_s in part of it",
             day="2026-12-04", start="09:00", minutes=5, refresh_ms=180_000, walk=_during(((120.0, 240.0),), 0.8),
             hr=_sine(66.0, 3.0, 300.0), no_ppg=True, acc_s=((120.0, 300.0),), stp_rate=1.0,
             lux=tuple((60.0 * k + 2.0, None) for k in range(5))),
        Plan(name="quirks", description="6 min of quirks: same-ts duplicates, exact and late rows, counter reset, "
                                        "light last-wins and 300 s silence, negative lux, 75 bpm",
             day="2026-12-05", start="09:00", minutes=6, refresh_ms=180_000, walk=_during(((180.0, 240.0),), 0.3),
             hr=_spans_const(75.0), prs_slope=2e-4, stp_base=1000, stp_rate=1.0, stp_reset=(200.0, 3),
             lux=((0.5, 150.0), (0.5, 151.0), (20.1, 240.0), (20.4, 255.0), (20.9, 262.0), (30.0, -5.0),
                  (335.0, 160.0)),
             dup_spans=((40.0, 60.0),), exact_spans=((70.0, 80.0),), exact_late_spans=((100.0, 110.0),),
             late_spans=((119.0, 120.0), (179.0, 180.0), (239.0, 240.0), (299.0, 300.0))),
        Plan(name="hour", description="75 min, refresh 60 min: cheap streams continuous, 3 min bursts every 12 min",
             day="2026-12-06", start="09:00", minutes=75, refresh_ms=3_600_000, walk=_hour_walk, hr=_hour_hr,
             stp_base=1000, stp_rate=0.5, lux=tuple((300.0 * k + 7.0, None) for k in range(15)),
             dense=HOUR_BURSTS),
        Plan(name="charger", description="13 min, refresh 2 min: on the wrist at ~70 bpm with short walks, 6 min off "
                                         "the wrist (still, junk 130 bpm pulse) from 4 to 10 min, then on the wrist "
                                         "again",
             day="2026-12-07", start="21:00", minutes=13, refresh_ms=120_000,
             walk=_during(CHARGER_WALKS, 0.6), hr=_junk_during(CHARGER_OFF_WRIST, 130.0, _sine(70.0, 3.0, 600.0)),
             stp_base=2000, stp_rate=0.3, lux=tuple((60.0 * k + 4.0, None) for k in range(13)),
             off_wrist=CHARGER_OFF_WRIST),
    ]


def _scenario(plan: Plan, seed: int, spec, names39: list[str]) -> dict:
    """Runs one plan through the reference code and writes its two golden files."""
    table = _generate(plan, seed).table()
    first_ms = int(table["file_ms"].min())
    grid_end = (int(table["file_ms"].max()) + MINUTE_MS) // STEP_MS * STEP_MS
    grid_ms = np.arange(first_ms, grid_end + 1, STEP_MS, dtype=np.int64)
    assert grid_ms[-1] == first_ms + plan.minutes * MINUTE_MS, plan.name
    grid_ns = grid_ms * 1_000_000
    grid = pd.DatetimeIndex(pd.to_datetime(grid_ns, unit="ns", utc=True))
    with tempfile.TemporaryDirectory() as folder:
        store = _zip_store(table, Path(folder))
        parsed = _parse_check(store, table)
        light_steps, light_with_rows = _light_check(store, table, grid_ns)
        base = raw_features.app_full_table(store, grid, names39, RawCfg())
        worn = stream_mod._present(store.minutes(), grid_ns, stream_mod.RAW_LOOKBACK_NS)
        motion = stream_mod._raw_motion(store, grid_ns, 0.9)
    assert not light_steps, f"{plan.name}: light quirk steps {light_steps}"

    refresh_ns = plan.refresh_ms * 1_000_000
    columns = list(spec.person_baseline["columns"])
    pdev_names = [f"{c}{model_spec.PDEV_SUFFIX}" for c in columns]

    def deviations(record: np.ndarray | None) -> dict[str, np.ndarray]:
        return {name: pdev_mod.deviation(base[c].to_numpy(float), grid_ns, None, None, mode="steps",
                                         min_prior=spec.person_baseline["min_prior"], refresh_ns=refresh_ns,
                                         record=record)
                for c, name in zip(columns, pdev_names)}

    on_wrist = ~_spans_in((grid_ms - first_ms) / 1000.0, plan.off_wrist)
    dev = deviations(on_wrist)
    full = pd.concat([base, pd.DataFrame(dev, index=base.index)], axis=1)
    excess_names = [f"{h}{model_spec.EXCESS_SUFFIX}" for h in spec.hr_excess["hr_cols"]]
    excess = model_spec._hr_excess_values(spec.hr_excess, full)
    full = pd.concat([full, pd.DataFrame(excess, index=base.index, columns=excess_names)], axis=1)
    logit = model_spec.logits(spec, full)
    p_all = detectors.sigmoid(logit)
    imputed = np.isnan(full[spec.input_features].to_numpy(float)).sum(axis=1) + np.isnan(excess).sum(axis=1)
    p = np.where(worn, p_all, np.nan)
    fired = worn & (p_all >= spec.threshold)
    if plan.off_wrist:
        # the off-wrist steps must really change the medians, and must still be scored
        unrecorded = deviations(None)
        differs = np.zeros(grid_ms.size, dtype=bool)
        for name in pdev_names:
            both = np.isfinite(dev[name]) & np.isfinite(unrecorded[name])
            differs |= both & (dev[name] != unrecorded[name])
        after_span = grid_ms >= first_ms + round(plan.off_wrist[0][1] * 1000)
        assert (differs & on_wrist & after_span).sum() >= 5, plan.name
        assert (~on_wrist & worn & np.isfinite(p)).sum() >= 10, plan.name

    header = ",".join(["t", "worn", "on_wrist", "motion", *names39, *pdev_names, *excess_names,
                       "imputed", "logit", "p_all", "p", "fired"])
    values = full[[*names39, *pdev_names, *excess_names]].to_numpy(float)
    body = []
    for i, t_ms in enumerate(grid_ms.tolist()):
        cells = [str(t_ms), str(int(worn[i])), str(int(on_wrist[i])), _cell(motion[i]), *(_cell(v) for v in values[i]),
                 str(int(imputed[i])), _cell(logit[i]), _cell(p_all[i]), _cell(p[i]), str(int(fired[i]))]
        body.append(",".join(cells))
    raw_gz = gzip.compress(("\n".join([RAW_HEADER, *_raw_lines(table)]) + "\n").encode("utf-8"), mtime=0)
    steps_gz = gzip.compress(("\n".join([header, *body]) + "\n").encode("utf-8"), mtime=0)
    (OUT / f"{plan.name}.raw.csv.gz").write_bytes(raw_gz)
    (OUT / f"{plan.name}.steps.csv.gz").write_bytes(steps_gz)

    full_window = (grid_ms - 150_000 >= first_ms) & worn & (base["cov_ACC_pre"].to_numpy() > 0.5)
    assert full_window.sum() >= 5, plan.name
    groups = {"motion": ("motion_",), "ppg": ("ppg_",), "pressure": ("pressure_",), "light": ("light_",),
              "ped": ("ped_",), "cov": ("cov_", "gapmax_")}
    nan_counts = {g: int(base[[c for c in names39 if c.startswith(prefixes)]].isna().to_numpy().sum())
                  for g, prefixes in groups.items()}
    motion_dev = np.isfinite(full["motion_linmag_mean_pre_pdev"].to_numpy(float))
    if plan.refresh_ms == 180_000:
        assert motion_dev.sum() > 0, plan.name  # pdev finite after warm-up
    late_hour = (grid_ms >= first_ms + 3_600_000) & motion_dev \
        & np.isfinite(full["ped_steps_gain_pre_pdev"].to_numpy(float))
    if plan.refresh_ms == 3_600_000:
        assert late_hour.sum() >= 3, plan.name
    stats = {"name": plan.name, "rows": int(len(table)), "files": int(table["file_ms"].nunique()),
             "steps": int(grid_ms.size), "worn": int(worn.sum()), "on_wrist": int(on_wrist.sum()),
             "fired": int(fired.sum()),
             "full_window": int(full_window.sum()), "pdev_finite": int(motion_dev.sum()),
             "late_hour": int(late_hour.sum()), "parsed": parsed, "light_with_rows": light_with_rows,
             "nan_counts": nan_counts, "raw_kb": round(len(raw_gz) / 1024, 1),
             "steps_kb": round(len(steps_gz) / 1024, 1)}
    index = {"name": plan.name, "description": plan.description, "refresh_ms": plan.refresh_ms,
             "min_prior": spec.person_baseline["min_prior"], "anchor_ms": int(grid_ms[0]),
             "first_t": int(grid_ms[0]), "last_t": int(grid_ms[-1]), "n_steps": int(grid_ms.size),
             "light_quirk_steps": light_steps}
    return {"index": index, "stats": stats}


def write_part2() -> None:
    spec = model_spec.load_model(MODEL_PATH)
    names39 = [f for f in spec.input_features if not f.endswith(model_spec.PDEV_SUFFIX)]
    assert len(names39) == 39
    entries, stats = [], []
    for k, plan in enumerate(_plans()):
        result = _scenario(plan, 101 + k, spec, names39)
        entries.append(result["index"])
        stats.append(result["stats"])
        print(result["stats"])
    _write_json(OUT / "index.json", {"scenarios": entries, "model_threshold": spec.threshold,
                                     "pdev_columns": list(spec.person_baseline["columns"]),
                                     "base_features": names39})
    assert sum(s["fired"] for s in stats) > 0 and sum(s["steps"] - s["fired"] for s in stats) > 0
    total = sum(path.stat().st_size for path in OUT.iterdir() if path.is_file())
    print(f"total golden size: {total / 1024 / 1024:.2f} MB")
    # 6 MiB: the off-wrist (charger) scenario needs dense streams for its whole span (D-101).
    assert total < 6 * 1024 * 1024, total


def main() -> None:
    write_part1()
    write_part2()


if __name__ == "__main__":
    main()
