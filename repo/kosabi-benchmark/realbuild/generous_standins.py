#!/usr/bin/env python3
"""generous_standins.py <repo root> <headers dir> <deps.tsv> <projects.tsv> <modes file> <shards spec> [--check]

Every module that `kosabi.shards` selects (spec `<project regex>=<N>,...`, N > 1) needs GENEROUS stand-ins: the
headers of all its project dependencies plus core:util.runtime. A selected list can leave an internal declaration's
implicit type inexact in the module's own ABI, and the shards read internals from that ABI.

Writes <repo root>/kosabi-standins/<project>.txt for each sharded flatsi module (absolute header paths, like
make_headers.sh). With --check it writes nothing and exits 1 if a sharded module is not flatsi or its list
misses a dependency header.
deps.tsv: `<project>\t<comma-separated project dependencies of compileClasspath>` (deps.init.gradle);
projects.tsv: `<project>\t<project dir>` (projects.init.gradle)."""
import os, re, sys

root, headers, deps_f, projects_f, modes_f, spec = sys.argv[1:7]
check = "--check" in sys.argv
deps = {}
for l in open(deps_f):
    p, d = l.rstrip("\n").split("\t"); deps[p] = [x for x in d.split(",") if x]
dirs = dict(l.rstrip("\n").split("\t") for l in open(projects_f))
modes = {}
for l in open(modes_f):
    if "=" in l and not l.startswith("#"):
        k, v = l.strip().split("=", 1); modes[":" + k.replace("\\:", ":")] = v
rules = [(re.compile(r), int(n)) for r, n in (e.rsplit("=", 1) for e in spec.split(",") if e)]


def shards(p):
    for rx, n in rules:
        if rx.fullmatch(p):
            return n
    return 1


def module_headers(p):
    d = dirs.get(p)
    if not d:
        return set()
    rel = os.path.relpath(d, root)
    nested = [os.path.relpath(x, root) for x in dirs.values() if x != d and x.startswith(d + "/")]
    out = set()
    for sub in ("src", "gen"):
        for dp, dn, fs in os.walk(os.path.join(headers, rel, sub)):
            r = os.path.relpath(dp, headers)
            if any(r == n or r.startswith(n + "/") for n in nested):
                continue
            out |= {os.path.join(dp, f) for f in fs if f.endswith((".kt", ".java"))}
    return out


bad = 0
for p in sorted(modes):
    if shards(p) <= 1:
        continue
    want = module_headers(":core:util.runtime") if p != ":core:util.runtime" else set()
    for d in deps.get(p, []):
        # The standard library is a modes entry (its own Kosabi ABI); its sources must never be stand-ins, the
        # compiler reads them as a second copy of the built-ins.
        if d in modes and not d.startswith(":kotlin-stdlib"):
            want |= module_headers(d)
    f = os.path.join(root, "kosabi-standins", p[1:].replace(":", "_") + ".txt")
    if check:
        have = set(open(f).read().split()) if os.path.exists(f) else set()
        if modes[p] not in ("flatsi", "chained") or (modes[p] == "flatsi" and not want <= have):
            print(f"{p}: sharded, mode {modes[p]}, stand-ins miss {len(want - have)} dependency headers")
            bad += 1
    elif modes[p] == "flatsi":
        os.makedirs(os.path.dirname(f), exist_ok=True)
        open(f, "w").write("".join(x + "\n" for x in sorted(want | (set(open(f).read().split()) if os.path.exists(f) else set()))))
        print(f"{p}: {len(want)} generous stand-ins")
sys.exit(1 if bad else 0)
