#!/usr/bin/env python3
"""Compares the modes of a LoweringBenchmark TSV: totals, upkeep entries and every lowering that was skipped in some mode.

Usage: compare-modes.py <file.tsv> <warmup-iterations> [<lowering>,...]
"""
import statistics, re, sys
from collections import defaultdict

tsv = sys.argv[1]
warm = int(sys.argv[2])
only = sys.argv[3].split(',') if len(sys.argv) > 3 else None
d = defaultdict(lambda: defaultdict(list))
cnt = defaultdict(dict)
mb = defaultdict(lambda: defaultdict(list))


def short(mode):
    mode = mode.replace('kotlin.ir.lowering.skip.triggers=', 'gen').replace('kotlin.ir.lowering.skip=', '')
    mode = mode.replace('kotlin.ir.lowering.fragment.check=false', 'fragment-walk').replace('kotlin.ir.lowering.skip.features=false', 'kinds')
    return 'off' if mode == '-' else mode


for l in open(tsv):
    it, mode, name, ns, b, c = l.rstrip('\n').split('\t')
    if int(it) < warm:
        continue
    mode = short(mode)
    if name.startswith('#skipped|'):
        cnt[mode][name[9:]] = int(c)
        continue
    if name.startswith('#'):
        continue
    name = name.replace('[module] ', '')
    d[mode][name].append(int(ns) / 1e6)
    mb[mode][name].append(int(b) / 1e6)


def st(mode, n):
    v = d[mode].get(n, [0.0])
    m = statistics.median(v)
    cv = statistics.stdev(v) / statistics.mean(v) * 100 if len(v) > 1 and statistics.mean(v) > 0 else 0
    return m, cv, min(v), max(v)


modes = list(d)
print('measured iterations per mode:', {m: len(d[m]['<all lowerings>']) for m in modes})
for n in ['<total compilation>', '<all lowerings>', 'PerformByIrFilePhase', '<codegen>', '<summary scan>', '<feature flush>', '<carry scan>']:
    print(n)
    for m in modes:
        if n in d[m]:
            x = st(m, n)
            base = st('off', n)[0]
            print(f"   {m:22} med {x[0]:8.2f} ms  min {x[2]:8.2f} max {x[3]:8.2f} cv {x[1]:4.1f}%  ratio {x[0] / base if base else float('nan'):.3f}  alloc {statistics.median(mb[m][n]):7.1f} MB")
names = sorted({n for m in modes for n in cnt[m]} | set(only or []), key=lambda n: -st('off', n)[0])
if only:
    names = [n for n in names if n in only]
print(f"{'lowering':42} {'off':>6} {'cv%':>4} |" + ''.join(f" {m[:11]:>11} {'cv%':>4} {'skip':>4} |" for m in modes if m != 'off'))
tot = defaultdict(float)
for n in names:
    o = st('off', n)
    tot['off'] += o[0]
    row = f"{n:42} {o[0]:6.2f} {o[1]:4.1f} |"
    for m in modes:
        if m == 'off':
            continue
        x = st(m, n)
        tot[m] += x[0]
        row += f" {x[0]:11.2f} {x[1]:4.1f} {cnt[m].get(n, 0):4} |"
    print(row)
print('SUM of listed', {k: round(v, 1) for k, v in tot.items()})
for m in modes:
    print(m, 'skipped phase runs', sum(cnt[m].values()))
