# Allocation throughput and CPU usage on macOS

The largest gains came from short-lived arrays with 128, 256, 512 or
1,024 bytes of payload. Across those four cases in the 24-seed run,
the new Rust runtime completed **7.6%
to 20.7% more updates per second** and consumed **7.2% to 21.3% less
process CPU time** than Rust at `3f6dfe9ee1d`. Mixed records with
strings and buffers gained 4.5% throughput and used 7.2% less CPU.
Small cells used 5.6% less CPU but lost 1.1% throughput.

The sustained 512-byte workload used less CPU in all 72 pairs, with
roughly 3% higher peak resident memory. Tiles used more CPU in both
runs. These are Apple silicon Mac results. We have no new measurements
of iPhone frame times, battery drain or GC pauses.

## Allocation, stores and consumption

Each case keeps 4,096 references in a ring. It overwrites them one by
one and checks the contents after a full turn. The collector runs
automatically. See [Allocation.kt](Allocation.kt) and the
[benchmark instructions](ALLOCATION.md) for counts, retention and
payload sizes.

### First run

We ran 12 matched seeds per case for 252 launches. Changes compare
the two Rust builds. The larger buffers gained throughput and the two
smallest lost throughput. We followed up with fresh seeds and all four
power-of-two payloads served by the new slots.

| Workload | Throughput vs prior | CPU vs prior | Epochs prior → new | Peak MiB prior → new |
|:--|--:|--:|--:|--:|
| 32 B | −1.8% | −0.7% | 209.0 → 209.0 | 15.48 → 15.45 |
| 96 B | −1.5% | 0.0% | 295.0 → 295.0 | 15.61 → 15.58 |
| 128 B | +4.9% | −4.3% | 327.0 → 308.0 | 15.61 → 15.58 |
| 512 B | +16.1% | −16.0% | 900.0 → 633.5 | 15.86 → 15.83 |
| cells | +1.6% | −7.1% | 117.0 → 117.0 | 15.52 → 15.48 |
| mixed | +4.9% | −8.1% | 547.5 → 465.0 | 15.98 → 15.95 |
| bins | +1.4% | −1.0% | 471.5 → 466.0 | 16.43 → 16.58 |

### Follow-up

Twenty-four matched seeds per case, 648 launches. We kept the same
binaries. The two comparisons use the new Rust build as the numerator.
Wins count pairs in which it beat the prior Rust build. The intervals
use paired bootstrap resampling as described below.

**Throughput in millions of updates per second** (higher is better)

| Workload | C++ | Prior Rust | New Rust | vs prior [95% interval] | Wins | vs C++ |
|:--|--:|--:|--:|--:|--:|--:|
| 32 B | 110.3 | 119.7 | 118.0 | −1.0% [−2.1%, −0.2%] | 7/24 | +7.3% |
| 96 B | 90.2 | 105.6 | 105.1 | −0.1% [−0.7%, +0.5%] | 9/24 | +17.3% |
| 128 B | 69.0 | 93.1 | 100.8 | +7.6% [+7.2%, +8.5%] | 21/24 | +47.3% |
| 256 B | 49.4 | 74.3 | 84.0 | +13.0% [+12.0%, +13.6%] | 24/24 | +70.1% |
| 512 B | 34.2 | 48.0 | 56.8 | +18.9% [+17.1%, +19.9%] | 23/24 | +65.9% |
| 1024 B | 17.8 | 31.9 | 38.4 | +20.7% [+19.7%, +22.5%] | 24/24 | +115.6% |
| cells | 226.2 | 355.1 | 353.3 | −1.1% [−3.0%, +1.0%] | 10/24 | +55.6% |
| mixed | 26.6 | 32.7 | 34.0 | +4.5% [+3.7%, +5.0%] | 21/24 | +27.2% |
| bins | 24.8 | 37.7 | 37.5 | −1.0% [−1.2%, +0.4%] | 7/24 | +51.6% |

**Process CPU in milliseconds per launch** (lower is better)

