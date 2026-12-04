#!/usr/bin/env python3
#
# Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
# Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
#
"""timeline.py <bench-out> <run-id> [--json out.json] : task timeline and critical path of one run.

Reads times_<id>.tsv (task, start ms, end ms, outcome) and graph_cfg_<config>.tsv (task -> direct
dependencies) written by bench.sh, and runs_*.tsv for the build's start time. The critical path starts at the task that
ends last and walks back, each time to the dependency that ended last. Prints the longest tasks and the
critical path; --json writes both for charts.py.

timeline.py <bench-out> --median <config> picks the timed run of <config> whose wall time is the median.
"""
import json
import statistics
import sys
from pathlib import Path


def runs(out: Path):
    rows = {}
    for p in out.glob("runs_*.tsv"):
        for line in p.read_text().splitlines():
            if line and not line.startswith("#"):
                f = line.split("\t")
                rows[f[0]] = {"id": f[0], "config": f[1], "rc": int(f[4]), "wall_ms": int(f[5]), "c0": int(f[6]),
                              "c1": int(f[7]), "kind": f[8] if len(f) > 8 else ("warmup" if f[3] == "0" else "timed")}
    return rows


def median_run(out: Path, config: str) -> str:
    rs = sorted((r for r in runs(out).values() if r["config"] == config and r["kind"] == "timed" and r["rc"] == 0),
                key=lambda r: r["wall_ms"])
    if not rs:
        raise SystemExit(f"no timed run of {config} in {out}")
    med = statistics.median_low([r["wall_ms"] for r in rs])
    return next(r["id"] for r in rs if r["wall_ms"] == med)


def load(out: Path, rid: str):
    run = runs(out)[rid]
    t0 = run["c0"]
    tasks = {}
    for line in (out / f"times_{rid}.tsv").read_text().splitlines():
        path, s, e, outcome = line.split("\t")
        mod, _, name = path.rpartition(":")
        tasks[path] = {"path": path, "module": mod or ":", "task": name, "start": (int(s) - t0) / 1000,
                       "end": (int(e) - t0) / 1000, "outcome": outcome}
    deps = {}
    gp = out / f"graph_{rid}.tsv"
    if not gp.exists():
        gp = out / f"graph_cfg_{run['config']}.tsv"
    if gp.exists():
        for line in gp.read_text().splitlines():
            if line.startswith("#"):
                continue
            path, _, ds = line.partition("\t")
            deps[path] = [d for d in ds.split(",") if d]
    return run, tasks, deps


def critical_path(tasks: dict, deps: dict) -> list:
    if not tasks:
        return []
    cur = max(tasks.values(), key=lambda t: t["end"])
    chain = [cur]
    while True:
        ds = [tasks[d] for d in deps.get(cur["path"], []) if d in tasks]
        if not ds:
            break
        cur = max(ds, key=lambda t: t["end"])
        chain.append(cur)
    return list(reversed(chain))


def main():
    out = Path(sys.argv[1])
    args = sys.argv[2:]
    rid = median_run(out, args[1]) if args[0] == "--median" else args[0]
    run, tasks, deps = load(out, rid)
    cp = critical_path(tasks, deps)
    executed = [t for t in tasks.values() if t["outcome"] == "EXECUTED"]
    print(f"run {rid}: wall {run['wall_ms'] / 1000:.1f} s, {len(executed)} executed tasks")
    print("longest tasks:")
    for t in sorted(executed, key=lambda t: t["start"] - t["end"])[:10]:
        print(f"  {t['end'] - t['start']:6.1f} s  {t['path']}")
    print("critical path:")
    for t in cp:
        print(f"  {t['start']:6.1f} -> {t['end']:6.1f} s  ({t['end'] - t['start']:5.1f} s)  {t['path']}")
    if "--json" in args:
        Path(args[args.index("--json") + 1]).write_text(json.dumps(
            {"run": run, "tasks": list(tasks.values()), "critical_path": [t["path"] for t in cp]}, indent=0))


if __name__ == "__main__":
    main()
