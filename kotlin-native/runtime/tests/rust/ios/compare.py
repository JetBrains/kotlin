#!/usr/bin/env python3
#  Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
#  Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.

"""Compare paired Compose launches from one or more run.py directories as JSON.

Run python3 -B compare.py high regular steady > results.json. Use separate
directories per launch policy. See README.md for analyze.py counter definitions.
Order comes from CLOCK_MONOTONIC_RAW within a batch on one boot. File names
identify the runtime. Incomplete pairs and departures from the recorded
protocol are reported. No thermal, power or latency outliers are removed.

The sampling unit is one seed and its two launches. Resampling callbacks or
collections would ignore their dependence within a launch. The intervals
describe sensitivity to resampling the few observed pairs. They can collapse
to a point for sparse counters and have poor coverage with small samples.
They cannot account for device, installation, order or time-of-day effects.
"""

import argparse
from functools import lru_cache
import glob
import json
import math
import os
# noinspection PyCompatibility
from statistics import median

import analyze

RUNTIMES = ("cpp", "rust")
CONFIG = {"high": (120, False), "regular": (60, False), "steady": (60, True), "control": (120, False)}
STARTUP = ("setup_ms", "first_observed_ms", "startup_skipped")
COUNTS = ("observed", "unseen", "long_targets", "long_callbacks", "long_with_gc_request",
          "gc_count", "gc_skipped", "startup_skipped")
TOTAL = analyze.WARMUP + analyze.LENGTH * len(analyze.SCENES)


@lru_cache(maxsize=None)
def median_weights(n):
    """Count all n**n ordered bootstrap samples by their middle rank(s)."""
    k = n // 2
    previous = 0
    weights = []
    for j in range(n):
        # The upper middle rank is at most j if at least k+1 draws are <= j.
        cumulative = sum(math.comb(n, r) * (j + 1) ** r * (n - j - 1) ** (n - r) for r in range(k + 1, n + 1))
        remaining = cumulative - previous
        previous = cumulative
        if n % 2 == 0:
            # Distinct middle ranks i < j require k draws with maximum i,
            # and k with minimum j. The rest have both middle ranks equal.
            upper = math.comb(n, k) * ((n - j) ** k - (n - j - 1) ** k)
            for i in range(j):
                weight = upper * ((i + 1) ** k - i ** k)
                weights.append((i, j, weight))
                remaining -= weight
        weights.append((j, j, remaining))
    return weights


def bounds(values):
    """Exact nearest-rank 2.5th and 97.5th percentiles of the resampled median."""
    n = len(values)
    if n < 2:
        return None
    ranked = sorted(values)
    weighted = sorted(((ranked[i] + ranked[j]) / 2, count) for i, j, count in median_weights(n))

    def percentile(numerator):
        rank = (numerator * n ** n + 39) // 40
        for value, count in weighted:
            rank -= count
            if rank <= 0:
                return value
        raise AssertionError("Incomplete bootstrap distribution")

    return [percentile(1), percentile(39)]


def summarize(pairs, scene, field):
    complete = [(p["cpp"][scene][field], p["rust"][scene][field], p["first"]) for p in pairs]
    complete = [(c, r, first) for c, r, first in complete if c is not None and r is not None]
    cpp = [c for c, _, _ in complete]
    rust = [r for _, r, _ in complete]
    delta = [r - c for c, r, _ in complete]
    pct = [100 * (r - c) / c for c, r, _ in complete] if all(cpp) else []
    result = dict(n=len(delta), cpp=median(cpp) if cpp else None, rust=median(rust) if rust else None,
                  delta=median(delta) if delta else None, delta_ci95=bounds(delta),
                  pct=median(pct) if pct else None, pct_ci95=bounds(pct),
                  lower=sum(x < 0 for x in delta), tied=delta.count(0), higher=sum(x > 0 for x in delta))
    for runtime in RUNTIMES:
        group = [r - c for c, r, first in complete if first == runtime]
        result[runtime + "_first_delta"] = median(group) if group else None
    if field in COUNTS:
        result.update(cpp_total=sum(cpp), rust_total=sum(rust))
    return result


