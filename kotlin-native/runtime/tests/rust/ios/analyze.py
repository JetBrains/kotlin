#!/usr/bin/env python3
#  Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
#  Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.

"""Validate matched traces and summarize display-link, model, memory and GC measurements."""

import argparse
from collections import namedtuple
import csv
import glob
import json
import math
import os
# The device scripts require Python 3.9 or later.
# noinspection PyCompatibility
from statistics import median

Frame = namedtuple("Frame", "scene frame drawn checksum thermal start target tick render sampled footprint cpu")
SCENES = ("browse", "search", "sync")
WARMUP = 60
LENGTH = 240


def percentile(values, p):
    return sorted(values)[math.ceil(len(values) * p / 100) - 1] if values else None


def read_trace(path):
    with open(path) as file:
        lines = file.read().splitlines()
    if (len(lines) != 796 or lines[-1] != "KNEND" or not lines[0].startswith("KNBEGIN ")
            or not lines[-2].startswith("KNGC ") or not all(line.startswith("KNFRAME ") for line in lines[1:-2])):
        raise ValueError("Incomplete trace " + path)
    header = list(map(int, lines[0].split()[1:]))
    seed, max_rate, low_power, main, begin, ready, checksum, rate, primed_draw, peak_rows = header
    if not 0 < peak_rows < 128 or rate not in (60, 120):
        raise ValueError("Unexpected list layout or requested rate in " + path)
    frames = [Frame(*map(int, line.split()[1:])) for line in lines[1:-2]]
    events = json.loads(lines[-2].removeprefix("KNGC "))
    for i, frame in enumerate(frames):
        expected = (-1, i) if i < WARMUP else divmod(i - WARMUP, LENGTH)
        if (frame.scene, frame.frame) != expected or (i and frames[i - 1].start >= frame.start):
            raise ValueError("Invalid trace order " + path)
    if any(f.cpu <= 0 or f.footprint <= 0 for f in frames[::4]):
        raise ValueError("Missing resource counters " + path)
    last_epoch = 0
    last_end = main
    requests = []
    for event in events:
        if (event["epoch"] - last_epoch != event["skipped"] + 1
                or event["skipped"] < 0
                or not last_end <= event["startNs"] <= event["endNs"] <= frames[-1].sampled):
            raise ValueError("Invalid collection sequence or clock alignment " + path)
        previous = event["startNs"]
        for phase in ("first", "second"):
            request = event[phase + "RequestNs"]
            start = event[phase + "StartNs"]
            end = start + event[phase + "PauseNs"]
            if phase == "second" and not (request or start or end):
                continue
            if not previous <= request <= start <= end <= event["endNs"]:
                raise ValueError("Invalid " + phase + " GC pause " + path)
            requests.append((request, end))
            previous = end
        last_epoch = event["epoch"]
        last_end = event["endNs"]
    first = primed_draw or next(f.start for f in frames if f.drawn >= 0)
    result = dict(seed=seed, rate=rate, primed=bool(primed_draw), max_hz=max_rate, power=low_power, checksum=checksum,
                  peak_rows=peak_rows, setup_ms=(ready - begin) / 1e6, first_observed_ms=(first - main) / 1e6,
                  startup_skipped=sum(e["skipped"] for e in events if e["startNs"] < frames[WARMUP].start))
    rows = []
    for scene, name in enumerate(SCENES + ("all",)):
        lo = WARMUP if name == "all" else WARMUP + LENGTH * scene
        hi = lo + (LENGTH * len(SCENES) if name == "all" else LENGTH)
        a, b = frames[lo], frames[hi]
        measured = frames[lo:hi]
        elapsed = (b.start - a.start) / 1e9
        step = 1e9 / rate
        intervals = [y.target - x.target for x, y in zip(measured, frames[lo + 1:hi + 1])]
        gaps = [(y.start - x.start) / 1e6 for x, y in zip(measured, frames[lo + 1:hi + 1])]
        # Include suspension requests even when their collection started
        # before this scene. Coincidence alone does not establish a cause.
        overlaps = [sum(max(0, min(y.start, end) - max(x.start, start)) for start, end in requests)
                    for x, y in zip(measured, frames[lo + 1:hi + 1]) if y.start - x.start >= 1.5 * step]
        # Observe each issued ticket at most once, strictly after the request.
        # The drain gives the last submitted composition a chance to draw.
        issued = {f.scene * 10000 + f.frame: f.start for f in measured}
        observed = set()
        for f in frames[lo + 1:hi + 13]:
            if f.drawn in issued and f.start > issued[f.drawn]:
                observed.add(f.drawn)
        collections = [e for e in events if a.start <= e["startNs"] < b.start]
        pauses = [e["firstPauseNs"] / 1000 for e in collections]
        pauses += [e["secondPauseNs"] / 1000 for e in collections if e["secondStartNs"]]
        waits = [(e["firstStartNs"] - e["firstRequestNs"] + e["firstPauseNs"]) / 1000 for e in collections]
        waits += [(e["secondStartNs"] - e["secondRequestNs"] + e["secondPauseNs"]) / 1000
                  for e in collections if e["secondStartNs"]]
        rows.append(dict(result, scene=name, thermal=max(f.thermal for f in measured),
                         seconds=elapsed, driver_hz=len(measured) / elapsed, observed=len(observed),
                         unseen=len(measured) - len(observed),
                         long_targets=sum(d >= 1.5 * step for d in intervals),
                         long_callbacks=len(overlaps), long_with_gc_request=sum(ns > 0 for ns in overlaps),
                         long_max_gc_request_us=max(overlaps, default=0) / 1000,
                         gap_p99_ms=percentile(gaps, 99), gap_max_ms=max(gaps),
                         model_ms=sum(f.tick - f.start for f in measured) / 1e6,
                         model_max_ms=max(f.tick - f.start for f in measured) / 1e6,
                         submit_ms=sum(f.render - f.tick for f in measured) / 1e6,
                         sampling_ms=sum(f.sampled - f.render for f in measured) / 1e6,
                         cpu_ms=(b.cpu - a.cpu) / 1000,
                         start_mib=a.footprint / 2**20, peak_mib=max(f.footprint for f in measured) / 2**20,
                         end_mib=b.footprint / 2**20,
                         gc_count=len(collections), gc_skipped=sum(e["skipped"] for e in collections),
                         gc_elapsed_ms=sum(e["endNs"] - e["startNs"] for e in collections) / 1e6,
                         gc_first_ms=sum(e["firstPauseNs"] for e in collections) / 1e6,
                         gc_second_ms=sum(e["secondPauseNs"] for e in collections) / 1e6,
                         gc_paused_ms=sum(pauses) / 1000, gc_worst_us=max(pauses, default=None),
                         gc_request_total_ms=sum(waits) / 1000,
                         gc_request_worst_us=max(waits, default=None)))
    return rows, [f.checksum for f in frames] + [checksum]