| Workload | C++ | Prior Rust | New Rust | vs prior [95% interval] | Wins | vs C++ |
|:--|--:|--:|--:|--:|--:|--:|
| 32 B | 197.1 | 176.5 | 174.6 | −1.3% [−2.2%, −0.2%] | 20/24 | −11.7% |
| 96 B | 162.0 | 129.3 | 128.2 | −1.3% [−1.9%, −0.7%] | 18/24 | −21.3% |
| 128 B | 154.0 | 119.5 | 110.3 | −7.2% [−7.9%, −6.2%] | 21/24 | −28.4% |
| 256 B | 132.7 | 98.2 | 86.6 | −11.8% [−12.2%, −11.2%] | 24/24 | −34.7% |
| 512 B | 111.8 | 101.9 | 84.3 | −17.6% [−18.6%, −17.0%] | 24/24 | −24.9% |
| 1024 B | 113.6 | 76.0 | 60.0 | −21.3% [−22.4%, −20.5%] | 24/24 | −47.4% |
| cells | 100.5 | 72.2 | 68.4 | −5.6% [−6.6%, −4.3%] | 23/24 | −31.9% |
| mixed | 195.7 | 179.6 | 167.1 | −7.2% [−7.6%, −7.0%] | 22/24 | −13.9% |
| bins | 106.0 | 80.6 | 80.0 | −0.3% [−1.5%, +0.7%] | 14/24 | −24.5% |

The 32-byte case lost throughput in both comparisons with prior Rust.
Its slot size is unchanged. This test cannot separate the effects of
code layout, instruction selection and run-to-run variation. There is
also little evidence for a throughput gain at 96 bytes or when requests
exactly fill previous classes (`bins`). The 512-byte case completed
29.6% fewer collections than prior Rust, but still 8.9% more than C++.
For mixed records those figures are 15.3% fewer and 25.8% more.

## Existing benchmarks

The sustained allocation tests use 2,048 batches per process and a
different live set. Below are medians across 36 seeds. The percentage
changes and win counts refer to matched pairs against prior Rust.

| Payload / retained | C++ MiB/s | Prior MiB/s | New MiB/s | Throughput | Wins | CPU | Wins | P99 time | P99.9 time |
|:--|--:|--:|--:|--:|--:|--:|--:|--:|--:|
| 128 B / 1 MiB | 8,689 | 11,482 | 12,070 | +5.0% | 30 | −5.0% | 32 | +0.5% | −0.8% |
| 512 B / 16 MiB | 13,097 | 13,937 | 17,633 | +27.0% | 35 | −23.4% | 36 | −26.5% | +2.2% |
| 8 KiB / 16 MiB | 37,346 | 46,264 | 45,695 | −0.9% | 14 | +0.7% | 17 | +6.0% | +9.9% |

At 512 bytes, median CPU time fell from 69.3 to 53.1 ms, close to
54.5 ms for C++. Completed collections fell from 43 to 27 with C++
at 25. Median peak RSS **rose** from 48.05 to 49.62 MiB (C++ 49.00).
P99.9 was split 18 wins and 18 losses. The new Rust build also had
an outlier at 128 bytes with a 559 µs P99 against a median P99 of
31 µs. These are batch latencies. They do not measure GC pause time.

The following controls report changes in elapsed active time, process
CPU and P99 against prior Rust. The workloads are described in the
[host benchmark guide](README.md). In particular, tiles and catalog
exercise application logic without rendering a UI.

| Control | Active time | CPU | CPU wins / 36 | P99 |
|:--|--:|--:|--:|--:|
| Thread allocation | +0.2% | −5.6% | 35 | 0.0% |
| Shadow stack frames | −0.6% | 0.0% | 18 | −0.8% |
| Catalog | −0.6% | −0.9% | 22 | +1.0% |
| Tiles | +1.5% | +4.5% | 15 | +5.7% |
| Worker handoff (split) | −1.7% | −1.8% | 22 | −2.8% |
| Worker transfer | +1.7% | −1.2% | 21 | +2.5% |
| Worker transfer, mixed | −0.8% | −0.7% | 20 | −1.1% |
| Worker transfer, idle | +11.9% | +6.4% | 12 | +8.9% |

