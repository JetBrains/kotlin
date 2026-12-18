#!/usr/bin/env python3
#  Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
#  Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.

"""Run matched algorithm trials on an iPhone or verify the stored trace files offline."""

import argparse
import csv
import json
# These standalone benchmark drivers require Python 3.9 or newer.
# noinspection PyCompatibility
from pathlib import Path
import plistlib
# noinspection PyCompatibility
from statistics import median
import subprocess
import tempfile
import time

from run import device, package

CASES = ("sieve", "sort", "bfs", "words", "matrix", "transfer", "allocation")
SAMPLES = 21


def parse(lines, seed):
    if len(lines) != 2 + len(CASES) or lines[-1] != "KNEND" or not lines[0].startswith("KNBEGIN "):
        raise ValueError("Incomplete run for seed {}".format(seed))
    actual, power, thermal, duration = map(int, lines[0].split()[1:])
    if actual != seed or power not in (0, 1) or thermal not in range(4) or duration <= 0:
        raise ValueError("Incorrect header for seed {}".format(seed))
    rows = []
    for i, line in enumerate(lines[1:-1]):
        fields = line.split()
        name = CASES[(seed + i) % len(CASES)]
        if fields[:2] != ["KNCASE", name]:
            raise ValueError("Incorrect case order at seed {}: {}".format(seed, name))
        checksum, elapsed, p50, p95, cpu, epochs = map(int, fields[2:8])
        samples = list(map(int, fields[8:]))
        if len(samples) != SAMPLES or min(samples) <= 0 or elapsed != sum(samples):
            raise ValueError("Invalid timings for {} {}".format(seed, name))
        if (p50, p95) != (median(samples), sorted(samples)[19]) or epochs < 0 or cpu < 0:
            raise ValueError("Invalid counters for {} {}".format(seed, name))
        rows.append(dict(seed=seed, case=name, position=i + 1, power=power, thermal=thermal,
                         checksum=checksum, elapsed_ns=elapsed, p50_ns=p50, p95_ns=p95,
                         cpu_us=cpu, gc_epochs=epochs))
    if sum(r['elapsed_ns'] for r in rows) > duration:
        raise ValueError("Timed work exceeds total runtime for seed {}".format(seed))
    return rows


def capture(args):
    with tempfile.TemporaryDirectory() as work:
        paths = {v: Path(package(args.build, v)) for v in ("cpp", "rust")}
        bundles = {plistlib.loads((p / "Info.plist").read_bytes())["CFBundleIdentifier"] for p in paths.values()}
        if len(bundles) != 1:
            raise ValueError("Both builds must use the same test-only identifier")
        bundle = bundles.pop()
        info = str(Path(work) / "apps.json")
        device("info", "apps", "--device", args.device, "--timeout", "20",
               "--filter", "bundleIdentifier == '" + bundle + "'", "--json-output", info)
        if json.loads(Path(info).read_text())["result"]["apps"] and not args.installed:
            raise ValueError("Test identifier already installed. Refusing to replace another application.")
    args.traces.mkdir(parents=True, exist_ok=True)
    current = None
    for i in range(args.pairs):
        seed = args.seed + i
        checks = []
        for position, variant in enumerate(("cpp", "rust")[::1 if i % 2 == 0 else -1], 1):
            path = args.traces / "{}-{}-{}.trace".format(seed, position, variant)
            if path.exists():
                raise FileExistsError(path)
            print("Starting", seed, variant, flush=True)
            if variant != current:
                device("install", "app", "--timeout", "60", "-d", args.device, str(paths[variant]))
                current = variant
            output = device("process", "launch", "--timeout", "90", "--console", "-d", args.device,
                            bundle, "--", "-seed", str(seed))
            lines = [line for line in output.splitlines() if line.startswith(("KNBEGIN ", "KNCASE ", "KNEND"))]
            rows = parse(lines, seed)
            with path.open("x") as f:
                f.write("\n".join(lines) + "\n")
            checks.append([row["checksum"] for row in rows])
            print("Finished", seed, variant, "thermal", rows[0]["thermal"], "power", rows[0]["power"], flush=True)
            time.sleep(1)
        if checks[0] != checks[1]:
            raise ValueError("Mismatched results for seed {}".format(seed))


def verify(args):
    records = []
    for i in range(args.pairs):
        seed = args.seed + i
        checks = []
        for position, variant in enumerate(("cpp", "rust")[::1 if i % 2 == 0 else -1], 1):
            path = args.traces / "{}-{}-{}.trace".format(seed, position, variant)
            rows = parse(path.read_text().splitlines(), seed)
            checks.append([row["checksum"] for row in rows])
            records.extend(dict(runtime=variant, order=position, **r) for r in rows)
        if checks[0] != checks[1]:
            raise ValueError("Mismatched results for seed {}".format(seed))
    if args.csv:
        with args.csv.open("x", newline="") as f:
            writer = csv.DictWriter(f, fieldnames=records[0].keys())
            writer.writeheader()
            writer.writerows(records)
    print("case  C++_ms  Rust_ms  median_paired_change_pct  lower_pairs")
    for case in CASES:
        cpp, rust = [[r["elapsed_ns"] / SAMPLES / 1e6 for r in records
                      if r["runtime"] == v and r["case"] == case] for v in ("cpp", "rust")]
        delta = [100 * (y / x - 1) for x, y in zip(cpp, rust)]
        print(case, round(median(cpp), 4), round(median(rust), 4), round(median(delta), 2),
              sum(d < 0 for d in delta))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("traces", type=Path)
    parser.add_argument("--build", type=Path, help="packaged framework pair (omit to replay)")
    parser.add_argument("--device")
    parser.add_argument("--installed", action="store_true", help="existing install is this temporary benchmark")
    parser.add_argument("--seed", type=int, default=2026)
    parser.add_argument("--pairs", type=int, default=14)
    parser.add_argument("--csv", type=Path)
    args = parser.parse_args()
    if args.pairs <= 0 or args.seed < 0 or bool(args.build) != bool(args.device):
        parser.error("Use positive pairs and nonnegative seeds. Supply both --build and --device for on-device runs")
    if args.build:
        capture(args)
    verify(args)


if __name__ == "__main__":
    try:
        main()
    except subprocess.CalledProcessError as error:
        raise SystemExit(error.output[-1500:])
