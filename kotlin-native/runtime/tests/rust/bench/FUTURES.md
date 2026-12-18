# Worker future performance on Apple silicon

On 18 December 2026 we compared the default C++ runtime, the Rust runtime
at `e8d9e5e7fc5548997ab797a8a0ace8d1704719e3` (prior), and the Rust
implementation accompanying this report. Prior Rust already had the Rust
worker queue. It used the C++ future map and synchronization. All three
builds used the same compiler, Kotlin inputs, optimizations and concurrent
collector. Only the runtime changed.

## Results

The biggest savings came from repeated state reads and consuming completed
jobs. The four-worker batch was faster in every matched round. The single
blocking handoff regressed by 0.23 µs versus prior Rust. It was slower than
C++ in every round. These measurements include thread scheduling. They
do not isolate the cause of the regression.

Each cell gives the median of process P50s followed by the median of process
P99s, in **µs per timed sample**. Change compares Rust P50 to prior Rust
P50 before rounding. Wins count seeds where the new process P50 was lower
than prior Rust.

| Sample | C++ | Prior Rust | Rust | Change | Wins |
| --- | ---: | ---: | ---: | ---: | ---: |
| Consume 16 ready results | 1.21 / 2.83 | 1.17 / 3.10 | 0.75 / 2.46 | −35.7% | 35/36 |
| Poll 16 results four times, then consume | 2.58 / 5.10 | 2.54 / 4.69 | 1.54 / 3.46 | −39.3% | 36/36 |
| Submit one job and block for its result | 4.71 / 9.58 | 4.92 / 9.73 | 5.15 / 9.65 | +4.7% | 8/36 |
| Submit and drain four workers | 10.67 / 21.58 | 10.73 / 21.85 | 8.63 / 17.27 | −19.6% | 36/36 |
| Unpack and replace one tile page | 73.73 / 490.56 | 99.92 / 272.85 | 96.77 / 273.40 | −3.1% | 14/24 |

The [tile workload](Applications.kt) adds a 344 KiB packet, 32 byte arrays,
cache replacement, automatic GC and idle gaps between bursts. Results vary
substantially by launch. The small median shift and 14 wins in 24 rounds
give little evidence of a consistent benefit. Rust still takes 31% longer
than C++ at P50 and 44% less time at P99. Median peak RSS was 54.1 MiB for
Rust, 54.3 MiB for prior Rust and 33.2 MiB for C++. The gap in memory use
predates this port. In the four-worker test peak RSS increased from 9.12
to 9.47 MiB versus prior Rust. RSS covers the whole process.

These are host measurements on one machine. The synthetic jobs perform one
integer XOR through the Kotlin Worker API. They include Kotlin bookkeeping,
boxing and result ownership. They do not measure coroutine dispatch, UI
frame delivery or performance on an iPhone.

## Reproduce

We used an Apple M4 Max with 64 GiB of RAM, macOS 26.6.2 arm64, Xcode
27.2, rustc 1.93.1 (LLVM 21.1.8) and Python 3.10.11. Build the
[host distributions](../../../src/rust/README.md#build-and-switch) from
the two revisions in separate directories. Alternatively, keep a copy
of the prior distribution before rebuilding. Set `OLD` to the prior
distribution's `bin/konanc`. Run the following from the new checkout so
both compilers see the same benchmark sources.

```sh
set -e
bench=kotlin-native/runtime/tests/rust/bench/run.py
out=$(mktemp -d)
NEW="$PWD/kotlin-native/dist/bin/konanc"
for build in old new; do
    compiler="$NEW"
    if [ "$build" = old ]; then compiler="$OLD"; fi
    python3 "$bench" "$out/$build" --konanc "$compiler" --futures roundtrip --rounds 2
    python3 "$bench" "$out/$build" --konanc "$compiler" --app tiles --rounds 1
done
for name in ready poll roundtrip wait; do
    python3 "$bench" "$out/new" --reuse --futures "$name" --rounds 36 \
        --reference "$out/old/futures-rust.kexe" --csv "$out/$name.csv"
done
python3 "$bench" "$out/new" --reuse --app tiles --rounds 24 \
    --reference "$out/old/app-rust.kexe" --csv "$out/tiles.csv"
```

[run.py](run.py) builds with `-opt -Xbinary=gc=cms` and toggles
`-Xbinary=rustRuntime`. Only the launches using `--reuse` contribute to
the table. Finish other builds and tests before starting those launches.
Each seed runs all three binaries in fresh processes. All six launch
orders occur six times per synthetic case and four times for tiles.
Each [synthetic case](README.md#worker-futures-on-macos) warms up with
512 jobs, then measures 4,096. A FIFO barrier excludes submission and
execution from the ready and poll cases. The blocking and multi-worker
cases time submission through consumption. The tile case warms up for 32
pages and measures 256. Percentiles use nearest rank within a process.

## Verify the archived results

The [archive](worker-futures.zip) holds one CSV per case with all 504
process records. This check verifies seed order, sample counts, launch
orders, matching checksums and the synthetic checksum against an independent
calculation. It prints the unrounded timing columns used above.

```sh
python3 - kotlin-native/runtime/tests/rust/bench/worker-futures.zip <<'PY'
import csv, io, itertools, statistics, sys, zipfile

orders = list(itertools.permutations(("cpp", "rust", "prior")))
def checksum(seed):
    h = seed
    for i in range(4096):
        h = (h * 31 + ((seed + i) ^ 0x5a5a5a5a)) % (1 << 64)
    return h if h < 1 << 63 else h - (1 << 64)

with zipfile.ZipFile(sys.argv[1]) as archive:
    for case, samples in (("ready", 256), ("poll", 256), ("roundtrip", 4096), ("wait", 1024), ("tiles", 256)):
        count = 24 if case == "tiles" else 36
        rows = list(csv.DictReader(io.StringIO(archive.read(case + ".csv").decode())))
        assert len(rows) == count * 3
        for i in range(count):
            batch = rows[i * 3:i * 3 + 3]
            assert tuple(r["runtime"] for r in batch) == orders[i % 6]
            assert all((int(r["position"]), int(r["seed"]), r["case"], int(r["samples"])) ==
                       (p, 2026 + i, case, samples) for p, r in enumerate(batch, 1))
            checks = {int(r["checksum"]) for r in batch}
            assert len(checks) == 1
            if case != "tiles":
                assert checks == {checksum(2026 + i)}
        print(case, "median p50 / p95 / p99 in microseconds")
        for runtime in ("cpp", "prior", "rust"):
            group = [r for r in rows if r["runtime"] == runtime]
            print(runtime, *(statistics.median(int(r[k]) for r in group) / 1000
                             for k in ("p50_ns", "p95_ns", "p99_ns")))
PY
```