We repeated four controls to check the tradeoffs. Tile CPU was again
higher (+2.8%, 16 wins), as was active time (+1.4%). Idle worker CPU
increased 1.0% and active time increased 1.1%, much less than on the
first pass. At 8 KiB, throughput rose 1.7% and CPU fell 1.2%, reversing
the first result. Those results do not establish a stable speedup.
The sustained 512-byte result repeated with 25.8% higher throughput,
23.2% lower CPU, 3.0% higher peak RSS and a 26.8% shorter P99. P99.9
remained close (−0.2%). The two 512-byte runs together had 70 out of
72 throughput wins and 72 out of 72 CPU wins.

The separate word-count run used 12 seeds and 71 measured calls per
case and process. The two full passes took 0.4% and 0.9% longer than
prior Rust, and 2.4% and 1.3% less time than C++. Slicing and hashing
took 2.9% longer than prior Rust. The archive includes the individual
durations, feed controls, local transfers and all other control data.
Use `median_paired_pct` for the comparisons above in the host summaries.
The other two percentage columns there compare separate medians.

## What changed

The C++ runtime remains the default. These changes apply to the Rust
runtime selected at link time with `-Xbinary=rustRuntime=true`. No
compiler or Kotlin library changes are required.

### Small allocations

An array needs a 16-byte header and an 8-byte GC link before its payload.
The previous allocator rounded a request above 128 bytes to four classes
per doubling. A buffer with a power-of-two payload crossed a boundary by
24 bytes. A 512-byte buffer therefore occupied 640 bytes, requiring the
runtime to clear more memory and report more allocation pressure.

The [allocator](../../../src/rust/heap.rs) adds four capacities.

| Payload (bytes) | Previous slot | Current slot | Saved per allocation | Slots per 16 KiB page, before → after |
|---:|---:|---:|---:|---:|
| 128 | 160 | 152 | 8 | 102 → 107 |
| 256 | 320 | 280 | 40 | 51 → 58 |
| 512 | 640 | 536 | 104 | 25 → 30 |
| 1,024 | 1,280 | 1,048 | 232 | 12 → 15 |

Page counts account for the 64-byte page header. Each class can also
serve smaller aligned requests. Of the 240 eight-byte steps from 136
through 2,048, 12 use less capacity and 228 retain their previous
capacity. The exact classes through 128 bytes and the larger slab
thresholds are unchanged. Extra metadata keeps its own class.

One 480-byte compile-time table maps a rounded allocation to a class
number and capacity. The index is the request size in words above the
exact range, minus one. The low six bits contain the class index, the
other bits hold capacity in words. The compiler checks the limits and
tests independently reconstruct the expected capacity at each byte.
Exact classes still use arithmetic. A single lookup for all sizes
helped mixed inputs in exploratory measurements but cost time on short
strings. We also tried reusing empty small pages for one more cycle.
Neither lazy nor eager clearing consistently reduced CPU.

Each mutator gains four page pointers (32 bytes). The heap's ready and
handoff tables gain eight pointers (64 bytes). A thread that uses all
four new classes can have four more partially filled pages. Reserving
less per object therefore does not guarantee lower RSS. The pacing
policy itself is unchanged. The scheduler charges the stride, while
survivor statistics still use actual aligned object sizes.

### Sweeping

Previously the collector had to follow each dead object's header to
distinguish a direct type descriptor from extra metadata. The
[sweeper](../../../src/rust/heap/sweep.rs) computes the lowest address
of a detached metadata page once per ordinary sweep. An unmarked
object whose header points below that bound cannot have attached
metadata. It can be counted as swept immediately. All other candidates
take the full existing check, including the acquire load.

Both page lists are detached during the final pause. Ordinary sweep
finishes before metadata sweep. An installation after the pause can
only affect a live or new object. The fast path does not assume that
type descriptors occupy a particular address range. Its benefit depends
on how often the comparison succeeds. The extra traversal is linear in
the number of metadata pages and runs outside the pause in CMS.

The isolated sweep study used the previous allocator in both arms. It
changed only `heap/sweep.rs` and supplied the same marks and metadata
to each run. Each process exercises six cases with 131,072 primitive
arrays per iteration, two warmups and 13 measured sweeps. We alternated
which build ran first over 12 pairs. Changes below compare the medians
of the process medians, in nanoseconds per input array.

