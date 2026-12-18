# Large allocations and cross-thread ownership on macOS

The new Rust runtime reduced total active time for all six buffer
workloads relative to both prior Rust and C++. Continuous 64 KiB worker
transfers took 34.1% less time than prior Rust and 26.9% less than C++.
For worker bursts with idle gaps, the reductions were 43.0% and 25.7%.
The [raw results](transfers.zip) include all three runtimes.

The strongest evidence points to allocation and reuse. The local control
improved by 59.8% with no worker involved. A small instrumented handoff
improved by only 1.0% and won 19 of 36 pairs against prior Rust. Those
measurements alone cannot isolate the cost of transferring a handle.
The mixed worker case with a dedicated 197,631-byte buffer
improved by 7.4%. Its median latency still trailed C++ by 15.3%.

The tile workload copies every byte and includes a worker round trip.
Its p99 fell from 260 to 206 µs and peak RSS from 54.33 to 36.18 MiB
compared with prior Rust. C++ still used 3.09 MiB less at peak.

## Allocation policy and tradeoffs

The [allocator](../../../src/rust/heap.rs) groups requests above 2 KiB
through 65,560 bytes into 21 classes, including space for array headers
and the collector word. Threads can use swept pages immediately and
hand off partly used pages on exit. [Submission](../../../src/rust/worker/submission.rs)
passes ownership of a retained handle. Neither implementation copies
the object graph as part of worker submission.

In exploratory runs, clearing each slot on demand limited stalls but
left more work on the producer. Clearing every empty slab in the sweep
improved worker latency and worsened single-thread tail latency. The
selected policy offers up to 16 MiB of empty slabs per epoch and
clears previously full slabs within the first 6 MiB of that budget.
Unused spares expire at the next sweep. A survivor can still pin an
entire slab. The extra class pointers cost 168 bytes per mutator.

The remaining tradeoff is visible in the continuous local control.
Its p99 rose from 5.71 to 12.06 µs and peak RSS rose by 2.34 MiB over
prior Rust. C++ had lower median latency on the local workloads and
8 KiB batches, with substantially higher p99. Mixed local and worker
p99 rose 13.0% and 1.0% over prior Rust. Recursive frames took 1.6%
more active time. The next measurement should attribute local stalls
to allocation, clearing and GC waits before changing the budgets.

## Total active time

Values are milliseconds summed over each process's measured intervals,
then the median across 36 processes. The changes compare unrounded
medians. Negative changes mean less active time. Wins count seeds where
the new runtime took strictly less time than prior Rust. Compare runtimes
within each row because the amount of work varies by workload.

| Workload | C++ | Prior Rust | Rust | vs prior | vs C++ | Wins |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Local, 4 × 64 KiB | 2.368 | 3.305 | 1.328 | −59.8% | −43.9% | 36/36 |
| Worker, 4 × 64 KiB | 6.629 | 7.354 | 4.849 | −34.1% | −26.9% | 36/36 |
| Local, idle gaps | 6.241 | 15.067 | 5.866 | −61.1% | −6.0% | 35/36 |
| Worker, idle gaps | 18.427 | 24.012 | 13.695 | −43.0% | −25.7% | 36/36 |
| Local, mixed | 2.146 | 2.518 | 1.889 | −25.0% | −12.0% | 36/36 |
| Worker, mixed | 6.954 | 6.702 | 6.204 | −7.4% | −10.8% | 34/36 |
| Tile strips | 24.718 | 28.639 | 20.344 | −29.0% | −17.7% | 35/36 |
| Catalog pages | 52.993 | 18.668 | 18.702 | +0.2% | −64.7% | 16/36 |
| Instrumented handoff | 18.894 | 17.233 | 17.054 | −1.0% | −9.7% | 19/36 |
| Small allocations | 5.680 | 3.730 | 3.755 | +0.7% | −33.9% | 19/36 |
| Recursive frames | 4.537 | 4.363 | 4.432 | +1.6% | −2.3% | 8/36 |

The sustained 8 KiB allocation test reports throughput. Its medians were
41246.0 MiB/s for C++, 40729.5 for prior Rust and 51226.0 for Rust,
a 25.8% increase from prior Rust and 24.2% from C++.

