# Worker dispatch and blocking handoffs

The [previous future port](FUTURES.md) made polling cheaper and left
one-at-a-time blocking calls slower. With the new dispatcher and Apple
handoffs the median round trip fell **27.8% versus prior Rust** and
**22.4% versus C++**. It was lower than both baselines at all 48 seeds.
Median process CPU time for that workload also fell, from 30.69 ms to
23.24 ms versus prior Rust (−24.3%). C++ took 29.44 ms.

A dedicated worker now stays in native state between jobs. On Apple
an idle worker can reserve the next job, and a waiting caller can
reserve its result. The producer moves the value under the existing
lock, unlocks and signals a semaphore. The receiver sleeps until the
signal and takes the value without acquiring the lock again. Neither
side spins. Timers, peeks and additional waiters sharing a busy future
table retain the condition-variable path. See the [runtime notes](../../../src/rust/README.md)
for ownership and shutdown behavior.

## Results on macOS arm64

Cells contain **P50 / P99 in µs per sample**. Change compares the median
of process P50s against prior Rust. Wins count seeds where the new Rust
P50 was lower than the prior Rust P50.

| Sample | C++ | Prior Rust | Rust | Change | Wins |
| --- | ---: | ---: | ---: | ---: | ---: |
| Single blocking call | 4.75 / 10.96 | 5.10 / 10.81 | 3.69 / 8.81 | −27.8% | 48/48 |
| Instrumented single call | 4.54 / 10.90 | 4.79 / 10.85 | 3.85 / 9.33 | −19.6% | 48/48 |
| Same-thread call | 0.208 / 0.875 | 0.083 / 0.791 | 0.083 / 0.791 | 0.0% | 0/48 |
| Score eight previews | 14.50 / 24.63 | 12.83 / 20.79 | 12.17 / 18.27 | −5.2% | 47/48 |
| Drain four workers | 11.35 / 30.06 | 9.25 / 24.54 | 8.85 / 21.92 | −4.3% | 35/48 |
| Consume 16 ready results | 1.17 / 2.81 | 0.75 / 2.33 | 0.46 / 2.17 | −38.9% | 40/48 |
| Poll 16 results four times, then consume | 2.54 / 5.56 | 1.54 / 3.90 | 1.08 / 3.35 | −29.7% | 40/48 |
| Replace one tile page, first run | 67.96 / 462.00 | 92.25 / 299.90 | 89.54 / 343.79 | −2.9% | 15/24 |
| Replace one tile page, repeat | 64.75 / 382.62 | 91.08 / 248.29 | 83.19 / 254.50 | −8.7% | 31/48 |

### Where the time went

The instrumented job records entry and exit on the worker thread.
Dispatch includes submission and the wait for the worker to start.
Return includes publication and consumption of the result. Both include
OS scheduling. Percentiles of separate intervals do not add up to the
percentile of the whole call. The extra timestamps also change the
workload, so use the uninstrumented call as the headline measure.

| Median per phase in µs | C++ | Prior Rust | Rust | Change vs prior Rust |
| --- | ---: | ---: | ---: | ---: |
| Submission through job entry | 2.188 | 2.375 | 1.875 | −21.1% |
| Job exit through result consumption | 2.188 | 2.375 | 1.750 | −26.3% |

Same-thread P50 was tied at 83 ns in every Rust pair. This is only
about two clock ticks. Using the sum of the timed intervals divided by
4,096 instead, each process yields a mean time per job. The medians
of these means were 91.9 ns for Rust, 90.5 ns for prior Rust and
223.8 ns for C++. The new path was 1.6% slower than prior Rust on this
measure and won 22 of 48 pairs.

The preview case includes a small CPU task on each job. Dispatch and
return account for a smaller fraction of the interval. Its 5.2% median
gain held across 47 of 48 pairs. The ready and poll cases exclude
submission and worker execution. They measure consumption after a FIFO
barrier. Their results describe the complete builds and cannot isolate
the cost of waking a blocked thread.

### Larger transfers

The tile case sends a 344 KiB packet to one worker, which unpacks 32
byte arrays for a page cache. Idle gaps, automatic GC and copying make the
timings more variable. In the first 24 rounds the new Rust P99 rose
14.6% versus prior Rust. We repeated this case for 48 rounds using the
same binaries and starting seed, retaining both runs. P99 rose 2.5% in
the repeat and improved in only 21 of 48 pairs. These runs give no
evidence of a consistent tail-latency improvement over prior Rust.

In the repeat, Rust P50 was 28.5% higher than C++ and P99 was 33.5%
lower. Median peak RSS was 54.5 MiB for Rust, 54.1 MiB for prior Rust
and 33.0 MiB for C++. Large transfers and cache memory use remain
worth investigating. These host timings do not establish device frame
rates, battery use or iPhone performance.

## Methodology and reproduction

Measurements were taken on 18 December 2026 on an Apple M4 Max with
64 GiB of RAM, macOS 26.6.2 arm64, Xcode 27.2, rustc 1.93.1 (LLVM 21.1.8)
and Python 3.10.11. The optimized compiler flags were `-opt -Xbinary=gc=cms`
and `-Xbinary=rustRuntime=true` or `false`. C++ uses the default runtime
from this checkout. Prior Rust uses the saved distribution from
`f19810c215ad6f7830f93c46c09c04de47268589`. Rust uses this checkout's
dispatcher and both direct handoffs. The compiler and standard library
sources stayed the same.

