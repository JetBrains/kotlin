#!/usr/bin/env python3
#
# Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
# Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
#
"""gantt.py <bench2 output dir> <tag> <title> <config>[=<label>]...: the critical path of the median timed run of
each config (from :kotlin-compiler:dist back through the dependency that finished last; tasks of 0.5 s or more),
as a mermaid gantt chart with start and end in milliseconds from the run's first task. Reads runs_<tag>.tsv,
times_<run>.tsv and graph_cfg_<config>.tsv."""
import collections, os, sys

d, tag, title, cfgs = sys.argv[1], sys.argv[2], sys.argv[3], sys.argv[4:]
rows = [l.rstrip("\n").split("\t") for l in open(f"{d}/runs_{tag}.tsv") if not l.startswith("#")]
out = ["```mermaid", "gantt", f"    title {title}", "    dateFormat x", "    axisFormat %M:%S"]
for spec in cfgs:
    c, _, label = spec.partition("=")
    runs = sorted((int(r[5]), r[0]) for r in rows if r[1] == c and r[8] == "timed" and r[4] == "0")
    wall, rid = runs[(len(runs) - 1) // 2]
    times = {}
    for l in open(f"{d}/times_{rid}.tsv"):
        p = l.rstrip("\n").split("\t")
        if len(p) >= 3 and p[1] and p[2]:
            times[p[0]] = (int(p[1]), int(p[2]))
    deps = collections.defaultdict(list)
    graph = f"{d}/graph_cfg_{c}.tsv"
    if not os.path.exists(graph):  # a -cache config shares the task graph of its warm config
        graph = f"{d}/graph_cfg_{c.removesuffix('-cache')}.tsv"
    for l in open(graph):
        if not l.startswith("#"):
            p = l.rstrip("\n").split("\t")
            deps[p[0]] = [x for x in ",".join(p[1:]).split(",") if x]

    def timed_deps(t):
        found, stack, seen = [], list(deps.get(t, [])), set()
        while stack:
            x = stack.pop()
            if x in seen:
                continue
            seen.add(x)
            if x in times:
                found.append(x)
            else:
                stack.extend(deps.get(x, []))
        return found

    t0 = min(s for s, e in times.values())
    path, cur = [], ":kotlin-compiler:dist"
    while cur:
        if cur in times:
            path.append(cur)
        cand = timed_deps(cur)
        cur = max(cand, key=lambda x: times[x][1]) if cand else None
    out.append(f"    section {label or c} ({wall / 1000:.1f} s)")
    for t in reversed(path):
        s, e = times[t]
        if e - s >= 500:
            proj, _, task = t.rpartition(":")
            name = proj.lstrip(":").replace(":", "/") or "root"
            if name.startswith("compiler/"):
                name = name[len("compiler/"):]
            out.append(f"    {name} {task} ({(e - s) / 1000:.1f} s) :{s - t0}, {e - t0}")
out.append("```")
print("\n".join(out))