| Case | Previous sweep | New sweep | Sweep change | Total change |
|:--|--:|--:|--:|--:|
| Dead objects without metadata | 0.942 | 0.791 | −16.0% | −3.2% |
| Sparse metadata | 0.968 | 0.802 | −17.1% | −4.6% |
| 10% live | 1.175 | 0.941 | −20.0% | −5.7% |
| 75% live | 0.931 | 0.863 | −7.3% | −3.0% |
| Frequent metadata | 1.240 | 0.976 | −21.2% | −5.2% |
| Rounded slots | 2.245 | 1.829 | −18.5% | −2.9% |

Total includes setup, both sweeps, validation and destruction. The test
supplies marks directly and bypasses graph tracing, concurrent mutators,
the scheduler and actual Objective-C disposal. The full Kotlin comparisons
measure the two optimizations together.

## Correctness checks

* All 181 Rust tests passed in checked and optimized arm64 builds and
  under AddressSanitizer. On x86-64 under Rosetta, 182 tests passed
  per configuration.
* The native test binaries reported 1,373 passes. All 40 runtime
  smoke configurations passed, as did the Apple finalizer checks
  and heap dump checks.
* The randomized substring check covered 263,168 cases per
  configuration with both runtimes and both Latin-1 settings.
* Across the two allocation runs, 900 child processes matched the
  independent oracle for warmup and timed results, with at least one
  completed collection per launch. The archived controls verify
  1,620 initial launches, 432 repeat launches and 36 word-count
  launches. The isolated sweeper contributes 24 more processes.

## Method and limitations

Measured on 18 December 2026 on an Apple M4 Max running macOS 26.6.2,
Xcode 27.2, Kotlin/Native 2.5.255-SNAPSHOT, rustc 1.93.1 and LLVM 21.1.8.
The reference is `3f6dfe9ee1d` from the [previous study](../ios/ENERGY.md).
We copied its distribution before rebuilding. For the new workload all
three executables link the same Kotlin library with `-opt -Xbinary=gc=cms`.
The compiler, standard library and benchmark code are held fixed. The
six existing control suites were built with both distributions. Their
C++ executable code sections matched byte for byte.

Each trio uses one seed. The new suite rotates seven cases across
12 seeds, covering all six orders twice per case. The three executables
were launched before the campaign. One additional seed-2026 pass
checked the candidate against the scalar oracle. The measured processes
perform their own warmup. No outliers were removed. The controls then
use 36 seeds across 15 batches and the word-count check uses 12 seeds.
We then ran 24 new seeds (3100–3123) with the same executables, adding
256 and 1,024 byte arrays. This repeats each launch order four times.
Finally we repeated four controls with the same 36 seeds after seeing
the first results. We ran tiles first, then idle workers, 8 KiB and
512-byte stress. The isolated sweep study ran separately, earlier.
No competing builds were intentionally run during the measurements.

The allocation suite counts millions of completed updates per second.
Each update allocates and consumes objects. CPU includes user and
system time across all threads over the lifetime of the process,
including startup, warmup and teardown. It is not a measurement of
collector CPU alone. Peak RSS is the process high-water mark. Epoch
changes count automatic collections completed between the two sample
points. See the [workload description](ALLOCATION.md) for precise
boundaries and counts.

Unless specified otherwise, absolute values are medians across launches.
Changes are medians of `100 × (candidate / baseline − 1)` within matched
seeds. Ratios of the absolute columns can therefore differ. Intervals
are the exact 2.5th and 97.5th percentiles of the resampled median of the
paired changes in the corresponding run. They describe sensitivity to
the observed sample. They cannot account for device, binary layout,
thermal state, scheduling or multiple comparisons. The original cases
and seeds informed exploratory tuning. No runtime changes were made
between the two runs.

The study measures optimized host executables. The arm64 iOS frameworks
were cross-linked and checked for matching exported headers. We did not
measure these changes on an iPhone. The results cannot establish battery
life, application frame timing or pause latency on iOS.

## Reproduce the results

The [archive](allocation.zip) contains the launch data, exact workload
digests, host controls, word-count diagnostic and isolated sweep study.
Its SHA-256 digest is
`a7ab59721f095e6254eacbc254b321db82ecdc9a436727286b9ae3daaaf6dbca`.
Run these commands from the repository root with Python 3.10 or later.
They do not require a compiler or device.