## Latency

Each cell gives p50 / p99 in microseconds per sample. Each process
reports nearest-rank percentiles. The table takes the median of each
percentile across processes. The two changes compare against prior Rust.

| Workload | C++ | Prior Rust | Rust | p50 change | p99 change |
| --- | ---: | ---: | ---: | ---: | ---: |
| Local, 4 × 64 KiB | 0.375 / 64.729 | 2.979 / 5.708 | 0.730 / 12.063 | −75.5% | +111.3% |
| Worker, 4 × 64 KiB | 5.250 / 25.188 | 7.125 / 11.250 | 4.666 / 8.459 | −34.5% | −24.8% |
| Local, idle gaps | 2.208 / 96.020 | 11.916 / 64.417 | 2.875 / 62.938 | −75.9% | −2.3% |
| Worker, idle gaps | 13.208 / 94.959 | 20.563 / 76.584 | 10.875 / 63.396 | −47.1% | −17.2% |
| Local, mixed | 0.292 / 59.188 | 2.292 / 4.000 | 1.583 / 4.521 | −30.9% | +13.0% |
| Worker, mixed | 5.166 / 31.917 | 6.479 / 10.146 | 5.958 / 10.250 | −8.0% | +1.0% |
| 8 KiB allocation batches | 1.000 / 309.166 | 5.875 / 11.104 | 4.958 / 8.584 | −15.6% | −22.7% |
| Tile strips | 80.084 / 526.271 | 105.126 / 259.938 | 74.376 / 206.021 | −29.3% | −20.7% |
| Catalog pages | 208.522 / 255.792 | 72.292 / 87.459 | 72.125 / 87.375 | −0.2% | −0.1% |
| Instrumented handoff | 4.271 / 8.833 | 3.875 / 7.750 | 3.771 / 7.771 | −2.7% | +0.3% |
| Small allocations | 4.000 / 18.750 | 3.417 / 7.562 | 3.417 / 7.458 | +0.0% | −1.4% |
| Recursive frames | 4.417 / 5.417 | 4.250 / 4.896 | 4.333 / 5.167 | +2.0% | +5.5% |

## Memory and CPU

Each cell gives median peak RSS in MiB / median process CPU time in ms.
Both come from macOS `wait4` and include startup, warmup and teardown.
CPU combines user and system time across threads. A dash means that the
benchmark driver did not record CPU time for that workload.

| Workload | C++ | Prior Rust | Rust |
| --- | ---: | ---: | ---: |
| Local, 4 × 64 KiB | 25.78 / 6.87 | 26.56 / 7.96 | 28.91 / 6.13 |
| Worker, 4 × 64 KiB | 24.70 / 13.63 | 26.56 / 12.54 | 23.67 / 10.68 |
| Local, idle gaps | 25.84 / 23.05 | 46.40 / 28.79 | 28.98 / 20.63 |
| Worker, idle gaps | 24.88 / 37.40 | 46.56 / 37.98 | 26.23 / 29.90 |
| Local, mixed | 28.38 / 6.35 | 24.30 / 6.37 | 24.98 / 5.99 |
| Worker, mixed | 27.48 / 14.00 | 24.25 / 11.87 | 24.27 / 11.54 |
| 8 KiB allocation batches | 44.77 / – | 47.38 / – | 44.29 / – |
| Tile strips | 33.09 / – | 54.33 / – | 36.18 / – |
| Catalog pages | 17.80 / – | 15.93 / – | 15.98 / – |
| Instrumented handoff | 7.66 / 26.15 | 7.33 / 23.72 | 7.30 / 23.21 |
| Small allocations | 15.56 / 10.46 | 15.38 / 8.96 | 15.44 / 9.02 |
| Recursive frames | 6.48 / 7.26 | 6.28 / 7.04 | 6.34 / 7.11 |

## Methodology

