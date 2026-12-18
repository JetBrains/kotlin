# Thread roots and initialization on macOS arm64

This change moves the compiler's TLS and shadow stack operations, global
registration, and the memory attach and detach paths into the opt-in Rust
runtime. It keeps C++ as the default. See the [runtime design](../../../src/rust/README.md#thread-lifetime-and-platform-services)
for the remaining C++ views and thread binding.

**Worker startup and allocation improved modestly.** Across two passes,
starting a worker, running one job and waiting for termination took
2.2–2.5% less time at P50 than prior Rust. Allocating and storing 2,048
small objects took 1.2% less in both passes. Most of the speed advantage
over C++ was already present in prior Rust.

- The TLS batch P50 moved in opposite directions between passes. Its
  total active time stayed within 1% of prior Rust. P99 rose 3.3–4.3%.
  The frame batch P50 was unchanged or 41 ns slower. These timings
  include application work and the clock read.
- The smaller registry did not consistently improve the first pause.
  With 32 parked workers, P50 matched prior Rust in the first pass
  and rose 12.4% on repeat. P95 rose 2.5% and 5.9%. This remains a
  performance concern. See the [layout experiment](#layout-experiment).
- The instrumented handoff, catalog and tile P50 changes against
  prior Rust reversed sign. Treat them as inconclusive. The clearest
  application gap relative to C++ remains tile transfer. Rust used
  roughly 54 MiB peak RSS versus 33 MiB, and P50 was 27–39% slower,
  despite a 45–51% lower P99. The workload combines scheduling,
  allocation and cross-thread ownership of large arrays.

These are host measurements. Both Kotlin thread programs also linked
for iOS arm64. This run measured neither phone latency nor Compose frames.

## What changed in the generated code

The collector now walks **16 bytes per registered thread**, down from 32.
A pinned 88-byte C++ shell on this target precedes a Rust attachment.
This lets optimized AArch64 code address even the page cache with a
positive immediate offset. In the allocation loop of the measured binary,
the load for the cell's size class is at offset `0xa8` from the thread
node. An earlier layout put the cache before the node and needed an extra
subtraction. The shadow stack link at `0x1f8` is read and written in
the recursive function itself. Both revisions inline frame entry and
exit. Moving the ABI to Rust alone offers little room to shorten this path.

The TLS cache holds a module key, base and bound. A hit avoids the hash
table and offset calculation. The first distinct module no longer needs
an index allocation. In the optimized thread workload the previous Rust
build calls a separate cursor setter. The new build inlines the setter
and calls `lookup_other` only for a cache miss. The executable's
`__text` section measured 300,700 bytes, down from 302,128 bytes
(`llvm-size -m`). These offsets and sizes describe these binaries only.

## Host results

Each latency cell is **P50 / P99 in µs**. The first three rows time
batches of 2,048 operations. Percentage changes and wins in the latency
tables use P50. Lower values are better. Each pass covers 1,152 launches.

### Primary pass

| Sample | C++ | Prior Rust | Rust | vs prior | vs C++ | Wins vs prior |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Read and replace a TLS root | 4.708 / 5.500 | 4.667 / 5.729 | 4.708 / 5.916 | +0.9% | 0.0% | 11/48 |
| Recursive frame batch | 4.417 / 5.146 | 4.250 / 5.229 | 4.250 / 5.000 | 0.0% | −3.8% | 7/48 |
| Allocate and store a batch | 4.084 / 19.625 | 3.500 / 7.458 | 3.459 / 7.417 | −1.2% | −15.3% | 31/48 |
| Start, run and join a worker | 17.834 / 23.646 | 16.625 / 20.480 | 16.209 / 19.770 | −2.5% | −9.1% | 31/48 |
| One instrumented handoff | 4.250 / 8.834 | 3.979 / 7.646 | 3.750 / 7.563 | −5.8% | −11.8% | 26/48 |
| Update a catalog page | 219.417 / 259.604 | 73.000 / 87.563 | 72.813 / 87.396 | −0.3% | −66.8% | 26/48 |
| Transfer a tile strip | 76.562 / 584.605 | 103.209 / 299.854 | 97.334 / 285.896 | −5.7% | +27.1% | 30/48 |

**Total active milliseconds** per process are the sum of the timed
intervals. This includes slow samples and omits the gaps between them.

| Workload | C++ | Prior Rust | Rust | vs prior | vs C++ | Wins vs prior |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Read and replace a TLS root | 4.839 | 4.834 | 4.850 | +0.3% | +0.2% | 19/48 |
| Recursive frame batch | 4.567 | 4.379 | 4.401 | +0.5% | −3.6% | 15/48 |
| Allocate and store a batch | 5.885 | 3.861 | 3.830 | −0.8% | −34.9% | 35/48 |
| Start, run and join a worker | 4.407 | 4.255 | 4.131 | −2.9% | −6.3% | 33/48 |
| One instrumented handoff | 18.786 | 17.237 | 16.848 | −2.3% | −10.3% | 27/48 |
| Update a catalog page | 54.841 | 18.956 | 18.912 | −0.2% | −65.5% | 26/48 |
| Transfer a tile strip | 23.661 | 28.943 | 27.611 | −4.6% | +16.7% | 27/48 |

**Peak RSS in MiB / process CPU in ms** from Darwin wait4 include
warmup, startup, validation and shutdown. CPU includes all child threads.
The app modes only record RSS.

| Workload | C++ | Prior Rust | Rust |
| --- | ---: | ---: | ---: |
| Read and replace a TLS root | 6.50 / 7.94 | 6.31 / 7.84 | 6.28 / 7.90 |
| Recursive frame batch | 6.52 / 7.57 | 6.31 / 7.25 | 6.28 / 7.30 |
| Allocate and store a batch | 15.59 / 10.91 | 15.41 / 9.21 | 15.38 / 9.23 |
| Start, run and join a worker | 11.29 / 9.06 | 6.57 / 9.04 | 6.52 / 8.92 |
| One instrumented handoff | 7.64 / 25.97 | 7.34 / 23.32 | 7.30 / 23.12 |
| Update a catalog page | 17.81 / – | 15.91 / – | 15.99 / – |
| Transfer a tile strip | 33.35 / – | 54.40 / – | 54.64 / – |

**First pause P50 / P95 / full collection P50**, in nanoseconds.
Wins use first pause P50.

| Parked workers | C++ | Prior Rust | Rust | Wins vs prior |
| ---: | ---: | ---: | ---: | ---: |
| 1 | 2208.0 / 3333.5 / 21604.0 | 250.0 / 416.0 / 11145.5 | 209.0 / 500.0 / 10854.0 | 22/48 |
| 8 | 3458.0 / 4749.5 / 30375.0 | 584.0 / 937.5 / 10458.5 | 604.5 / 959.0 / 10104.0 | 17/48 |
| 32 | 7312.5 / 11937.5 / 40812.5 | 1813.0 / 2479.0 / 14187.5 | 1812.5 / 2541.5 / 13542.0 | 28/48 |

### Repeat

| Sample | C++ | Prior Rust | Rust | vs prior | vs C++ | Wins vs prior |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Read and replace a TLS root | 4.604 / 5.146 | 4.625 / 5.271 | 4.292 / 5.500 | −7.2% | −6.8% | 25/48 |
| Recursive frame batch | 4.458 / 5.583 | 4.250 / 5.291 | 4.291 / 5.333 | +1.0% | −3.7% | 6/48 |
| Allocate and store a batch | 3.979 / 16.604 | 3.458 / 6.938 | 3.416 / 6.917 | −1.2% | −14.2% | 26/48 |
| Start, run and join a worker | 17.645 / 23.229 | 16.438 / 20.230 | 16.083 / 20.771 | −2.2% | −8.9% | 32/48 |
| One instrumented handoff | 4.292 / 9.063 | 3.709 / 7.687 | 3.833 / 7.729 | +3.4% | −10.7% | 20/48 |
| Update a catalog page | 211.771 / 268.583 | 72.771 / 89.063 | 73.229 / 90.021 | +0.6% | −65.4% | 23/48 |
| Transfer a tile strip | 78.188 / 515.333 | 104.876 / 290.208 | 108.500 / 284.063 | +3.5% | +38.8% | 17/48 |

**Total active milliseconds** per process are the sum of the timed
intervals. This includes slow samples and omits the gaps between them.

| Workload | C++ | Prior Rust | Rust | vs prior | vs C++ | Wins vs prior |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Read and replace a TLS root | 4.589 | 4.618 | 4.581 | −0.8% | −0.2% | 25/48 |
| Recursive frame batch | 4.539 | 4.342 | 4.359 | +0.4% | −4.0% | 20/48 |
| Allocate and store a batch | 5.664 | 3.722 | 3.687 | −0.9% | −34.9% | 31/48 |
| Start, run and join a worker | 4.496 | 4.185 | 4.147 | −0.9% | −7.8% | 28/48 |
| One instrumented handoff | 18.855 | 16.813 | 17.049 | +1.4% | −9.6% | 19/48 |
| Update a catalog page | 54.455 | 18.822 | 18.898 | +0.4% | −65.3% | 23/48 |
| Transfer a tile strip | 23.729 | 29.007 | 29.578 | +2.0% | +24.6% | 19/48 |

**Peak RSS in MiB / process CPU in ms** from Darwin wait4 include
warmup, startup, validation and shutdown. CPU includes all child threads.
The app modes only record RSS.

| Workload | C++ | Prior Rust | Rust |
| --- | ---: | ---: | ---: |
| Read and replace a TLS root | 6.50 / 7.37 | 6.31 / 7.29 | 6.28 / 7.26 |
| Recursive frame batch | 6.52 / 7.57 | 6.31 / 7.24 | 6.28 / 7.23 |
| Allocate and store a batch | 15.59 / 10.32 | 15.41 / 8.55 | 15.38 / 8.62 |
| Start, run and join a worker | 11.28 / 8.93 | 6.56 / 8.93 | 6.53 / 8.84 |
| One instrumented handoff | 7.66 / 26.08 | 7.34 / 23.12 | 7.30 / 23.34 |
| Update a catalog page | 17.81 / – | 15.91 / – | 15.95 / – |
| Transfer a tile strip | 33.07 / – | 54.49 / – | 54.43 / – |

**First pause P50 / P95 / full collection P50**, in nanoseconds.
Wins use first pause P50.

| Parked workers | C++ | Prior Rust | Rust | Wins vs prior |
| ---: | ---: | ---: | ---: | ---: |
| 1 | 2208.5 / 3333.5 / 20666.0 | 250.0 / 417.0 / 10562.5 | 250.0 / 459.0 / 10750.0 | 20/48 |
| 8 | 3291.5 / 4583.5 / 28437.0 | 625.0 / 958.0 / 10521.0 | 666.5 / 1020.5 / 10583.0 | 17/48 |
| 32 | 6812.5 / 9666.5 / 39041.5 | 1854.0 / 2458.0 / 13833.5 | 2083.0 / 2604.0 / 14750.5 | 16/48 |

## Layout experiment

The selected block places the shadow stack top after the allocator and
TLS storage. An alternative moved it and the TLS span next to the thread
state, ahead of the publication queues and allocator. Compare the three
Rust builds over 96 rounds of the parked-worker test. Numbers are median
first pause P50 in ns. Wins compare grouped to selected within a round.

| Parked workers | Prior Rust | Selected | Grouped | Grouped wins |
| ---: | ---: | ---: | ---: | ---: |
| 1 | 250 | 250 | 250 | 33/96 |
| 8 | 625 | 625 | 625 | 53/96 |
| 32 | 1,854 | 1,959 | 1,875 | 49/96 |

At 32 workers the grouped layout saved 84 ns in the median but won barely
half the comparisons. At one worker its P95 rose from 417 to 459 ns.
In a separate direct comparison across 96 seeds the grouped layout raised
the recursive batch median from 4,250 to 4,292 ns and won only 12 times.
The two layouts tied at P50 for allocation and TLS. I kept the original
field order from the main comparison.

The archive contains `layout/grouped.patch` against this commit. To
rebuild that experiment, apply the patch in a separate checkout and
build the host runtime again. Use the same programs and commands below
with 96 rounds. For the four thread modes, pass the selected Rust binary
as `--reference` and use the grouped build for `rust`. For the parked
test, replace the `cpp` entry in the permutation with `far` (the selected
layout), retain `prior` for the preceding commit and use `rust` for
grouped. These labels preserve the original CSV data.

## Methodology

Measured on 18 December 2026 on an Apple M4 Max with 64 GiB of RAM,
macOS 26.6.2 arm64, Xcode 27.2, Kotlin/Native 2.5.255-SNAPSHOT, rustc
1.93.1 (LLVM 21.1.8) and Python 3.10.11. The baseline Rust runtime
comes from the saved distribution at
`9870f37f002267e05c1d07e0d0ab6e1fff6564b1`. The current checkout
provides both the new Rust and default C++ runtimes. All three builds
use the same Kotlin sources, compiler and standard library, `-opt` and
`-Xbinary=gc=cms`. Only the runtime varies. Earlier development runs
tested different layouts. The archive covers the final comparison
after builds and tests finished.

Each of two passes has 48 rounds of three fresh processes per workload. The six launch
orders repeat eight times. The seven [driver](run.py) workloads use
seeds 2026 through 2073 with matching sample counts and checksums for
each trio. The parked-worker case uses 48 unseeded rounds. Each process
runs all three worker counts and checks the retained arrays. No measured
launches were discarded. Within each process percentiles use nearest
rank. Tables take the median across processes, with changes computed
from unrounded medians. A win means a strictly smaller value at the
same seed or round. Equal values are common at this clock resolution.

- [ThreadState.kt](ThreadState.kt) warms up 128 batches then measures
  1,024 batches of 2,048 operations. TLS follows a chain through 256
  preallocated cells, reading and replacing one `@ThreadLocal` root.
  Recursion holds references across 128 descents to depth 16 per batch.
  Allocation replaces a 256-entry ring and includes reference stores
  and natural GC. The three modes compute the same signed rolling hash.
- Worker startup in the same file warms up 32 times and measures 256
  workers in sequence. Each worker verifies empty TLS, runs one job,
  stores a root and returns its value. Timing includes starting the
  OS thread, handoffs, termination and `waitWorkerTermination`.
- [Handoff.kt](Handoff.kt) reuses one worker and measures 4,096
  instrumented round trips after 512 warmups.
- [Applications.kt](Applications.kt) warms up 32 pages and times 256.
  The catalog decodes UTF-8 fields, deduplicates IDs and checks saved
  items. Tiles transfer a 344 KiB packet to a worker, copy 32 tiles
  back and evict earlier strips from a 32-entry cache. The idle gaps
  between bursts are outside the timed interval. Both cases require
  automatic collections. They omit UI rendering, codecs and GPU uploads.
- [GCServices.kt](../GCServices.kt) parks 1, 8 and 32 workers with
  live stack references. For each count it warms up with three full
  collections and measures 100 more. The first pause uses the runtime's
  reported start and end times. Collection latency measures the whole
  synchronous `GC.collect()` call. Both include work beyond root scanning.

The primary pass runs TLS, frames, allocation, startup, handoff, catalog
and tiles in order. The repeat reverses this sequence to check whether
small differences persist. Both passes finish with the parked-worker
case and use identical executables, seeds and launch orders.

## Reproduce

Build the [host distributions](../../../src/rust/README.md#build-and-switch)
at both revisions. Save the previous one before rebuilding. Set `OLD`
to its absolute `bin/konanc` path. Run these commands from the repository
root in Bash at the revision containing this report. The initial one-round
launches only build and check the executables.

```bash
set -e
tests=kotlin-native/runtime/tests/rust
bench="$tests/bench/run.py"
out=$(mktemp -d)
NEW="$PWD/kotlin-native/dist/bin/konanc"
for build in old new; do
    compiler="$NEW"
    if [ "$build" = old ]; then compiler="$OLD"; fi
    python3 "$bench" "$out/$build" --konanc "$compiler" --threads frames --rounds 1
    python3 "$bench" "$out/$build" --konanc "$compiler" --app tiles --rounds 1
    python3 "$bench" "$out/$build" --konanc "$compiler" --handoff split --rounds 1
done
for name in cpp rust prior; do
    compiler="$NEW"
    rust=true
    if [ "$name" = prior ]; then compiler="$OLD"; fi
    if [ "$name" = cpp ]; then rust=false; fi
    "$compiler" "$tests/GCServices.kt" -opt -Xbinary=gc=cms -Xbinary=rustRuntime=$rust \
        -o "$out/new/gc-$name"
done
```

With builds idle, run the measurements in the same Bash shell.

```bash
for pass in primary repeat; do
    mkdir "$out/$pass"
    names="roots frames alloc startup split catalog tiles"
    if [ "$pass" = repeat ]; then names="tiles catalog split startup alloc frames roots"; fi
    for name in $names; do
        family=threads
        case "$name" in
            split) family=handoff ;;
            catalog|tiles) family=app ;;
        esac
        python3 "$bench" "$out/new" --reuse --"$family" "$name" --rounds 48 \
            --reference "$out/old/$family-rust.kexe" --csv "$out/$pass/$name.csv"
    done
    python3 - "$out/new" "$out/$pass/parked.csv" <<'PY'
import csv, itertools, pathlib, subprocess, sys
root = pathlib.Path(sys.argv[1])
orders = list(itertools.permutations(("cpp", "rust", "prior")))
keys = ["first_pause_p50_ns", "first_pause_p95_ns", "collect_p50_ns"]
with open(sys.argv[2], "x", newline="") as out:
    table = csv.writer(out)
    table.writerow(["round", "position", "runtime", "workers", *keys])
    for i in range(48):
        for p, name in enumerate(orders[i % 6], 1):
            lines = subprocess.check_output(
                [root / f"gc-{name}.kexe", "--benchmark"], text=True, timeout=30
            ).splitlines()
            assert lines[-1] == "OK"
            rows = [line.split() for line in lines if line.startswith("parked_")]
            assert [r[0] for r in rows] == ["parked_1", "parked_8", "parked_32"]
            for case, *data in rows:
                values = dict(token.split("=") for token in data)
                table.writerow([i, p, name, case[7:], *(values[k] for k in keys)])
PY
done
```

## Verify the archived results

The [archive](thread-state.zip) includes 16 CSV files for the two main
passes and five more for the layout experiment. The following replay checks the shape and order
of the data, compares the checksums and independently reconstructs all
four thread workload hashes. Its columns give the workload, metric,
C++, prior Rust, new Rust, percentage changes against prior Rust and
C++, then wins against prior Rust. Timings are in nanoseconds.
The layout comparisons use the labels described above. The parked
layout rows give prior, selected and grouped timings, then grouped wins
against the selected layout.

```sh
python3 - kotlin-native/runtime/tests/rust/bench/thread-state.zip <<'PY'
import csv, io, itertools, statistics, sys, zipfile

orders = list(itertools.permutations(("cpp", "rust", "prior")))
cases = dict(roots=1024, frames=1024, alloc=1024, startup=256,
             split=4096, catalog=256, tiles=256)

def checksum(seed, startup):
    h = seed
    for i in range(256 if startup else 1024):
        value = seed + i
        if not startup:
            # A 256-value cycle repeats eight times per batch.
            base = value
            for _ in range(8):
                value = (value * power + offsets[base % 256]) % (1 << 32)
            if value >= 1 << 31:
                value -= 1 << 32
        h = (h * 31 + value) % (1 << 64)
    return h if h < 1 << 63 else h - (1 << 64)

power = pow(31, 256, 1 << 32)
offsets = [0] * 256
for first in range(256):
    for j in range(256):
        offsets[first] = (offsets[first] * 31 + (first + j) % 256) % (1 << 32)

def summarize(name, rows, keys):
    for key in keys:
        cpp, old, new = [[float(r[key]) for r in rows if r["runtime"] == rt]
                         for rt in ("cpp", "prior", "rust")]
        a, b, c = map(statistics.median, (cpp, old, new))
        print(name, key, a, b, c, round(100 * (c / b - 1), 2),
              round(100 * (c / a - 1), 2), sum(x < y for x, y in zip(new, old)))

def read(archive, run, name):
    path = f"{run}/{name}.csv"
    return list(csv.DictReader(io.StringIO(archive.read(path).decode())))

with zipfile.ZipFile(sys.argv[1]) as archive:
    runs = ("primary", "repeat")
    expected = {
        f"{run}/{s}.csv" for s in (*cases, "parked") for run in runs
    }
    comparison = ("roots", "frames", "alloc", "startup")
    assert set(archive.namelist()) == expected | {
        f"layout/{s}.csv" for s in (*comparison, "parked")
    } | {"layout/grouped.patch"}
    for run in runs:
        print(run)
        for name, count in cases.items():
            rows = read(archive, run, name)
            assert len(rows) == 144
            for i in range(48):
                batch = rows[i * 3:i * 3 + 3]
                assert tuple(r["runtime"] for r in batch) == orders[i % 6]
                assert all((int(r["position"]), int(r["seed"]), r["case"], int(r["samples"])) ==
                           (p, 2026 + i, name, count) for p, r in enumerate(batch, 1))
                checks = {int(r["checksum"]) for r in batch}
                assert len(checks) == 1
                if name in ("roots", "frames", "alloc", "startup"):
                    assert checks == {checksum(2026 + i, name == "startup")}
            keys = ["p50_ns", "p99_ns", "active_ns", "rss_mib"]
            if "cpu_ns" in rows[0]:
                keys.append("cpu_ns")
            summarize(name, rows, keys)
        paused = read(archive, run, "parked")
        assert len(paused) == 432
        for n in ("1", "8", "32"):
            rows = [r for r in paused if r["workers"] == n]
            assert len(rows) == 144
            for i, row in enumerate(rows):
                assert int(row["round"]) == i // 3 and int(row["position"]) == 1 + i % 3
                assert row["runtime"] == orders[(i // 3) % 6][i % 3]
            summarize("parked_" + n, rows, ["first_pause_p50_ns", "first_pause_p95_ns", "collect_p50_ns"])

    for name in comparison:
        rows = read(archive, "layout", name)
        assert len(rows) == 288
        for i in range(96):
            batch = rows[i * 3:i * 3 + 3]
            assert tuple(r["runtime"] for r in batch) == orders[i % 6]
            assert {int(r["checksum"]) for r in batch} == {checksum(2026 + i, name == "startup")}
        summarize("layout_" + name, rows, ["p50_ns", "active_ns"])
    rows = read(archive, "layout", "parked")
    assert len(rows) == 864
    for n in ("1", "8", "32"):
        selected = [r for r in rows if r["workers"] == n]
        assert len(selected) == 288
        for i, row in enumerate(selected):
            label = orders[(i // 3) % 6][i % 3].replace("cpp", "far")
            assert row["runtime"] == label and int(row["round"]) == i // 3
        for key in ("first_pause_p50_ns", "first_pause_p95_ns", "collect_p50_ns"):
            groups = [[int(r[key]) for r in selected if r["runtime"] == rt]
                      for rt in ("prior", "far", "rust")]
            print("layout_parked_" + n, key, *map(statistics.median, groups),
                  sum(x < y for x, y in zip(groups[2], groups[1])))
PY
```