def analyze(directory):
    pairs = {}
    for path in sorted(glob.glob(os.path.join(directory, "*.trace"))):
        rows, checksums = read_trace(path)
        key = (rows[0]["rate"], rows[0]["seed"])
        runtime = os.path.basename(path).split("-")[-1].removesuffix(".trace")
        if runtime not in ("cpp", "rust") or runtime in pairs.get(key, {}):
            raise ValueError("Unexpected or duplicate trace " + path)
        pairs.setdefault(key, {})[runtime] = rows, checksums
    if not pairs:
        raise ValueError("No traces in " + directory)
    if len({rows[0]["primed"] for pair in pairs.values() for rows, _ in pair.values()}) != 1:
        raise ValueError("Analyze primed and ordinary runs in separate directories")
    data = []
    for key, pair in sorted(pairs.items()):
        if len(pair) != 2 or pair["cpp"][1] != pair["rust"][1]:
            raise ValueError("Missing or mismatched pair " + str(key))
        for runtime in ("cpp", "rust"):
            data.extend(dict(row, runtime=runtime) for row in pair[runtime][0])
    with open(os.path.join(directory, "summary.csv"), "w", newline="") as file:
        writer = csv.DictWriter(file, fieldnames=data[0].keys())
        writer.writeheader()
        writer.writerows(data)
    for rate in sorted({row["rate"] for row in data}):
        rows = [row for row in data if row["scene"] == "all" and row["rate"] == rate]
        print(directory, rate, "Hz,", len(rows) // 2, "pairs")
        print("Peak thermal state", max(row["thermal"] for row in rows),
              "low-power runs", sum(row["power"] for row in rows),
              "max rows composed per tick", max(row["peak_rows"] for row in rows))
        print("Metric, C++ median, Rust median, median paired Rust minus C++")
        for field in ("first_observed_ms", "driver_hz", "gap_p99_ms", "long_targets", "long_callbacks", "unseen", "model_ms",
                      "cpu_ms", "peak_mib", "end_mib", "gc_count", "gc_skipped", "gc_elapsed_ms",
                      "gc_first_ms", "gc_second_ms", "gc_paused_ms", "gc_worst_us", "gc_request_total_ms", "gc_request_worst_us"):
            values = [row[field] for row in rows]
            if None in values:
                print(field, "no observed GC in at least one run")
                continue
            cpp, rust = values[::2], values[1::2]
            print(field, round(median(cpp), 3), round(median(rust), 3),
                  round(median(b - a for a, b in zip(cpp, rust)), 3))
    return data


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("directories", nargs="+")
    for folder in parser.parse_args().directories:
        analyze(folder)