Measured on 18 December 2026 on an Apple M4 Max with 64 GiB of RAM,
macOS 26.6.2 arm64, Xcode 27.2, Kotlin/Native 2.5.255-SNAPSHOT, rustc
1.93.1 (LLVM 21.1.8) and Python 3.10.11. Prior Rust is the saved host
distribution at `56fc2890ea19600a48fa39331e22688b75939f7d`. C++ and the
new Rust runtime come from the checkout containing this report. All
three use the same compiler, standard library and benchmark sources,
`-opt` and `-Xbinary=gc=cms` with the default adaptive scheduler.
Only the two Rust executables use `-Xbinary=rustRuntime=true`.
The macOS `rust_runtime.bc` SHA-256 values were
`7dc689a7bc66de46f1c5d357fce02cd7932af0e5d35139e3350e6d7e7ab99174`
for prior Rust and
`800ae828edcc54d9cca029a5a83cdce2e1d7ecbdba4fbff188afba936894224d`
for new Rust.

The [driver](run.py) launches three fresh processes for each of 36 seeds
starting at 2026. All six launch orders repeat six times. The archive
includes all 1,296 final measurement processes across 12 workloads.
The driver requires matching sample counts and checksums for every trio.
The independent replay below recomputes all six transfer checksums for
every seed, including warmup and final cache drain. The tables exclude
exploratory tuning runs.

- [Transfers.kt](Transfers.kt) warms up for 128 batches then times
  1,024 batches of 256 KiB. Each batch allocates four byte arrays, stamps
  one byte every 4 KiB plus the last byte, and replaces a batch in an
  8 MiB FIFO cache on the caller. Eviction reads the stamps in order and
  checks adjacent zero bytes. Verification of the final 32 batches runs
  after timing. Local production is a control for the same producer on
  a persistent worker with one outstanding future. The worker case
  times the submission, allocation, wait and result adoption together.
  Their difference includes scheduling and concurrent GC effects.
- The regular layout uses four 64 KiB buffers. Idle runs park the caller
  for 1 ms between bursts of 16 batches, outside timed intervals. Mixed
  runs use 3,073, 17,409, 44,031 and 197,631 bytes with no idle gap.
  The largest buffer takes the dedicated allocation path on both Rust
  versions. GC epochs include collections finishing during idle time.
- [Stress.kt](Stress.kt) warms up with 64 MiB then times 512 MiB of
  8 KiB payloads, 32 per batch. Every sixteenth joins a 16 MiB ring.
  Throughput uses elapsed wall time across the timed loop.
- [Applications.kt](Applications.kt) warms up 32 pages and times 256.
  Tiles send a 344 KiB packet to a worker, copy out 32 tiles of 2–32 KiB,
  then return them to a cache holding 32 strips. The caller parks for
  8 ms before every eight strips, outside the timer. The catalog control
  decodes UTF-8 fields, deduplicates IDs and checks saved items.
- [Handoff.kt](Handoff.kt) measures 4,096 instrumented round trips after
  512 warmups. [ThreadState.kt](ThreadState.kt) warms up for 128 batches
  and measures 1,024. The allocation case updates a ring with 2,048 new
  cells per batch. The frame case makes 128 descents to depth 16.

These are host measurements. The transfer test touches memory sparsely.
Tiles include full copies, but omit codecs, drawing, GPU uploads and
the application event loop. They do not measure iPhone frame times.

## Reproduce

