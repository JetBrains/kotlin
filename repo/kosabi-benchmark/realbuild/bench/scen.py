#!/usr/bin/env python3
"""scen.py <graph.tsv> <times.tsv> <shares.json> [measured_wall]: longest-path (infinite workers) what-ifs on one
measured build. A scenario edits task durations and edges; the result is measured_wall - (sim_base - sim_scenario).
shares.json: {"<compile task>": {"frontend": s, "backend": s}} (from the KGP build report)."""
import collections, json, sys, functools

graph_f, times_f, shares_f = sys.argv[1:4]
wall = float(sys.argv[4]) if len(sys.argv) > 4 else None
deps = collections.defaultdict(list)
for l in open(graph_f):
    p = l.rstrip('\n').split('\t')
    if len(p) >= 2 and not p[0].startswith('#'):
        deps[p[0]] = [d for d in p[1].split(',') if d]
start, end = {}, {}
for l in open(times_f):
    p = l.rstrip('\n').split('\t')
    if len(p) >= 3 and p[1].isdigit():
        start[p[0]], end[p[0]] = int(p[1]), int(p[2])
base_dur = {t: (end[t] - start[t]) / 1000 for t in start}
shares = json.load(open(shares_f)) if shares_f != '-' else {}


def sim(dur, dps):
    @functools.lru_cache(None)
    def fin(t):
        return dur.get(t, 0.0) + max((fin(d) for d in dps.get(t, [])), default=0.0)
    tasks = set(dps) | set(dur)
    last = max(tasks, key=fin)
    path = []
    t = last
    while t:
        path.append(t)
        ds = dps.get(t, [])
        t = max(ds, key=fin) if ds else None
    return fin(last), list(reversed(path)), fin


def run(label, edit):
    dur = dict(base_dur)
    dps = {k: list(v) for k, v in deps.items()}
    edit(dur, dps)
    s, path, fin = sim(dur, dps)
    return label, s, [(round(fin(t), 1), round(dur.get(t, 0), 1), t) for t in path if dur.get(t, 0) >= 0.5]


def abi_scale(tasks, f):
    def e(dur, dps):
        for t in tasks:
            if t in dur:
                dur[t] *= f
    return e


def split_backend(mods, n):
    def e(dur, dps):
        for t in mods:
            sh = shares.get(t)
            if t in dur and sh:
                fe, be = sh['frontend'], sh['backend']
                tot = fe + be
                if tot <= 0:
                    continue
                # scale the measured task time by the report's split: frontend whole, backend / n
                dur[t] = dur[t] * (fe + be / n) / tot
    return e


def producer(proj, ratio):
    """Make <proj> a source-ABI producer: its consumers' ABI tasks read <proj>:kosabiAbi (deps = its compile's
    deps, duration = ratio x its compile) instead of its real jar chain."""
    comp = proj + ':compileKotlin'
    real = {proj + ':' + x for x in ('jar', 'compileKotlin', 'compileJava', 'classes')}
    def e(dur, dps):
        abi = proj + ':kosabiAbiSynthetic'
        dps[abi] = [d for d in dps.get(comp, [])]
        dur[abi] = ratio * dur.get(comp, 0)
        for t, ds in dps.items():
            if t.endswith(':kosabiAbi') and any(d in real for d in ds):
                dps[t] = [d for d in ds if d not in real] + [abi]
    return e


def chain(*es):
    def e(dur, dps):
        for x in es:
            x(dur, dps)
    return e


def none(dur, dps):
    pass