def read_launch(path):
    # Keep the canonical frame, sampling, GC and drain semantics in one place.
    rows, checksums = analyze.read_trace(path)
    header = rows[0]
    with open(path) as trace:
        lines = trace.read().splitlines()
    _, _, _, started, begin, ready, _, _, first, _ = map(int, lines[0].split()[1:])
    frames = [analyze.Frame(*map(int, line.split()[1:])) for line in lines[1:-2]]
    events = json.loads(lines[-2][5:])
    if not (0 < started <= begin <= ready <= (first or frames[0].start) <= frames[0].start):
        raise ValueError("Invalid startup clock in " + path)
    if header["power"] not in (0, 1) or header["max_hz"] <= 0:
        raise ValueError("Invalid power flag or display configuration in " + path)
    if header["checksum"] != frames[TOTAL - 1].checksum or any(row["observed"] == 0 for row in rows):
        raise ValueError("Invalid final checksum or empty scene in " + path)

    # Warmup reuses browse IDs. Record the latest issue ordinal so that
    # a reset at the boundary remains valid. Priming precedes the frame log.
    issued = {}
    drawn = frames[0].drawn if first else -1
    if first and (drawn // 10000 not in range(len(analyze.SCENES)) or drawn % 10000 >= analyze.LENGTH):
        raise ValueError("Invalid primed draw in " + path)
    last = -1
    for i, f in enumerate(frames):
        if not (f.start <= f.tick <= f.render <= f.sampled and f.target > 0) or (
                i and (frames[i - 1].sampled > f.start or frames[i - 1].target >= f.target)):
            raise ValueError("Invalid callback or target clock in " + path)
        if i % 4:
            if (f.thermal, f.footprint, f.cpu) != (-1, 0, 0):
                raise ValueError("Unexpected resource sample in " + path)
        elif f.thermal not in range(4) or (i and frames[i - 4].cpu > f.cpu):
            raise ValueError("Invalid thermal or CPU sample in " + path)
        if f.drawn != drawn:
            ticket = issued.get(f.drawn, -1)
            if ticket <= last:
                raise ValueError("Out-of-order or unissued draw in " + path)
            last, drawn = ticket, f.drawn
        if i < TOTAL:
            issued[max(0, f.scene) * 10000 + f.frame] = i
        elif f.checksum or f.tick != f.start or f.render != f.start:
            raise ValueError("Unexpected work in drain in " + path)

    run = dict(checksum=header["checksum"], peak_rows=header["peak_rows"], low_power=bool(header["power"]),
               peak_thermal=max(f.thermal for f in frames), gc_observed=len(events),
               gc_skipped=sum(e["skipped"] for e in events), startup={key: header[key] for key in STARTUP})
    metadata = STARTUP + ("seed", "rate", "max_hz", "primed", "power", "checksum", "peak_rows", "scene")
    for row in rows:
        run[row["scene"]] = {k: v for k, v in row.items() if k not in metadata}
    return header, checksums, started, frames[-1].sampled, run


def batch(directory, name, workloads):
    launches = {}
    clocks = []
    configs = set()
    for path in sorted(glob.glob(os.path.join(directory, "*.trace"))):
        header, checksums, started, end, run = read_launch(path)
        seed = header["seed"]
        runtime = path.removesuffix(".trace").split("-")[-1]
        if runtime not in RUNTIMES or os.path.basename(path) != "{}-{}.trace".format(seed, runtime):
            raise ValueError("Unexpected filename or mismatched seed in " + path)
        configs.add((header["rate"], header["primed"], header["max_hz"]))
        if workloads.setdefault((seed, header["primed"]), checksums) != checksums:
            raise ValueError("Workload mismatch in " + path)
        launches.setdefault(seed, {})[runtime] = run
        clocks.append((started, end, seed, runtime))
    if len(configs) != 1:
        raise ValueError("Empty or mixed batch " + directory)
    rate, primed, max_hz = configs.pop()
    if name in CONFIG and CONFIG[name] != (rate, primed):
        raise ValueError("Unexpected rate or priming in " + directory)

    clocks.sort()
    if any(a[1] >= b[0] for a, b in zip(clocks, clocks[1:])):
        raise ValueError("Overlapping launches in " + directory)
    order, first_by_seed = [], {}
    for _, _, seed, runtime in clocks:
        order.append("{}-{}".format(seed, runtime))
        first_by_seed.setdefault(seed, runtime)
    warnings = []
    if max_hz < rate:
        warnings.append("Requested rate exceeds the display maximum")
    pairs, orphans = [], []
    for seed, runs in sorted(launches.items()):
        if len(runs) != 2:
            orphans.append("{}-{}".format(seed, next(iter(runs))))
            continue
        first = first_by_seed[seed]
        pairs.append(dict(seed=seed, first=first, **runs))
        if first != RUNTIMES[(seed - 2026 + (name == "control")) % 2]:
            warnings.append("Seed {} differs from the original alternating order".format(seed))
    if not pairs:
        raise ValueError("No complete seed pairs in " + directory)
    expected = range(2026, 2030 if primed else 2034) if name in CONFIG else ()
    missing = sorted(set(expected) - launches.keys())
    if orphans or missing or len(launches) != max(launches) - min(launches) + 1:
        warnings.append("Missing seeds or unmatched launches")
    if [c[2] for c in clocks] != sorted(c[2] for c in clocks):
        warnings.append("Launch chronology differs from seed order")
    runs = [p[r] for p in pairs for r in RUNTIMES]
    peak_thermal = max(run["peak_thermal"] for run in runs)
    low_power = sum(run["low_power"] for run in runs)
    if peak_thermal or low_power:
        warnings.append("Elevated thermal state or Low Power Mode recorded")
    if any(run["gc_skipped"] for run in runs):
        warnings.append("GC polling missed at least one epoch")
    summary = {}
    for scene in ("startup", "all") + analyze.SCENES:
        fields = pairs[0]["cpp"][scene]
        summary[scene] = {field: summarize(pairs, scene, field) for field in fields if field != "thermal"}
    return dict(rate=rate, max_hz=max_hz, primed=primed, n=len(pairs), order=order, orphans=orphans, missing=missing,
                peak_thermal=peak_thermal, low_power_runs=low_power, peak_rows=max(run["peak_rows"] for run in runs),
                gc_observed=sum(run["gc_observed"] for run in runs), gc_skipped=sum(run["gc_skipped"] for run in runs),
                warnings=warnings, summary=summary, pairs=pairs)


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("directories", nargs="+")
    batches, workloads = {}, {}
    for directory in parser.parse_args().directories:
        name = os.path.basename(os.path.normpath(directory))
        if name in batches:
            parser.error("Use a unique batch name for each directory")
        batches[name] = batch(directory, name, workloads)
    method = dict(
        unit="Matched seed pair within one batch. Only pairs with both readings contribute to each metric.",
        estimates="cpp and rust are medians. delta and pct are medians of Rust minus C++ and 100 times "
                  "that difference divided by C++. A zero C++ denominator suppresses pct.",
        intervals="Exact paired bootstrap percentile bounds for the median (2.5%, 97.5%). Null below two "
                  "pairs. Descriptive only, especially for small n and rare events.",
        counts="lower, tied and higher compare Rust to C++. Event totals sum launches. Each runtime has "
               "240 measured intervals per scene and 720 overall per launch.",
        gc="Batch GC counts include priming, warmup and drain. Scene metrics use GC start times. "
           "Startup skips precede the measured window.",
        frames="Long gaps reach 1.5 requested periods. Unseen states and callback gaps do not establish "
               "presentation loss or its cause.",
        resources="CPU includes all threads. Physical footprint is sampled every fourth callback.",
        startup="First observed draw starts at native main. Setup includes UI creation and local data preparation.",
    )
    print(json.dumps(dict(method=method, batches=batches), indent=2, allow_nan=False))


if __name__ == "__main__":
    main()
