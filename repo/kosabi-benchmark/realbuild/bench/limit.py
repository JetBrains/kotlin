#!/usr/bin/env python3
"""limit.py <graph.tsv> <times.tsv> [--cpu-us N --cores N] [--stdlib-abi S]: the speed limits of one build.

  measured  critical path of the run: from :kotlin-compiler:dist back through the dependency that finished last
  sim       longest path of the recorded task graph with the measured task times (infinite workers)
  ideal     longest path of an idealised Kosabi graph, with the measured task times:
            * every compile waits only for the Kosabi ABIs of the other projects it uses (a project
              without an ABI in the run gets one costing the median ABI/compile ratio of the run);
            * every ABI waits only for its own project's source generators (flat, stand-ins);
            * source generators keep their real dependencies (their runtime classpath), and so does
              packaging (:kotlin-compiler:*);
            * --stdlib-abi S: the build's own standard library has a Kosabi ABI costing S seconds, which
              every task that read the stdlib's classes reads instead (else the real stdlib stays).
  work      CPU time of the build / cores (--cpu-us, --cores)
Prints each bound and its path (tasks of 0.5 s or more).
"""
import argparse
import collections
import statistics
import sys

ap = argparse.ArgumentParser()
ap.add_argument("graph"); ap.add_argument("times")
ap.add_argument("--cpu-us", type=float); ap.add_argument("--cores", type=int, default=160)
ap.add_argument("--stdlib-abi", type=float)
ap.add_argument("--gen-bootstrap-stdlib", action="store_true", help="generators run on the bootstrap stdlib (JetBrains build edit)")
ap.add_argument("--shard", type=float, help="divide real compiles over 3 s by this")
ap.add_argument("--abi-speedup", type=float, help="divide ABIs over 2 s by this")
a = ap.parse_args()

deps = collections.defaultdict(list)
for l in open(a.graph):
    if l.startswith("#"):
        continue
    p = l.rstrip("\n").split("\t")
    deps[p[0]] = [d for d in (p[1].split(",") if len(p) > 1 and p[1] else []) if d]
start, end, outcome = {}, {}, {}
for l in open(a.times):
    p = l.rstrip("\n").split("\t")
    if len(p) >= 4 and p[1].isdigit():
        start[p[0]], end[p[0]], outcome[p[0]] = int(p[1]), int(p[2]), p[3]
t0 = min(start.values())
dur = {t: (end[t] - start[t]) / 1000 for t in start}


def proj(t):
    return t.rsplit(":", 1)[0] or ":"


def name(t):
    return t.rsplit(":", 1)[1]


def path_of(fin, best, last):
    out, t = [], last
    while t:
        out.append(t)
        t = best.get(t)
    return list(reversed(out))


def longest(g, d):
    fin, best = {}, {}
    sys.setrecursionlimit(1000000)

    def f(t):
        if t in fin:
            return fin[t]
        m, b = 0.0, None
        for x in g.get(t, []):
            v = f(x)
            if v > m:
                m, b = v, x
        fin[t] = m + d(t)
        best[t] = b
        return fin[t]
    last = max(g, key=f)
    return fin[last], path_of(fin, best, last), fin


def show(title, total, path, d, fin):
    print(f"{title}: {total:.1f} s")
    for t in path:
        if d(t) >= 0.5:
            print(f"    {fin[t]:6.1f}  {d(t):5.1f}  {t}")


# measured critical path
last = max(end, key=end.get)
cp, t = [], last
while t:
    cp.append(t)
    ds = [x for x in deps.get(t, []) if x in end]
    t = max(ds, key=end.get) if ds else None
cp.reverse()
print(f"measured: {(end[last] - t0) / 1000:.1f} s (from the first task start)")
for t in cp:
    if dur.get(t, 0) >= 0.5:
        print(f"    {(end[t] - t0) / 1000:6.1f}  {dur[t]:5.1f}  {t}")

# simulated, measured graph
tot, path, fin = longest(deps, lambda t: dur.get(t, 0.0))
show("sim", tot, path, lambda t: dur.get(t, 0.0), fin)

# idealised Kosabi graph
abi = {proj(t): t for t in deps if name(t) == "kosabiAbi"}
comp = {}
for t in deps:
    if name(t) in ("compileKotlin", "compileKotlinJvm"):
        comp.setdefault(proj(t), t)
ratios = [dur[abi[p]] / dur[comp[p]] for p in abi if p in comp and dur.get(comp[p], 0) > 0.5 and abi[p] in dur]
ratio = statistics.median(ratios) if ratios else 0.8
GEN = ("generate",)
STDLIB = ":kotlin-stdlib"
packaging = lambda t: t.startswith(":kotlin-compiler:")
generator = lambda t: name(t).startswith(GEN) or name(t) == "run"
ideal, cost = {}, dict(dur)
for t, ds in deps.items():
    p = proj(t)
    if generator(t) or packaging(t):
        ideal[t] = [x for x in ds if not (generator(t) and a.gen_bootstrap_stdlib and proj(x) == STDLIB)]
        continue
    if name(t) == "kosabiAbi":
        ideal[t] = [x for x in ds if proj(x) == p]
        continue
    new = []
    for x in ds:
        q = proj(x)
        if q == p:
            new.append(x)
        elif q == STDLIB and a.stdlib_abi is not None:
            new.append(":kotlin-stdlib:kosabiAbi(ideal)")
        elif q == STDLIB or q.startswith(":dependencies") or q in (":kotlin-stdlib-jdk7", ":kotlin-stdlib-jdk8"):
            new.append(x)
        elif q in abi:
            new.append(abi[q])
        else:
            v = f"{q}:kosabiAbi(ideal)"
            if v not in ideal:
                c = comp.get(q)
                ideal[v] = []
                cost[v] = ratio * dur.get(c, 0.0) if c else 0.0
            new.append(v)
    ideal[t] = new
if a.stdlib_abi is not None:
    ideal[":kotlin-stdlib:kosabiAbi(ideal)"] = []
    cost[":kotlin-stdlib:kosabiAbi(ideal)"] = a.stdlib_abi
for t in list(cost):
    if a.shard and name(t) in ("compileKotlin",) and proj(t) != STDLIB and cost[t] > 3:
        cost[t] /= a.shard
    if a.abi_speedup and name(t).startswith("kosabiAbi") and cost[t] > 2:
        cost[t] /= a.abi_speedup
tot, path, fin = longest(ideal, lambda t: cost.get(t, 0.0))
show(f"ideal (ABI/compile median {ratio:.2f}{', stdlib ABI %.1f s' % a.stdlib_abi if a.stdlib_abi is not None else ''}{', shards %g' % a.shard if a.shard else ''}{', ABIs /%g' % a.abi_speedup if a.abi_speedup else ''})",
     tot, path, lambda t: cost.get(t, 0.0), fin)

if a.cpu_us:
    print(f"work: {a.cpu_us / 1e6:.0f} CPU s / {a.cores} cores = {a.cpu_us / 1e6 / a.cores:.1f} s")
by = collections.Counter()
for t, d in dur.items():
    by[name(t) if name(t) in ("kosabiAbi", "compileKotlin", "compileJava", "jar") else "other"] += d
print("task time by kind (s):", {k: round(v) for k, v in by.most_common()})