Build the [host distributions](../../../src/rust/README.md#build-and-switch)
at both revisions, saving the previous one separately. Set `OLD` to its
absolute `bin/konanc` path. Use the same benchmark sources for all three
runtimes. From the repository root at this revision, build and check each
pair with one pilot round excluded from the analysis.

```sh
set -e
bench=kotlin-native/runtime/tests/rust/bench/run.py
out=$(mktemp -d)
NEW="$PWD/kotlin-native/dist/bin/konanc"
for build in old new; do
    compiler="$NEW"
    if [ "$build" = old ]; then compiler="$OLD"; fi
    python3 "$bench" "$out/$build" --konanc "$compiler" --transfer worker-mixed --rounds 1
    python3 "$bench" "$out/$build" --konanc "$compiler" --app tiles --rounds 1
    python3 "$bench" "$out/$build" --konanc "$compiler" --stress --item-bytes 8192 --rounds 1
    python3 "$bench" "$out/$build" --konanc "$compiler" --threads frames --rounds 1
    python3 "$bench" "$out/$build" --konanc "$compiler" --handoff split --rounds 1
done
```

With the builds idle, run the measurements in the same shell.

```sh
for name in local worker local-idle worker-idle local-mixed worker-mixed \
            stress tiles catalog split alloc frames; do
    case "$name" in
        stress) family=stress; set -- --stress --item-bytes 8192 --retained-mib 16 ;;
        tiles|catalog) family=app; set -- --app "$name" ;;
        split) family=handoff; set -- --handoff "$name" ;;
        alloc|frames) family=threads; set -- --threads "$name" ;;
        *) family=transfer; set -- --transfer "$name" ;;
    esac
    python3 "$bench" "$out/new" --reuse "$@" --rounds 36 \
        --reference "$out/old/$family-rust.kexe" --csv "$out/$name.csv"
done
python3 -m zip -c "$out/transfers.zip" "$out"/*.csv
```

## Verify the archive

Run from the repository root. Substitute `"$out/transfers.zip"` for
the archive path to validate a new run. Output columns are workload,
metric, C++, prior Rust, new Rust, percentage change from prior Rust,
percentage change from C++ and wins against prior Rust. Timings use ns.

```sh
python3 - kotlin-native/runtime/tests/rust/bench/transfers.zip <<'PY'
import csv, io, itertools, statistics, sys, zipfile
from functools import lru_cache

orders = list(itertools.permutations(("cpp", "rust", "prior")))
transfers = ("local", "worker", "local-idle", "worker-idle", "local-mixed", "worker-mixed")
cases = {name: 1024 for name in transfers}
cases.update(stress=2048, tiles=256, catalog=256, split=4096, alloc=1024, frames=1024)

def signed_byte(x):
    return ((x + 128) & 255) - 128

@lru_cache(None)
def checksum(seed, mixed):
    h = seed
    for serial in range(seed, seed + 4 * (128 + 1024)):
        state = serial
        stamps = (1, 5, 11, 49)[(serial - seed) % 4] if mixed else 16
        for _ in range(stamps):
            state = (state * 1664525 + 1013904223) & 0xffffffff
            h = (h * 31 + signed_byte(state >> 24)) & 0xffffffffffffffff
        h = (h * 31 + signed_byte(serial)) & 0xffffffffffffffff
    return h if h < 1 << 63 else h - (1 << 64)

def summarize(name, rows, key):
    cpp, old, new = [[float(r[key]) for r in rows if r["runtime"] == rt]
                     for rt in ("cpp", "prior", "rust")]
    a, b, c = map(statistics.median, (cpp, old, new))
    wins = sum(x > y if key == "mib_per_s" else x < y for x, y in zip(new, old))
    print(name, key, a, b, c, round(100 * (c / b - 1), 2),
          round(100 * (c / a - 1), 2), wins)

with zipfile.ZipFile(sys.argv[1]) as archive:
    assert set(archive.namelist()) == {s + ".csv" for s in cases}
    for name, count in cases.items():
        rows = list(csv.DictReader(io.StringIO(archive.read(name + ".csv").decode())))
        assert len(rows) == 108
        for i in range(36):
            batch = rows[i * 3:i * 3 + 3]
            assert tuple(r["runtime"] for r in batch) == orders[i % 6]
            assert all((int(r["position"]), int(r["seed"]), r["case"], int(r["samples"])) ==
                       (p, 2026 + i, name, count) for p, r in enumerate(batch, 1))
            checks = {int(r["checksum"]) for r in batch}
            assert len(checks) == 1
            if name in transfers:
                assert checks == {checksum(2026 + i, name.endswith("-mixed"))}
            if name in (*transfers, "tiles", "catalog", "stress"):
                assert all(int(r["epochs"]) > 0 for r in batch)
            if name == "stress":
                assert all((int(r["item_bytes"]), int(r["retained_mib"])) == (8192, 16) for r in batch)
        for key in ("p50_ns", "p99_ns", "active_ns", "mib_per_s", "cpu_ns", "rss_mib"):
            if key in rows[0]:
                summarize(name, rows, key)
PY
```
