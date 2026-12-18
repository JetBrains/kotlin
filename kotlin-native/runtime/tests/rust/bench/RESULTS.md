# Type-ahead latency with the Rust runtime

In a Compose feed on an iPhone 15 Pro, the revised Rust runtime reduced
the median slowest search update by **53% at 120 Hz** and **39% at 60 Hz**
relative to the original Rust build. The biggest change at 60 Hz came on
the second character of each query. The first character still caused
long gaps with both runtimes.

The [original comparison](../ios/RESULTS.md) and [profiling study](../ios/PROFILING.md)
identified two costs. The main thread could wait for concurrent collection
during ranking. Filtering also spent time looking for two-character strings.
The revised build changes both paths, so the end-to-end results measure their
combined effect.

## Phone results

Each column has six launches per rate. Except for the two count rows, each
entry is the median of per-launch measurements. The slowest search update
is the maximum model step across the 240 search callbacks in one launch.
The two percentages above compare medians of those maxima.

| Requested rate | Measurement | C++ | Original Rust | Revised Rust |
| ---: | --- | ---: | ---: | ---: |
| 120 Hz | Slowest search update, ms | 3.865 | 8.481 | 3.964 |
| 120 Hz | Search model total, ms | 72.359 | 86.295 | 74.116 |
| 120 Hz | Full-run callback gap P99, ms | 9.287 | 9.345 | 9.262 |
| 120 Hz | Long gaps per 4,320 callbacks | 8 | 8 | 3 |
| 120 Hz | Process CPU, ms | 2,962 | 2,943 | 2,977 |
| 120 Hz | Peak sampled footprint, MiB | 139.69 | 132.29 | 132.35 |
| 120 Hz | Total GC stopped time, ms | 1.965 | 0.298 | 0.263 |
| 60 Hz | Slowest search update, ms | 6.978 | 11.665 | 7.128 |
| 60 Hz | Search model total, ms | 119.954 | 132.995 | 116.658 |
| 60 Hz | Full-run callback gap P99, ms | 21.954 | 26.797 | 22.028 |
| 60 Hz | Long gaps per 4,320 callbacks | 38 | 58 | 37 |
| 60 Hz | Process CPU, ms | 3,780 | 3,848 | 3,829 |
| 60 Hz | Peak sampled footprint, MiB | 138.97 | 132.10 | 132.24 |
| 60 Hz | Total GC stopped time, ms | 2.001 | 0.288 | 0.277 |

A long gap spans at least 1.5 nominal display periods. At 60 Hz the
original Rust build recorded 9–11 long gaps per launch and the revised
build recorded 5–7. The eighth-longest of 720 intervals determines P99.
That explains why the full-run P99 fell in all six pairs while the
search-only P99 stayed near 27 ms. Display-link timing measures callback
delivery. GPU presentation was not measured.

At 60 Hz the second character accounted for 25 long gaps in 30 attempts
with original Rust, four with revised Rust and eight with C++. The first
character accounted for 29, 30 and 27 respectively. Every first-character
model step finished within 16.67 ms. Profile composition, layout and
presentation alongside the model before attributing the remaining gaps.

Total search model time fell in all twelve matched Rust pairs across the
two rates. Process CPU changed in opposite directions between rates.
Sampled peak footprint stayed close to the original Rust build. These
short measurements on one device cannot establish an energy saving.

## What changed

The revised adaptive concurrent scheduler keeps the 90% collection trigger.
If the remaining 10% of the target leaves less than 2 MiB for concurrent
work, the scheduler increases the wait threshold by the shortfall, capped
at 25% of the target. For a 10 MiB target, collection starts at 9 MiB and
waits begin at 11 MiB. The increase vanishes at 20 MiB. This policy applies
to the default autotuned Rust configuration. Setting
`GC.pauseOnTargetHeapOverflow` to true explicitly retains the nominal
boundary, even though its default getter already reports true.