```sh
set -eu
bench=kotlin-native/runtime/tests/rust/bench
data=$(mktemp -d)
python3 -m zipfile -e "$bench/allocation.zip" "$data"
(cd "$data" && shasum -a 256 -c SHA256SUMS)
python3 -B "$bench/allocation.py" "$data" --replay > "$data/replayed.json"
cmp "$data/replayed.json" "$data/allocation.json"
python3 -B "$data/paired.py" > "$data/check.csv"
cmp "$data/check.csv" "$data/paired.csv"
python3 -B "$bench/allocation.py" "$data/extended" --replay --first-seed 3100 --seeds 24 --extra-sizes > "$data/extra.json"
cmp "$data/extra.json" "$data/extended/allocation.json"
python3 -B "$data/paired.py" --extended > "$data/extra.csv"
cmp "$data/extra.csv" "$data/extended/paired.csv"
python3 -B "$data/host/verify.py" "$data/host/report" > "$data/controls.csv"
cmp "$data/controls.csv" "$data/host/summary.csv"
python3 -B "$data/host/verify.py" "$data/host/repeat" --repeat > "$data/repeat.csv"
cmp "$data/repeat.csv" "$data/host/repeat.csv"
python3 -B "$data/words/verify.py"
python3 -B "$data/sweep/study.py"
```

The independent Rust oracle folds values in insertion order. It uses
a second random stream for the key from the previous turn and computes
a scalar label hash directly from ASCII. It avoids Kotlin heap allocation.
`paired.py` checks the warmup and final digests of every launch against
this oracle and uses the existing [bootstrap code](../ios/compare.py).
In `paired.csv`, the wins columns count strict increases for throughput
and strict decreases for other values. A lower epoch count alone does
not imply an improvement. The optional commands below regenerate
the reference values and check them byte for byte.

```sh
rustc --edition 2021 -O "$data/oracle.rs" -o "$data/oracle"
"$data/oracle" > "$data/oracle.csv"
cmp "$data/expected.csv" "$data/oracle.csv"
```

### Rerun on an Apple silicon Mac

Build the [host distributions](../../../src/rust/README.md) at
`3f6dfe9ee1d` and this revision. Set `PRIOR_KONANC` and `KONANC` to
the absolute paths of the respective `bin/konanc` executables. Keep the
same working directory and extracted archive as above. Use fresh output
directories. The control builds use one unmeasured smoke round per pair.

```sh
work=$(mktemp -d)
export PRIOR_KONANC KONANC
python3 -B "$bench/allocation.py" "$work/synthetic" --build-only
OLD="$PRIOR_KONANC" NEW="$KONANC" bash "$data/host/rebuild.sh" "$work/host"
bash "$data/words/rebuild.sh" "$work/words" build

# Complete builds and other heavy work before timing.
python3 -B "$bench/allocation.py" "$work/synthetic" --reuse
python3 -B "$data/paired.py" "$work/synthetic/allocation.csv"
bash "$data/host/measure.sh" "$work/host"
python3 -B "$data/host/verify.py" "$work/host/report"
bash "$data/words/rebuild.sh" "$work/words" run
mkdir "$work/extended"
cp "$work/synthetic/"*.kexe "$work/extended/"
python3 -B "$bench/allocation.py" "$work/extended" --reuse --first-seed 3100 --seeds 24 --extra-sizes
python3 -B "$data/paired.py" --extended "$work/extended/allocation.csv"
bash "$data/host/repeat.sh" "$work/host"
python3 -B "$data/host/verify.py" "$work/host/repeat" --repeat
python3 -B "$data/sweep/study.py" --repo "$PWD" --csv "$work/sweep.csv"
```

The sweep script checks out the pinned sources into a temporary directory
using `git archive`. See `sweep/README.md` and `words/README.md` for their
different warmup and timing protocols. The other host tests use the
[existing benchmark suite](README.md). `build-hashes.txt` identifies the
runtime bitcode and benchmark builds. Paths and UUIDs can affect binary
hashes across builds.
