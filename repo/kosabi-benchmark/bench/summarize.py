#!/usr/bin/env python3
#
# Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
# Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
#
"""summarize.py <runs.tsv>... : median and spread of the timed runs per configuration.

Prints a Markdown table (config, n, median, min, max, IQR, speedup vs the first config) and writes
<first runs.tsv>.summary.json. Runs with a non-zero exit code are reported and left out.
"""
import json
import statistics
import sys
from pathlib import Path


def load(paths):
    rows = []
    for p in paths:
        for line in Path(p).read_text().splitlines():
            if not line or line.startswith("#"):
                continue
            f = line.split("\t")
            rows.append({"id": f[0], "config": f[1], "block": int(f[2]), "run": int(f[3]), "rc": int(f[4]),
                         "wall_ms": int(f[5]), "kind": f[8] if len(f) > 8 else ("warmup" if f[3] == "0" else "timed")})
    return rows


def quartiles(v):
    if len(v) < 2:
        return v[0], v[0]
    q = statistics.quantiles(v, n=4, method="inclusive")
    return q[0], q[2]


def main():
    rows = load(sys.argv[1:])
    order, by = [], {}
    for r in rows:
        if r["kind"] != "timed":
            continue
        if r["config"] not in by:
            order.append(r["config"]); by[r["config"]] = []
        by[r["config"]].append(r)
    summary = {}
    for c in order:
        ok = [r["wall_ms"] / 1000 for r in by[c] if r["rc"] == 0]
        bad = [r["id"] for r in by[c] if r["rc"] != 0]
        q1, q3 = quartiles(ok) if ok else (0, 0)
        summary[c] = {"n": len(ok), "failed": bad, "median_s": statistics.median(ok) if ok else None,
                      "min_s": min(ok) if ok else None, "max_s": max(ok) if ok else None, "q1_s": q1, "q3_s": q3,
                      "runs_s": ok}
    base = summary[order[0]]["median_s"] if order else None
    print("| Config | n | Median | Min | Max | IQR | Speedup |")
    print("|---|---|---|---|---|---|---|")
    for c in order:
        s = summary[c]
        if s["median_s"] is None:
            print(f"| {c} | 0 | - | - | - | - | - |"); continue
        s["speedup"] = base / s["median_s"] if base else None
        print(f"| {c} | {s['n']} | {s['median_s']:.1f} s | {s['min_s']:.1f} s | {s['max_s']:.1f} s | "
              f"{s['q3_s'] - s['q1_s']:.1f} s | {s['speedup']:.2f}x |")
        if s["failed"]:
            print(f"<!-- {c}: failed runs left out: {', '.join(s['failed'])} -->")
    Path(sys.argv[1] + ".summary.json").write_text(json.dumps(summary, indent=1))


if __name__ == "__main__":
    main()