The ARM64 search path checks two adjacent code units per candidate in
parallel. Each NEON block tests 16 Latin-1 or eight UTF-16 candidates.
The scalar path avoids automatically picking the last character of a
two-unit pattern as its anchor.

Separate diagnostic launches timed the filter, ranking and calling thread
CPU. At 120 Hz, eight of 20 first-character updates originally spent over
2 ms off CPU, compared with zero after the changes. This estimate includes
preemption and clock overhead. At 60 Hz median second-character filter
time fell from 4.174 to 2.959 ms. These timings are excluded from the
main comparison.

## Host results and memory risk

On an M4 Max Mac, 12 rounds of the [fast benchmarks](README.md) took
4.14 seconds using three prebuilt executables. The median two-character
feed update fell from 212.54 to 136.77 µs. The median per-process P99
for cache replacement fell from 165.46 to 42.50 µs. Median cache
replacement time changed little, from 22.44 to 22.52 µs.

A longer study allocated 1.5 GiB per process. For 512-byte items with
16 MiB retained, the first policy raised median peak RSS from 48.61
to 51.05 MiB. That policy allowed an extra 2 MiB even on larger heaps.
Accounting for existing space brought the median back to 48.42 MiB.

**The 8 KiB allocation stress case still shows unexplained RSS spikes.**
One revised launch peaked at 843 MiB. In a 60-round repeat with 16 MiB
retained, original and revised Rust exceeded 100 MiB in eight and nine
launches respectively. Median peak RSS was 49.02 and 49.45 MiB. A separate
36-launch C control with different release schedules peaked below 98 MiB.
It could not reproduce the larger spikes. Investigate outstanding large
allocations and native memory retention between GC snapshots. Darwin
process RSS includes startup and can differ from both Kotlin heap usage
and the iPhone's sampled physical footprint.

## Reproduce the measurements

The [evidence archive](iphone-15-pro-feedback.zip) includes the raw traces,
runtime patches, diagnostic instrumentation, analysis scripts and build
instructions. Its SHA-256 is
`0a0dd86fba98ff0ae761730e89b1fa3221d2fed762017fc3e97ce16452e3d6c1`.

From the repository root, use Python 3.10 or later for offline replay.
The main replay validates 112 launches, 80,640 measured callbacks and
396 per-process host results. The remaining commands verify the longer
allocation study and native control independently.

```sh
bench=kotlin-native/runtime/tests/rust/bench
out=$(mktemp -d)
python3 -m zipfile -e "$bench/iphone-15-pro-feedback.zip" "$out"
(
    set -e
    cd "$out/iphone-feedback"
    python3 -B replay.py
    for study in churn churn/large native; do
        (cd "$study" && python3 -B analyze.py raw.jsonl | cmp - summary.csv)
    done
    cd churn
    python3 -B oracle.py raw.jsonl
    cd large
    python3 -B oracle.py raw.jsonl
    python3 -B oracle.py sampled.jsonl sampled
    python3 -B sampledanalyze.py raw.jsonl sampled.jsonl | cmp - memory.csv
)
```

For new measurements, follow the [physical device setup](../ios/README.md)
and the extracted `iphone-feedback/METHOD.md`. Start from `688491a9260`
and apply `final/runtime.patch` to a separate copy to recreate the revised
build. The earlier candidate and pilot share seeds with the final run.
Keep the three experiments separate.

On 18 December 2026 the final campaign used iOS 27.2.1, Compose 1.13.0,
a shared application KLIB and optimized ARM64 links with `-Xbinary=gc=cms`.
Each of the six seeds from 2026 through 2031 ran with all three runtimes,
using every launch order once per rate. Each fresh process drove 60 warmup
updates followed by 240 updates each for browsing, searching and worker
synchronization. GC and footprint probes sampled every fourth callback.
The 36 ordinary launches and 16 diagnostic launches in `final/` account
for 52 of the 112 launches. See `final/results.txt`, `final/prefix.txt`
and `final/timing.txt` for the detailed breakdown.
