# Which performance change to try next

These follow-up measurements used the iPhone 15 Pro from the recorded benchmark.
They diagnose specific paths in this workload. They are separate from the
unmodified 56-launch comparison at d8610d6d6d1.

## 1. Reduce main-thread waits for the concurrent collector

The most expensive individual stalls were invisible in the stop-the-world
counter. At 120 Hz, after the first character of each of five searches in each
of four launches per mode, the main thread spent more than 2 ms off CPU on
10 of 20 Rust updates. All ten ended within 1 ms of the end of a collection.
For those ten, median time in the model was 8.26 ms, median main-thread CPU
was 3.77 ms, median time off CPU was 4.56 ms and the overlapping reported
stopped time was only 6 µs. The timing breakdown places the delay during
ranking a large first-letter result set.

| First-character updates | C++ | Rust | Rust with overflow pauses off |
|---|---:|---:|---:|
| Median wall time, ms | 3.39 | 5.80 | 3.66 |
| Median thread CPU, ms | 3.35 | 3.63 | 3.56 |
| Over 2 ms off CPU | 0/20 | 10/20 | 0/20 |
| Model over 8.33 ms | 0/20 | 5/20 | 0/20 |
| Long callback gaps | 0/20 | 3/20 | 0/20 |

Setting GC.pauseOnTargetHeapOverflow to false removed the large waits in
this sample. Fourteen of 20 first-character updates still overlapped a GC.
The median count of collections in the measured window was 26 in both Rust
modes. The median sampled peak was 132.08 MiB with the default and 132.17 MiB
with the pause disabled. These short trials do not establish memory safety
under sustained allocation pressure or improved CPU efficiency.

In kotlin-native/runtime/src/rust/pacer/adaptive.rs, wait_for_assists can
park a mutator until the epoch is complete. GC completion follows concurrent
sweep. Start by counting waits and recording their duration, heap bytes,
target, allocation rate and collector progress at the wait. Test starting
collection early enough to cover a burst, using measured allocation rates
and recent collection times. Keep a hard limit and test sustained memory
pressure, throughput and peak memory alongside UI latency. Avoid globally
disabling the safeguard based on this small diagnostic.

## 2. Speed up substring search

In the two Time Profiler recordings, 67 of 85 Rust Feed.search samples and
60 of 80 C++ samples were in the indexOf call path. The sort accounted for
15 samples in each. Short sample windows support hotspot selection only.

In the 60 Hz diagnostic launches the second character cost a paired median
0.51 ms more CPU with Rust than C++. The median paired increase in filtering
was 0.32 ms and in sorting was 0.10 ms. Off-CPU time was negligible. There
were 10 long callback gaps on 20 second-character updates with Rust and 4
with C++. Each update runs a real search across the same local dataset.

The search heuristic in strings.rs selects a suffix for a leading run. At
length two, pattern[len - 2] equals pattern[0] by definition. Every pair of
distinct code units therefore starts the search at the last character. In
this workload all five second characters are common vowels. The isolated
experiment changes the condition to use suffix selection only for lengths
greater than two. It retains the full equality check.

On four paired seeds at 60 Hz, median paired filtering time fell 0.640 ms,
with lower times for 19 of 20 second-letter updates. CPU time fell by a
paired median of 0.531 ms and the sort changed by only −0.003 ms.
The number of second-letter gaps lasting at least 25 ms fell from 17 to 8.
Whole-run median P99 callback gap fell from 26.83 to 23.38 ms. Each trial
used the default GC policy. In the first pair, queries of other lengths
also ran faster. Excluding that seed, the paired median filtering benefit
was 0.398 ms, 14 of 15 updates improved and long gaps fell from 14 to 8.
These are sensitive to device scheduling, as seen in the different count
for the original Rust build in the earlier 60 Hz diagnostic batch.

Test a dedicated two-code-unit search against the minimal heuristic change.
Cover Latin-1, UTF-16 and mixed representations, first or last characters
that are rare, equal units, empty patterns and nonzero start offsets.
Validate longer repetitive patterns and different corpora, then rerun the
UI experiment on other phones. These five words alone cannot establish
the best generic substring algorithm.

## Decision

Prioritize the scheduler as the cross-workload risk. Pursue short-pattern
lookup as the smaller independent change with a measured benefit in this
app. Keep the existing pause optimizations. Reducing the reported stopped
interval by another few microseconds would leave the observed waits and
string scanning cost largely intact.

All 28 additional timing runs matched every recorded model checksum for
their seed against the committed baseline. These trials used four seeds
and had nominal measured thermal state, no Low Power Mode flags and no
detected missing GC epochs. Measurements are specific to the stated
device and workload. The raw counters, timing patch and summarizer are
in the [diagnostic archive](iphone-15-pro-profile.zip). The Time Profiler
samples were collected separately.

## Reproduce the analysis

From the repository root, use Python 3.9 or later. These commands work
without a phone, Xcode or external dependencies.

```sh
src=kotlin-native/runtime/tests/rust/ios
out=$(mktemp -d)
python3 -m zipfile -e "$src/iphone-15-pro-profile.zip" "$out"
python3 "$out/summarize.py" | diff -u "$out/summary.txt" -
```

The archive contains 28 matched-workload diagnostic launches, 756 query
updates and 165 categorized search samples from two separate Time Profiler
runs. The script regenerates `queries.csv` in the extracted directory.
Compare rows by rate, seed and frame. The first, second and third characters
correspond to offsets 7, 14 and 21 in each 48-update search. The wall time
includes the draw-state read, whereas the thread CPU clock brackets only the
model call. Off-CPU estimates include preemption and measurement noise.
Each pair of launches contains five dependent queries.

Use the archive's README and both patches with a disposable checkout of
`d8610d6d6d1` to repeat the diagnostic runs. See the [baseline protocol](README.md)
and [unmodified benchmark results](RESULTS.md) for the application build,
signing, inputs and limitations. The archive excludes signing credentials,
identifying device metadata and raw Instruments documents. Its SHA-256 is
`aeab2493e06d177a047357627e62d63b5cc0d3eaeb4dc0701709feba45ccc45a`.
