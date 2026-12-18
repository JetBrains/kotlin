#!/usr/bin/env python3
#  Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
#  Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.

"""Measure allocation and reference churn in fresh macOS processes, or replay a saved CSV."""

import argparse
import csv
from itertools import permutations
import json
import os
# noinspection PyCompatibility
from pathlib import Path
# noinspection PyCompatibility
from statistics import median
import subprocess
import sys
import tempfile
from time import perf_counter_ns

HERE = Path(__file__).resolve().parent
VARIANTS = ("cpp", "prior", "rust")
ORDERS = list(permutations(VARIANTS))
# Counts in units of 65,536 updates. The warmup runs one sixteenth as many.
CASES = {"bytes32": 256, "bytes96": 160, "bytes128": 128, "bytes512": 48, "cells": 256, "mixed": 64, "bins": 32}
EXTRA_SIZES = {"bytes256": 80, "bytes1024": 24}
COLUMNS = ("seed", "case", "position", "runtime", "updates", "warmup", "digest", "epochs",
           "active_ns", "process_ns", "cpu_ns", "rss_bytes")


def plan(seeds, first_seed, counts):
    cases = list(counts)
    for i in range(seeds):
        for j in range(len(cases)):
            index = (i + j) % len(cases)
            case = cases[index]
            for position, runtime in enumerate(ORDERS[(i + index) % len(ORDERS)], 1):
                yield first_seed + i, case, position, runtime, counts[case] * 65536


def build(args):
    out = args.out
    out.mkdir(parents=True, exist_ok=True)
    subprocess.run([args.konanc, HERE / "Allocation.kt", "-produce", "library", "-o", out / "Allocation"], check=True)
    for runtime in VARIANTS:
        compiler = args.prior_konanc if runtime == "prior" else args.konanc
        subprocess.run([compiler, "-Xinclude=" + str(out / "Allocation.klib"), "-opt", "-Xbinary=gc=cms",
                        "-Xbinary=rustRuntime=" + ("false" if runtime == "cpp" else "true"),
                        "-o", out / runtime], check=True)


def launch(out, seed, case, position, runtime, count):
    argv = [str(out / (runtime + ".kexe")), case, str(seed), str(count)]
    # wait4 accounts for this child only, including its GC and worker threads.
    with tempfile.TemporaryFile(mode="w+") as output:
        redirect = [(os.POSIX_SPAWN_DUP2, output.fileno(), 1)]
        start = perf_counter_ns()
        pid = os.posix_spawn(argv[0], argv, os.environ, file_actions=redirect)
        _, status, usage = os.wait4(pid, 0)
        elapsed = perf_counter_ns() - start
        if status:
            raise subprocess.CalledProcessError(os.waitstatus_to_exitcode(status), argv)
        output.seek(0)
        fields = output.read().split()
    if len(fields) != 7 or fields[:3] != argv[1:]:
        raise ValueError("Unexpected result from {}".format(argv))
    cpu = round((usage.ru_utime + usage.ru_stime) * 1e9)
    warmup, digest, epochs, active = map(int, fields[3:])
    return seed, case, position, runtime, count, warmup, digest, epochs, active, elapsed, cpu, usage.ru_maxrss


def replay(path, seeds, first_seed=2026, counts=CASES):
    with path.open(newline="") as source:
        reader = csv.reader(source)
        if tuple(next(reader, ())) != COLUMNS:
            raise ValueError("Unexpected CSV header")
        rows = list(reader)
    schedule = list(plan(seeds, first_seed, counts))
    if len(rows) != len(schedule):
        raise ValueError("Incomplete campaign or wrong --seeds")
    checks = {}
    groups = {case: {v: [] for v in VARIANTS} for case in counts}
    for row, expected in zip(rows, schedule):
        seed, case, _, runtime, count = expected
        if row[:5] != list(map(str, expected)):
            raise ValueError("Expected {}, found {}".format(expected, row[:5]))
        warmup, digest, epochs, active, process, cpu, rss = map(int, row[5:])
        pair = (warmup, digest)
        if checks.setdefault((seed, case), pair) != pair:
            raise ValueError("Checksum mismatch for {} at seed {}".format(case, seed))
        if min(epochs, active, cpu, rss) <= 0 or process < active:
            raise ValueError("Invalid counters for {} at seed {}".format(case, seed))
        groups[case][runtime].append(dict(million_updates_s=count * 1000 / active, active_ms=active / 1e6,
                                         process_ms=process / 1e6, cpu_ms=cpu / 1e6, rss_mib=rss / 2**20, epochs=epochs))

    result = {}
    for case, variants in groups.items():
        metrics = dict(updates=counts[case] * 65536)
        for field in variants["rust"][0]:
            values = {v: [r[field] for r in variants[v]] for v in VARIANTS}
            stats = {v: median(series) for v, series in values.items()}
            for base in ("cpp", "prior"):
                pct = [100 * (r / b - 1) for r, b in zip(values["rust"], values[base])]
                stats["vs_" + base + "_pct"] = median(pct)
            metrics[field] = stats
        result[case] = metrics
    return dict(seeds=seeds, processes=len(rows), cases=result)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("out", type=Path)
    parser.add_argument("--konanc", default=os.environ.get("KONANC", HERE.parents[3] / "dist/bin/konanc"))
    parser.add_argument("--prior-konanc", default=os.environ.get("PRIOR_KONANC"))
    parser.add_argument("--seeds", type=int, default=12, help="use a multiple of six for balanced launch order")
    parser.add_argument("--first-seed", type=int, default=2026, help="first of the consecutive input seeds")
    parser.add_argument("--extra-sizes", action="store_true", help="also measure 256 and 1024 byte payloads")
    modes = parser.add_mutually_exclusive_group()
    modes.add_argument("--build-only", action="store_true")
    modes.add_argument("--reuse", action="store_true", help="time the three existing binaries")
    modes.add_argument("--replay", action="store_true", help="read allocation.csv without building or running")
    args = parser.parse_args()
    args.out = args.out.resolve()
    path = args.out / "allocation.csv"
    if args.seeds < 1:
        parser.error("--seeds must be positive")
    if args.first_seed < -(2**31) or args.first_seed + args.seeds > 2**31:
        parser.error("Seeds must fit in a Kotlin Int")
    counts = dict(CASES)
    if args.extra_sizes:
        counts.update(EXTRA_SIZES)
    if not args.replay:
        if sys.platform != "darwin":
            parser.error("Capture requires macOS")
        if path.exists() or (args.out / "allocation.json").exists():
            parser.error("Use a new output directory or --replay")
        if not args.reuse:
            if not args.prior_konanc or Path(args.prior_konanc).resolve() == Path(args.konanc).resolve():
                parser.error("Supply a separate Rust baseline using --prior-konanc or PRIOR_KONANC")
            build(args)
        if args.build_only:
            return
        rows = [launch(args.out, *entry) for entry in plan(args.seeds, args.first_seed, counts)]
        with path.open("x", newline="") as output:
            writer = csv.writer(output)
            writer.writerow(COLUMNS)
            writer.writerows(rows)
    summary = json.dumps(replay(path, args.seeds, args.first_seed, counts), indent=2, allow_nan=False)
    if not args.replay:
        with (args.out / "allocation.json").open("x") as output:
            print(summary, file=output)
    print(summary)


if __name__ == "__main__":
    main()
