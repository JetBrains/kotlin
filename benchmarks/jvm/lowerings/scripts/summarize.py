#!/usr/bin/env python3
"""Summarizes a TSV written by LoweringBenchmark.

Usage: summarize.py <file.tsv> <warmup-iterations> [--top N] [--compare MODE_A MODE_B] [--names a,b,c]
Prints per phase and mode: median ms, min, max, coefficient of variation, median allocation in MB.
"""
import statistics
import sys
from collections import defaultdict


def load(path, warmup):
    data = defaultdict(lambda: defaultdict(list))  # mode -> name -> [(nanos, bytes, count)]
    for line in open(path):
        iteration, mode, name, nanos, nbytes, count = line.rstrip("\n").split("\t")
        if int(iteration) < warmup:
            continue
        data[mode][name].append((int(nanos), int(nbytes), int(count)))
    return data


def stats(samples):
    ms = [s[0] / 1e6 for s in samples]
    mb = [s[1] / 1e6 for s in samples]
    med = statistics.median(ms)
    cv = (statistics.stdev(ms) / statistics.mean(ms) * 100) if len(ms) > 1 and statistics.mean(ms) > 0 else 0.0
    return med, min(ms), max(ms), cv, statistics.median(mb), statistics.median([s[2] for s in samples])


def main():
    args = sys.argv[1:]
    path, warmup = args[0], int(args[1])
    top = int(args[args.index("--top") + 1]) if "--top" in args else 10 ** 9
    names = args[args.index("--names") + 1].split(",") if "--names" in args else None
    data = load(path, warmup)
    if "--compare" in args:
        i = args.index("--compare")
        a, b = args[i + 1], args[i + 2]
        print(f"{'phase':50} {'A med ms':>9} {'cv%':>5} {'B med ms':>9} {'cv%':>5} {'B/A':>6} {'A MB':>8} {'B MB':>8}")
        rows = []
        for name in data[a]:
            if name.startswith("#") or name not in data[b]:
                continue
            if names is not None and name not in names:
                continue
            sa, sb = stats(data[a][name]), stats(data[b][name])
            rows.append((sa[0], name, sa, sb))
        rows.sort(reverse=True)
        for _, name, sa, sb in rows[:top]:
            ratio = sb[0] / sa[0] if sa[0] else float("nan")
            print(f"{name:50} {sa[0]:9.2f} {sa[3]:5.1f} {sb[0]:9.2f} {sb[3]:5.1f} {ratio:6.3f} {sa[4]:8.1f} {sb[4]:8.1f}")
        return
    for mode, by_name in data.items():
        n = len(next(iter(by_name.values())))
        print(f"== mode {mode} ({n} measured iterations)")
        print(f"{'phase':50} {'med ms':>9} {'min':>9} {'max':>9} {'cv%':>5} {'MB':>8} {'runs':>6}")
        rows = []
        for name, samples in by_name.items():
            if name.startswith("#"):
                print(f"{name:50} {statistics.median([s[2] for s in samples]):.0f}")
                continue
            rows.append((stats(samples), name))
        rows.sort(reverse=True)
        for s, name in rows[:top]:
            print(f"{name:50} {s[0]:9.2f} {s[1]:9.2f} {s[2]:9.2f} {s[3]:5.1f} {s[4]:8.1f} {s[5]:6.0f}")


main()