For each case [run.py](run.py) starts three fresh processes per seed.
Each of the six runtime orders occurs eight times for the worker cases
and four times for the initial tile run. The separate tile repeat uses
each order eight times. Seeds start at 2026 in every run. All three
builds must agree on sample counts and checksums for every seed.
Each worker case warms up with 512 jobs and measures 4,096. The tile
workload warms up for 32 pages and measures 256. The workers and input
fixtures are created before timing. Worker teardown follows the timed
section.

[Handoff.kt](Handoff.kt) records the same-thread, instrumented and preview
cases. [Futures.kt](Futures.kt) covers the single uninstrumented handoff,
group waits, ready results and polling. [Applications.kt](Applications.kt)
supplies the tile workload. See the [benchmark guide](README.md) for what
each interval includes. Percentiles use nearest rank inside each process.
The tables compare medians of those statistics across processes. Changes
use the unrounded medians. A win is a strictly smaller value at the same
seed. No launches were trimmed. Process CPU and peak RSS come from
`wait4` and include warmup, validation, startup and shutdown. Multiple
threads can accumulate more CPU time than elapsed wall time.

Build [host distributions](../../../src/rust/README.md#build-and-switch)
for both revisions, keeping a copy of the old one before rebuilding.
Set `OLD` to the prior distribution's `bin/konanc`. Run the following in
the new checkout to compile identical Kotlin sources for each build.
The first loop is a compile and smoke check. Keep other builds and tests
idle during the second loop.

```sh
set -e
bench=kotlin-native/runtime/tests/rust/bench/run.py
out=$(mktemp -d)
NEW="$PWD/kotlin-native/dist/bin/konanc"
for build in old new; do
    compiler="$NEW"
    if [ "$build" = old ]; then compiler="$OLD"; fi
    python3 "$bench" "$out/$build" --konanc "$compiler" --futures roundtrip --rounds 1
    python3 "$bench" "$out/$build" --konanc "$compiler" --handoff split --rounds 1
    python3 "$bench" "$out/$build" --konanc "$compiler" --app tiles --rounds 1
done
for name in roundtrip split inline burst wait ready poll tiles; do
    family=futures
    rounds=48
    case "$name" in
        inline|split|burst) family=handoff ;;
        tiles) family=app; rounds=24 ;;
    esac
    python3 "$bench" "$out/new" --reuse --"$family" "$name" --rounds "$rounds" \
        --reference "$out/old/$family-rust.kexe" --csv "$out/$name.csv"
done
python3 "$bench" "$out/new" --reuse --app tiles --rounds 48 \
    --reference "$out/old/app-rust.kexe" --csv "$out/tiles-repeat.csv"
```

## Check the archived measurements

The [raw archive](worker-handoffs.zip) contains nine CSVs covering 1,224
process launches. Replay with Python 3.9 or later from the repository root.
This verifies the launch order, samples, checksums and phase boundaries.
For the XOR cases it also computes an independent checksum. Timings are
in nanoseconds and peak RSS is in MiB. For the mean inline time per job,
divide the median `active_ns` by 4,096.

```sh
python3 - kotlin-native/runtime/tests/rust/bench/worker-handoffs.zip <<'PY'
import csv, io, itertools, statistics, sys, zipfile

orders = list(itertools.permutations(("cpp", "rust", "prior")))
cases = dict(roundtrip=4096, split=4096, inline=4096, burst=512,
             wait=1024, ready=256, poll=256, tiles=256)
cases['tiles-repeat'] = 256

def checksum(seed):
    h = seed
    for i in range(4096):
        h = (h * 31 + ((seed + i) ^ 0x5a5a5a5a)) % (1 << 64)
    return h if h < 1 << 63 else h - (1 << 64)

with zipfile.ZipFile(sys.argv[1]) as archive:
    assert sorted(archive.namelist()) == sorted(c + ".csv" for c in cases)
    for name, samples in cases.items():
        case = name.split("-")[0]
        count = 24 if name == "tiles" else 48
        data = list(csv.DictReader(io.StringIO(archive.read(name + ".csv").decode())))
        assert len(data) == count * 3
        for i in range(count):
            batch = data[i * 3:i * 3 + 3]
            assert tuple(r["runtime"] for r in batch) == orders[i % 6]
            assert all((int(r["position"]), int(r["seed"]), r["case"], int(r["samples"])) ==
                       (p, 2026 + i, case, samples) for p, r in enumerate(batch, 1))
            checks = {int(r["checksum"]) for r in batch}
            assert len(checks) == 1
            if case not in ("burst", "tiles"):
                assert checks == {checksum(2026 + i)}
            if case == "split":
                for r in batch:
                    assert int(r["dispatch_active_ns"]) + int(r["return_active_ns"]) <= int(r["active_ns"])
        metrics = ["p50_ns", "p99_ns", "active_ns", "rss_mib"]
        if case != "tiles":
            metrics += ["cpu_ns"]
        if case == "split":
            metrics += ["dispatch_p50_ns", "return_p50_ns"]
        print(name, "  C++   prior   Rust   % vs prior   % vs C++   wins vs prior / C++")
        for key in metrics:
            cpp, old, new = [[float(r[key]) for r in data if r["runtime"] == name]
                             for name in ("cpp", "prior", "rust")]
            a, b, c = map(statistics.median, (cpp, old, new))
            print(key, a, b, c, round(100 * (c / b - 1), 2), round(100 * (c / a - 1), 2),
                  sum(x < y for x, y in zip(new, old)), sum(x < y for x, y in zip(new, cpp)))
PY
```
