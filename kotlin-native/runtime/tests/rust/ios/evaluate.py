#!/usr/bin/env python3
#  Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
#  Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.

"""Recompute the three-way phone results. See ENERGY.md for the capture protocol."""

import argparse
from collections import namedtuple
import csv
import json
# noinspection PyCompatibility
from pathlib import Path
# noinspection PyCompatibility
from statistics import median

import campaign
import compare
import run_algorithms

Power = namedtuple("Power", "tick ns cpu memory energy wakeups state thermal low_power level brightness checksum")


def sustained(lines, seed):
    if len(lines) < 4 or lines[-1] != "KNEND" or not lines[0].startswith("KNSUSTAIN "):
        raise ValueError("Incomplete sustained run")
    actual, hz, cycles, checksum, rows = map(int, lines[0].split()[1:])
    if actual != seed or hz != 60 or not 1 <= cycles <= 60 or not 0 < rows < 128 or len(lines) != 3 + 12 * cycles:
        raise ValueError("Unexpected sustained workload")
    samples = []
    for i, line in enumerate(lines[1:-1]):
        fields = line.split()
        if len(fields) != 13 or fields[0] != "KNPOWER":
            raise ValueError("Malformed power sample")
        counters = list(map(int, fields[1:10]))
        s = Power(*(counters + [float(fields[10]), float(fields[11]), int(fields[12])]))
        if (s.tick != i * 60 or s.state != 1 or s.thermal not in range(4) or s.low_power not in (0, 1)
                or min(s.cpu, s.energy, s.memory) <= 0 or not 0 <= s.level <= 1 or not 0 <= s.brightness <= 1):
            raise ValueError("Require valid counters and a phone running on battery")
        if samples:
            p = samples[-1]
            if s.ns <= p.ns or s.cpu <= p.cpu or s.energy < p.energy or s.wakeups < p.wakeups:
                raise ValueError("Non-monotonic resource record")
        samples.append(s)

    start, end = samples[0], samples[-1]
    if end.checksum != checksum or end.energy <= start.energy:
        raise ValueError("Invalid sustained digest or unavailable energy counter")
    elapsed = (end.ns - start.ns) / 1e9
    energy = (end.energy - start.energy) / 1e6
    result = dict(operations=end.tick, seconds=elapsed, driver_hz=end.tick / elapsed,
                  task_mj=energy, task_mw=energy / elapsed, wakeups=end.wakeups - start.wakeups,
                  cpu_ms=(end.cpu - start.cpu) / 1e3, peak_mib=max(s.memory for s in samples) / 2**20,
                  battery_start=100 * start.level, battery_end=100 * end.level,
                  battery_drop_pp=round((start.level - end.level) * 100, 4),
                  brightness_min=min(s.brightness for s in samples), brightness_max=max(s.brightness for s in samples),
                  thermal=max(s.thermal for s in samples), low_power=max(s.low_power for s in samples))
    return result, [s.checksum for s in samples], (start.ns, end.ns)


def algorithm(lines, seed, oracle):
    rows = run_algorithms.parse(lines, seed)
    result = dict(thermal=rows[0]["thermal"], low_power=rows[0]["power"])
    for row in rows:
        case = row["case"]
        if int(oracle[seed][case]) != row["checksum"]:
            raise ValueError("Algorithm checksum mismatch for {} at seed {}".format(case, seed))
        result[case + "_ms"] = row["elapsed_ns"] / run_algorithms.SAMPLES / 1e6
        result[case + "_cpu_ms"] = row["cpu_us"] / run_algorithms.SAMPLES / 1e3
        result[case + "_gc"] = row["gc_epochs"]
        result[case + "_p95_ms"] = row["p95_ns"] / 1e6
    return result, [r["checksum"] for r in rows], None


def compose(path, seed, hz):
    header, checksums, start, end, run = compare.read_launch(str(path))
    if header["seed"] != seed or header["rate"] != hz or header["primed"]:
        raise ValueError("Unexpected configuration for " + str(path))
    result = dict(run["all"], thermal=run["peak_thermal"], low_power=int(run["low_power"]),
                  skipped=run["gc_skipped"], observed_epochs=run["gc_observed"])
    for scene in ("browse", "search", "sync"):
        for field in ("model_ms", "cpu_ms", "long_callbacks", "gap_p99_ms"):
            result[scene + "_" + field] = run[scene][field]
    return result, checksums, (start, end)


def differences(current, reference):
    delta = [x - y for x, y in zip(current, reference)]
    result = dict(delta=median(delta), delta_interval=compare.bounds(delta), lower=sum(x < 0 for x in delta))
    if min(reference) > 0:
        pct = [100 * (x / y - 1) for x, y in zip(current, reference)]
        result.update(pct=median(pct), pct_interval=compare.bounds(pct))
    return result


def summarize(launches):
    summary = {}
    for key in launches[0]["values"]:
        readings = {v: [r["values"][key] for r in launches if r["runtime"] == v] for v in campaign.VARIANTS}
        if any(None in values for values in readings.values()):
            continue
        row = {v: median(values) for v, values in readings.items()}
        for base in ("cpp", "prior"):
            row["vs_" + base] = differences(readings["rust"], readings[base])
        summary[key] = row
    return summary


def replay(root, phase):
    directory = root / phase
    schedule = list(campaign.plan("algorithms" if phase == "prototype" else phase))
    if {p.name for p in directory.glob("*.trace")} != {campaign.name(*key) for key in schedule}:
        raise ValueError("Missing or extra trace in " + str(directory))
    oracle = {}
    if phase in ("prototype", "algorithms"):
        with (root / "expected.csv").open() as f:
            oracle = {int(row["seed"]): row for row in csv.DictReader(f)}

    last_end = 0
    checks = {}
    launches = []
    for seed, position, runtime in schedule:
        path = directory / campaign.name(seed, position, runtime)
        if phase in ("prototype", "algorithms"):
            result, digest, clocks = algorithm(path.read_text().splitlines(), seed, oracle)
        elif phase == "energy":
            result, digest, clocks = sustained(path.read_text().splitlines(), seed)
        else:
            result, digest, clocks = compose(path, seed, 60 if phase == "regular" else 120)
        if digest != checks.setdefault(seed, digest):
            raise ValueError("Unequal workloads in {} at seed {}".format(phase, seed))
        if clocks:
            if clocks[0] <= last_end:
                raise ValueError("Unexpected launch order in " + phase)
            last_end = clocks[1]
        launches.append(dict(seed=seed, position=position, runtime=runtime, values=result))
    if phase == "energy" and len({r["values"]["operations"] for r in launches}) != 1:
        raise ValueError("Energy comparisons require equal work")
    return dict(launches=launches, summary=summarize(launches))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("traces", type=Path)
    parser.add_argument("phases", nargs="*", default=["algorithms", "energy", "regular", "high"],
                        help="phases to replay, optionally including the archived prototype")
    args = parser.parse_args()
    print(json.dumps({phase: replay(args.traces, phase) for phase in args.phases}, indent=2, allow_nan=False))


if __name__ == "__main__":
    main()
