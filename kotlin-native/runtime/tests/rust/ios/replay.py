#!/usr/bin/env python3
#  Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
#  Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.

"""Recompute the iPhone report from the recorded device traces with Python 3.9+."""

import argparse
import difflib
import os
# noinspection PyCompatibility
from statistics import median
import tempfile
import zipfile

import analyze

HERE = os.path.dirname(os.path.abspath(__file__))
# Report column order, requested rate, number of pairs.
BATCHES = (("regular", 60, 8), ("steady", 60, 4), ("high", 120, 8), ("control", 120, 8))
TOTALS = (("Long callback gaps, total", "long_callbacks", 0),
          ("Unobserved states, total", "unseen", 0))
TABLES = (
    ("all", (
        ("Callback rate, Hz", "driver_hz", 2),
        ("P99 callback gap, ms", "gap_p99_ms", 2),
    ) + TOTALS + (
        ("Model time, ms", "model_ms", 1),
        ("Process CPU, ms", "cpu_ms", 0),
        ("Peak footprint, MiB", "peak_mib", 1),
        ("Main to first observed draw, ms", "first_observed_ms", 1),
    )),
    ("all", (
        ("Collections", "gc_count", 1),
        ("First pauses, ms", "gc_first_ms", 3),
        ("Second pauses, ms", "gc_second_ms", 3),
        ("Total paused, ms", "gc_paused_ms", 3),
        ("Longest pause, µs", "gc_worst_us", 1),
        ("Total request to resume, ms", "gc_request_total_ms", 3),
        ("Summed GC elapsed, ms", "gc_elapsed_ms", 1),
    )),
    ("search", TOTALS + (
        ("Model time, ms", "model_ms", 1),
        ("Slowest model update, ms", "model_max_ms", 2),
        ("Process CPU, ms", "cpu_ms", 0),
    )),
)


def tables(batches):
    for scene, fields in TABLES:
        yield "| Metric | 60 Hz | 60 Hz primed | 120 Hz | 120 Hz control |"
        yield "|---|---:|---:|---:|---:|"
        for label, field, digits in fields:
            aggregate = sum if field in ("long_callbacks", "unseen") else median
            cells = []
            for rows in batches:
                pair = [aggregate(r[field] for r in rows if r["scene"] == scene and r["runtime"] == runtime)
                        for runtime in ("cpp", "rust")]
                cells.append(" / ".join(format(value, "." + str(digits) + "f") for value in pair))
            yield "| " + label + " | " + " | ".join(cells) + " |"


def replay(output):
    batches = []
    workloads = {}
    with zipfile.ZipFile(os.path.join(HERE, "iphone-15-pro.zip")) as archive:
        for name, rate, count in BATCHES:
            for seed in range(2026, 2026 + count):
                for runtime in ("cpp", "rust"):
                    member = name + "/" + str(seed) + "-" + runtime + ".trace"
                    path = archive.extract(member, output)
                    with open(path) as trace:
                        header = trace.readline().split()
                        checksums = [line.split()[4] for line in trace if line.startswith("KNFRAME ")]
                    if (int(header[1]), int(header[8]), bool(int(header[9]))) != (seed, rate, name == "steady"):
                        raise ValueError("Unexpected configuration in " + member)
                    key = (seed, name == "steady")
                    checksums.append(header[7])
                    if workloads.setdefault(key, checksums) != checksums:
                        raise ValueError("Workload mismatch in " + member)
            batches.append(analyze.analyze(os.path.join(output, name)))

    with open(os.path.join(HERE, "RESULTS.md"), encoding="utf-8") as report:
        expected = [line.rstrip() for line in report if line.startswith("|")]
    actual = list(tables(batches))
    if actual != expected:
        raise SystemExit("\n".join(difflib.unified_diff(expected, actual, "RESULTS.md", "replay", lineterm="")))
    print("Verified 56 traces, matching workloads and all three tables in RESULTS.md")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", help="Keep the traces and summary CSVs in this new directory")
    args = parser.parse_args()
    if args.output:
        os.makedirs(args.output)
        replay(args.output)
    else:
        with tempfile.TemporaryDirectory() as work:
            replay(work)
