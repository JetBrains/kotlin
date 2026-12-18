# Rust runtime performance and energy on iPhone

**18 December 2026 · iPhone 15 Pro · Kotlin/Native CMS**

The short-string regression is resolved on this workload. Word count
took **13.2% less time than prior Rust** and finished within 1% of C++.
In the Compose feed, the new pacing policy reduced collection frequency
and total stopped time at both refresh rates. It cost some memory.
Process CPU fell 2.0% at 60 Hz and was effectively flat at 120 Hz.
There was no clear change in the 99th percentile of callback gaps.
The battery readings were inconclusive. Keep the runtime opt-in.

This follow-up compares the C++ default, the Rust version in the
[earlier study](../../../../../output/pdf/Kotlin-Native-Rust-evidence.zip)
and this revision. The [evidence archive](energy.zip) contains 117 phone
launches and 1,656 host launches. Negative percentages mean lower values.
Each phone table reports process medians and the median change within
matched seeds. Brackets give 95% bootstrap intervals in the units of the
change. Comparisons use percentages unless a baseline includes zero,
in which case they use absolute differences. No outliers were removed.

## Strings and algorithms on iPhone

Each time is in ms per call. The word-count case includes delimiter
search, creating 100,000 substrings, hashing and a frequency table.
It exercises several runtime paths in the same loop. The synthetic
tree test retains three complete trees and replaces them one at a time.

| Measurement | C++ | Prior Rust | Revised Rust | vs prior [95%] | vs C++ [95%] |
|:--|--:|--:|--:|--:|--:|
| Word count | 5.623 | 6.417 | 5.588 | −13.16% [−13.45, −11.80] | −0.92% [−2.60, 0.43] |
| Word count CPU | 5.940 | 6.618 | 5.775 | −12.91% [−13.09, −11.43] | −3.02% [−4.62, −1.78] |
| Word count p95 | 5.844 | 6.587 | 5.692 | −13.08% [−13.95, −11.01] | −1.82% [−3.05, −0.79] |
| Tree churn | 3.153 | 2.266 | 2.246 | −1.89% [−2.87, 0.47] | −29.40% [−30.75, −28.19] |
| Worker round trips | 1.171 | 1.018 | 1.031 | +1.62% [−1.09, 2.64] | −12.28% [−13.26, −11.38] |
| Sort | 9.811 | 9.820 | 9.890 | +0.77% [0.32, 1.07] | +0.68% [0.59, 0.92] |
| Prime sieve | 5.658 | 5.561 | 5.568 | +0.18% [−0.16, 0.45] | −1.65% [−1.92, −1.54] |
| Breadth-first search | 12.373 | 12.200 | 12.693 | +3.10% [1.35, 5.24] | +1.87% [1.42, 3.58] |
| Matrix multiply | 9.055 | 9.287 | 9.304 | −0.10% [−1.29, 1.51] | +1.59% [−0.45, 3.21] |

The earlier paper measured an 11.4% Rust slowdown. With these launches,
prior Rust took 13.85% longer than C++ on the paired median and lost in
all 12 triples. Revised Rust beat prior Rust 12 times and C++ seven times.
The wall time interval against C++ crosses zero. The CPU reduction held
against both baselines.
The median GC count during 21 word counts stayed at 20 for both Rust builds.

The earlier batch with the previous polynomial hash already cut word-count
wall time by **12.42%** versus prior Rust [−13.67%, −11.40%]. That build
also included the new scan, substring, equality, allocation and GC paths.
The regression cannot be explained by polynomial hashing alone. Subtracting
the two batch results would confound time drift and layout with the effect
of the final hash implementation.

The retained-tree wall time improvement versus prior Rust is uncertain.
The candidate used 0.80% less CPU for that job [−3.71%, −0.27%], and the
median collection count across 21 calls rose from 27 to 28. Most of the
tree and worker advantages over C++ predate this change. Sorting and BFS
slowed down in both algorithm batches relative to prior Rust. BFS had
a median of ten collections in each build. Inspection found the same
inner traversal instructions at different offsets in the Rust executables.
The cause of the slowdown is unresolved.

### Isolating word-count costs on macOS

The archive's `words` program keeps two independent arrays of token
strings live, fixes the document pair and checks each case separately.
Each entry below is in ns per token. The 36 launches cover 12 seeds and
all six orders twice. For each case take the median of 71 timed calls
after five warmups, then compare within seeds. The verifier regenerates
the expected results from the seeded dictionary and token indices.

| Case | C++ | Prior Rust | Revised Rust | Paired vs prior | Paired vs C++ |
|:--|--:|--:|--:|--:|--:|
| Complete word count | 47.262 | 52.539 | 45.918 | −12.40% | −2.91% |
| Delimiter scan | 9.282 | 11.509 | 6.908 | −39.96% | −25.57% |
| Substring at known offsets | 12.985 | 13.266 | 6.715 | −49.37% | −48.63% |
| Substring with fresh hash | 15.200 | 16.050 | 11.136 | −30.84% | −27.26% |
| Equal-key comparison | 7.710 | 7.767 | 3.166 | −59.05% | −59.00% |
| Cached hash | 0.874 | 0.744 | 0.743 | 0.00% | −11.92% |
| Tally prebuilt tokens | 34.138 | 35.636 | 27.512 | −22.96% | −19.17% |
| Complete word count again | 47.305 | 52.636 | 45.783 | −13.07% | −3.18% |

Scanning, slicing and comparing short keys each improved. Cached hash
reads were flat. The substring-with-hash case includes the copy and
allocation. These paths overlap and share heap state. The times cannot
be added or subtracted to estimate a standalone hashing cost. The two
whole counts bracket the other cases within one process.

## Compose feed on iPhone

Each launch covers scrolling, search and synchronization with a worker.
The GC data refer to collections starting in the 720 measured callbacks.
GC elapsed time overlaps application execution. It does **not** measure
collector CPU. Pause time covers the stopped intervals. Request to resume
also includes waiting for the threads to stop. The longest times in the
tables are medians of the largest individual interval in each launch.
Long callbacks have a gap of at least 1.5 requested periods.

### 60 Hz

| Measurement | C++ | Prior Rust | Revised Rust | vs prior [95%] | vs C++ [95%] |
|:--|--:|--:|--:|--:|--:|
| Observed GCs | 17.000 | 28.000 | 18.000 | −35.71% [−35.71, −33.93] | +5.88% [5.88, 8.82] |
| GC elapsed (ms) | 181.417 | 204.655 | 136.815 | −33.65% [−36.03, −30.14] | −23.70% [−27.64, −21.48] |
| Total paused (ms) | 2.040 | 0.302 | 0.190 | −37.87% [−38.60, −33.35] | −91.05% [−92.10, −88.94] |
| First pauses (ms) | 0.769 | 0.257 | 0.153 | −39.43% [−41.20, −33.71] | −80.16% [−84.18, −71.81] |
| Second pauses (ms) | 1.308 | 0.048 | 0.034 | −30.88% [−33.09, −20.27] | −97.54% [−97.64, −96.99] |
| Longest pause (µs) | 400.145 | 19.729 | 16.666 | −18.95% [−43.74, 14.85] | −95.54% [−96.22, −92.84] |
| Total request to resume (ms) | 2.241 | 0.380 | 0.251 | −29.74% [−37.02, −5.06] | −88.82% [−90.59, −81.88] |
| Longest request to resume (µs) | 401.104 | 21.104 | 27.604 | +20.24% [−29.23, 363.15] | −93.57% [−95.69, −68.92] |
| Process CPU (ms) | 3806.412 | 3842.986 | 3784.768 | −1.95% [−4.53, −1.07] | −0.85% [−2.79, 0.81] |
| Model work (ms) | 142.284 | 132.999 | 130.104 | −2.00% [−9.60, 5.06] | −8.56% [−16.21, −2.34] |
| Search model work (ms) | 116.086 | 107.348 | 103.797 | −3.92% [−10.24, 6.33] | −11.63% [−17.32, −3.86] |
| Callback gap p99 (ms) | 21.406 | 20.933 | 20.787 | −1.38% [−3.99, 1.71] | −1.96% [−9.89, 0.26] |
| Long callbacks | 5.000 | 6.000 | 5.500 | −8.33% [−16.67, 20.00] | 0.00% [−18.75, 35.00] |
| Peak footprint (MiB) | 139.431 | 132.486 | 133.720 | +0.77% [0.35, 1.19] | −4.20% [−4.67, −3.70] |

The revised collector ran 18 times in five launches and 19 in one.
Prior Rust ran 28 times and C++ ran 17 in every launch. Revised Rust
spent less time stopped and used less process CPU in all six comparisons
with prior Rust. It also used roughly one more MiB at peak. Callback p99
and long gaps show no reliable improvement. The longest individual
request-to-resume interval across the six launches rose from 72.0 to
165.7 µs, while the largest measured stopped interval fell from 70.8 to
39.9 µs. A better cumulative result does not guarantee a shorter worst
handshake.

### 120 Hz

| Measurement | C++ | Prior Rust | Revised Rust | vs prior [95%] | vs C++ [95%] |
|:--|--:|--:|--:|--:|--:|
| Observed GCs | 16.000 | 26.000 | 17.000 | −34.62% [−34.62, −32.69] | +6.25% [3.13, 9.38] |
| GC elapsed (ms) | 165.684 | 184.279 | 128.789 | −30.63% [−32.35, −27.09] | −23.55% [−25.84, −19.72] |
| Total paused (ms) | 1.925 | 0.273 | 0.193 | −28.67% [−43.22, −12.01] | −89.17% [−90.70, −88.39] |
| First pauses (ms) | 0.682 | 0.222 | 0.157 | −32.42% [−42.99, −17.66] | −76.64% [−78.67, −74.11] |
| Second pauses (ms) | 1.288 | 0.053 | 0.034 | −37.21% [−46.23, 50.96] | −97.13% [−97.62, −94.90] |
| Longest pause (µs) | 342.708 | 30.937 | 23.063 | −6.66% [−60.82, 82.19] | −91.39% [−95.55, −82.25] |
| Total request to resume (ms) | 2.138 | 0.419 | 0.337 | −26.17% [−56.66, 14.72] | −86.89% [−88.88, −75.95] |
| Longest request to resume (µs) | 343.604 | 77.209 | 118.209 | −20.16% [−82.74, 364.95] | −87.78% [−94.00, −19.02] |
| Process CPU (ms) | 2986.485 | 2978.636 | 2985.722 | +0.11% [−2.13, 2.23] | −0.35% [−1.44, 2.67] |
| Model work (ms) | 92.563 | 85.439 | 85.399 | −0.05% [−2.78, 2.36] | −6.96% [−11.36, −4.36] |
| Search model work (ms) | 73.339 | 66.633 | 65.921 | −1.54% [−4.57, 1.49] | −9.61% [−14.25, −7.48] |
| Callback gap p99 (ms) | 9.277 | 9.239 | 9.299 | +0.39% [−0.21, 1.03] | −0.17% [−1.76, 0.93] |
| Long callbacks | 1.000 | 0.500 | 0.000 | −0.50 [−2.00, 0.00] | −1.00 [−1.50, 0.00] |
| Peak footprint (MiB) | 139.853 | 132.603 | 134.861 | +1.70% [1.19, 2.74] | −3.70% [−3.92, −2.41] |

At 120 Hz total stopped time again fell in every comparison with prior
Rust. Individual pauses varied considerably. The longest stopped interval
in any revised launch reached 77.3 µs, versus 148.3 µs in prior Rust and
438.9 µs in C++. The six revised launches had zero long callback gaps,
compared with five each in prior Rust and C++. That small sample cannot
establish a lower rate of visible stuttering. The long callback row uses
absolute count changes since the baselines include zero.

The revised build still scheduled about one extra collection per run
relative to C++ at both rates. Sampled footprint remained below C++ at
both rates. Process CPU was effectively flat at 120 Hz despite the drop
in cumulative GC elapsed time. The short 60 Hz CPU reduction did not
carry over to the sustained experiment. All 36 short launches reported
nominal thermal state, Low Power Mode off and no skipped epochs in the
measurement window. The probe can miss a collection still in progress at
the end of the drain.

## Sustained energy and battery

Across nine one-minute measurement windows, the app processed 32,400
updates at about 59.99 callbacks per second. Every one of the 549 samples
reported battery power, nominal thermal state, Low Power Mode off, a
brightness setting of 0.350 and **100% charge**. The test did not resolve
whole-device drain. A zero reading here is a limit of the measurement.

| Measurement | C++ | Prior Rust | Revised Rust | vs prior [95%] | vs C++ [95%] |
|:--|--:|--:|--:|--:|--:|
| Task energy (mJ) | 832.41 | 808.64 | 811.78 | +0.39% [−4.08, 3.84] | −2.48% [−3.78, 0.75] |
| Mean task power (mW) | 13.87 | 13.47 | 13.53 | +0.39% [−4.08, 3.84] | −2.48% [−3.78, 0.77] |
| CPU (ms) | 19149.45 | 19328.12 | 19403.28 | +0.83% [−1.27, 3.29] | +1.33% [−0.86, 3.04] |
| Interrupt wakeups | 11378.00 | 11355.00 | 11261.00 | −0.81% [−2.70, −0.72] | −1.03% [−2.52, −0.43] |
| Peak footprint (MiB) | 136.25 | 129.64 | 131.33 | +1.01% [0.96, 1.30] | −3.75% [−4.27, −3.30] |

The three revised Rust energy readings were 827.55, 811.78 and 804.72 mJ.
The differences versus prior Rust had both signs. With only three pairs
the interval covers their full range. The data support no claim of an
energy saving. Interrupt wakeups fell in all three pairs. They are only
one contributor to energy. Peak footprint rose about 1% over prior Rust.

The Xcode Power Profiler could not attach in this session. The table uses
the in-process Mach counter described below. An independent experiment
should start below the full-charge plateau, use longer matched sessions,
control other activity and compare a calibrated device power measurement
with the process estimates. The runner accepts `--cycles` up to 60
(about 12 measured minutes per launch at 60 Hz).

## Allocation and other workloads on macOS

The [host suite](../bench/README.md) ran 36 seeds with all six orders
balanced in each batch. The table covers 1,620 launches. Each row gives
the median of per-process statistics, the median paired change against
prior Rust and the number of strict wins out of 36. **Higher is better
only for throughput in MiB/s.** Active time sums timed intervals. CPU and
peak RSS in the archive include setup and teardown. These results test
different code and scheduling conditions from the phone.

| Workload | Metric | C++ | Prior Rust | Revised Rust | Paired vs prior | Wins |
|:--|:--|--:|--:|--:|--:|--:|
| `dense` | p50 µs | 382.729 | 35.125 | 29.395 | −15.60% | 36 |
| `feed_pair` | p50 µs | 183.000 | 138.188 | 138.105 | 0.34% | 15 |
| `feed_other` | p50 µs | 135.458 | 93.084 | 93.584 | 0.85% | 15 |
| `latin_pair` | p50 µs | 38.541 | 17.584 | 18.084 | 2.25% | 9 |
| `wide_pair` | p50 µs | 61.604 | 20.145 | 20.625 | 2.60% | 6 |
| `wide_varied` | p50 µs | 69.625 | 28.166 | 28.146 | −1.30% | 23 |
| `catalog` | active ms | 56.375 | 19.053 | 18.541 | −3.37% | 33 |
| `tiles` | active ms | 20.206 | 15.733 | 18.305 | 9.14% | 13 |
| `alloc` | p50 µs | 4.083 | 3.459 | 3.459 | 0.01% | 9 |
| `alloc` | active ms | 5.863 | 3.807 | 3.835 | 0.97% | 12 |
| `alloc` | CPU ms | 10.867 | 9.271 | 9.241 | −0.08% | 18 |
| `frames` | active ms | 4.635 | 4.479 | 4.532 | 0.99% | 6 |
| `burst` | p50 µs | 15.042 | 22.291 | 22.708 | 1.45% | 12 |
| `stress-128` | MiB/s | 8996.0 | 11955.5 | 11459.0 | −4.62% | 1 |
| `stress-512` | MiB/s | 12890.0 | 13499.0 | 12869.0 | −2.15% | 13 |
| `stress` | MiB/s | 36129.0 | 43052.0 | 41802.5 | −0.68% | 18 |
| `local` | active ms | 2.340 | 1.284 | 1.280 | −0.31% | 20 |
| `local-idle` | active ms | 3.554 | 3.447 | 2.878 | −15.83% | 21 |
| `local-mixed` | active ms | 2.280 | 2.143 | 2.184 | 2.80% | 13 |
| `worker` | active ms | 6.787 | 4.952 | 5.112 | 3.55% | 9 |
| `worker-idle` | active ms | 17.088 | 12.419 | 13.060 | −0.95% | 19 |
| `worker-mixed` | active ms | 7.163 | 6.459 | 6.441 | −0.23% | 19 |
| `split` | active ms | 19.166 | 16.936 | 17.789 | 3.00% | 4 |

The catalog combines decoding, duplicate detection and string-key lookups.
It improved in 33 of 36 launches. Repetitive-prefix search improved in
all 36. The common single-field object ring was effectively flat at the
median. Its p99 fell from 7.584 to 7.209 µs by separate medians but the
paired change was only −0.30%. This does not establish a general speedup
for small objects.

The split at 128 bytes includes object overhead. A 128-byte payload is
already on the rounded path. Both smaller byte-array stress tests lost
throughput, especially the 128-byte case. A separate experiment with
a class lookup table helped the middle sizes but produced inconsistent
results for other workloads. It is excluded from the recorded comparison.
The worker, split handoff and tile regressions deserve follow-up. For
tiles only 13 of 36 runs beat the prior build on active time, even
though the revised median still beats C++. Consult `host/summary.csv`
for the tails, RSS, epoch counts and changes between separate medians.

## Runtime changes

The changes apply to the opt-in Rust runtime. The C++ runtime remains
the default. No compiler lowering, Kotlin application code or object
layout changed for the comparison.

- **Short strings.** On little-endian ARM64 the forward UTF-16 search
  checks 16 characters per iteration and takes the first matching nibble
  from a NEON mask. A substring copy or same-encoding equality check
  between 8 and 32 bytes uses four in-bounds words. Some words overlap.
  Comparisons ignore Latin-1 padding. Mixed encodings still use code units.
- **Hashing.** Reuse the flags already read on a cache miss. The ARM64
  polynomial hash now weights overlapping vectors to process a tail of
  4–15 code units without counting any unit twice. The mathematical
  result still uses powers of 31 modulo 2³². Cached zero stays distinct
  from an uncomputed hash.
- **Allocation and sweep.** Reuse the array publication path inside string
  creation. Inline the exact size classes through 128 bytes and move the
  rounded size calculation out of that path. Walk consecutive occupied
  slots with a single cursor test until reaching the next free run.
- **Adaptive pacing.** After a collection under allocation pressure, take
  some of the reservation remaining after sweep into account for the next
  threshold. Recompute from live bytes each cycle. The nominal target can
  rise by at most 25%. The existing wait allowance applies on top, so the
  limit does **not** bound peak memory or mutator waits. Foreground state,
  automatic tuning and default settings gate this change. See the
  [scheduler description](../../../src/rust/README.md) for the formula
  and exceptions.

## Protocol

The frameworks used optimized arm64 code and the default concurrent
mark-and-sweep collector (CMS).
The prior Rust baseline is `35deef79c1e`, with the same runtime as
`62a56cb7e98`. Build the same application KLIB once for each suite. Link
against C++, prior Rust and the changed Rust runtime. Keep the Objective-C
driver identical across each set of three packages. In the first two
energy launches the same driver was built in an earlier packaging pass.
A separate intermediate build kept the previous `strings/polyhash.rs`
to check the contribution of the hash changes. Both suites were also
rebuilt with the supplied three-way scripts. Each application KLIB matched
its original byte for byte. The algorithm code sections matched. Compose
code sections had the same lengths and only instruction offsets differed.

The iPhone 15 Pro ran iOS 27.2.1 (24B156). It was unplugged, connected to
the Mac over Wi-Fi, development signed and running in the foreground without
a debugger. The host was an M4 Max running macOS 26.6.2 with Xcode 27.2,
Kotlin/Native 2.5.255-SNAPSHOT, rustc 1.93.1 and LLVM 21.1.8. The Compose
frontend used Kotlin 2.5.0, Compose 1.13.0 and coroutines 1.11.0.

Each launch installs the selected build over the test-only application
and starts a fresh process. Installation does not reset caches. The units
of comparison are same-seed launch triples. Use the median of
`100 * (candidate / baseline - 1)` within seeds. Columns of absolute times
are per-runtime medians, so their ratios can differ from the paired results.
The 95% intervals are exact percentile intervals for the bootstrap median
of the observed pairs. The small samples, multiple comparisons and single
device limit inference. The intervals do not include systematic effects
of temperature, session order, executable layout or measurement overhead.

- **Algorithms.** Each of the two batches used 12 seeds and all six launch
  orders twice. Rotate the first case by seed, run two warmups, then time
  21 calls per task in a process with automatic GC. Compare each process
  mean. Check all seven aggregate digests against the C++17 oracle from
  the [original paper archive](../../../../../output/pdf/Kotlin-Native-Rust-evidence.zip).
  Both batches together cover 504 digests and 10,584 timed calls.
  A digest collision is possible.
- **Compose.** At each rate use all six launch orders once. Start with
  60 warmup callbacks, then 240 updates each for scrolling, incremental
  search and synchronization with a worker, followed by 13 observations
  for pending draws. Validate every state digest. Report the 99th
  percentile of intervals between callback starts. Screen presentation
  and input latency are unobserved. See [the harness](README.md) for
  GC attribution, model work and sampling boundaries.
- **Sustained Compose.** Use a three-seed Latin square so each runtime
  occupies each launch position once. Run one 720-action warmup followed
  by five identical-length sequences without recreating the model or
  worker. Sample every 60 updates, including both endpoints. Exclude
  startup, warmup and teardown. No per-frame log or GC polling runs in
  the measured loop. Compare work over a fixed 3,600 updates per process.
  This changes the measurement load compared with the short Compose runs.

The first two sustained launches (prior Rust and C++ for seed 2026) came
before the algorithm studies. The third launch and the remaining energy
triples came afterwards, followed by the two short Compose batches. The
first energy comparison is therefore vulnerable to time drift. All
launches within a phase retain their recorded order. The archive excludes
exploratory pilots and contains no signed apps or device identifiers.

### Reading energy measurements

The test reads `UIDevice.batteryLevel` and `batteryState`, display
brightness, thermal state and Low Power Mode. Replay requires the phone
to report unplugged at every sample. Battery levels are coarse estimates
for the whole device and may remain at the upper limit while it discharges.
A change of zero percentage points does not mean zero energy consumption.

Separately, `TASK_POWER_INFO_V2.task_energy` measures accumulated task
energy. The analysis treats it as CPU energy attributed to the process
in nanojoules, following [Apple's XNU mapping](https://github.com/apple-oss-distributions/xnu/blob/xnu-12377.121.6/osfmk/kern/task.c#L6337-L6354)
and [Recount documentation](https://github.com/apple-oss-distributions/xnu/blob/xnu-12377.121.6/doc/observability/recount.md#L98-L99).
The exact shipping kernel and calibration were not independently verified.
Use the endpoint difference divided by one million for mJ. The value
excludes screen, GPU and other processes and cannot predict battery life.
The raw samples retain the OS counter. Unavailable or decreasing counters
fail replay. Process CPU is the sum of user and system time from
`getrusage` over the same interval. Footprint is sampled physical memory.


## Replay

From the repository root, with Python 3.10 or later and no phone attached,
run the following to verify the recorded data and recompute the comparisons.

```sh
set -eu
src=kotlin-native/runtime/tests/rust/ios
data=$(mktemp -d)
python3 -m zipfile -e "$src/energy.zip" "$data"
(cd "$data" && shasum -a 256 -c SHA256SUMS)
python3 -B "$src/evaluate.py" "$data" prototype algorithms energy regular high > "$data/summary.json"
python3 -B "$data/host/verify.py" "$data/host/report" > "$data/check.csv"
cmp "$data/host/summary.csv" "$data/check.csv"
(cd "$data/words" && python3 -B verify.py)
```

The JSON contains one record per process and per-metric summaries with
paired absolute and relative changes, resampling bounds and strict win
counts. `prior` is the Rust baseline. `rust` denotes the candidate in that
batch. The intermediate `prototype` directory uses the old polynomial
hash routine. Checksums in `expected.csv` can be regenerated with the
oracle in the earlier archive. `build-hashes.txt` records the tested
bitcode, application libraries and unsigned frameworks. Whole binaries
can differ across builds due to UUIDs and paths. The host directory holds
a separate raw CSV study, build instructions and replay script. The
`words` directory provides a standalone Kotlin diagnostic, its raw times,
a verifier and instructions to repeat it.

## Repeat on a physical iPhone

Use the [iPhone setup](README.md) with two separate Kotlin/Native
distributions. Build one at `35deef79c1e` and one from this revision,
each with both host and iOS Rust runtime targets. In each checkout use

```sh
./gradlew -Pkotlin.native.enabled=true -Pkotlin.native.rustRuntimeTargets=host,ios_arm64 \
    :kotlin-native:distCompiler :kotlin-native:distRuntime :kotlin-native:ios_arm64CrossDistRuntime -q
```

Back in this checkout, set `PRIOR_KONANC` to the previous distribution's
absolute `bin/konanc` path. Leave `KONANC` unset. Each build command below
checks that the framework headers are identical. Use the same explicit
development profile for both applications. Use a disposable identifier
absent from the phone. Set `PROFILE` and `DEVICE` as in the original harness.

```sh
set -eu
src=kotlin-native/runtime/tests/rust/ios
out=$(mktemp -d)
unset KONANC
export PRIOR_KONANC
test -x "$PRIOR_KONANC"
bash "$src/algorithms/build.sh" "$out/alg"
bash "$src/build-compose.sh" "$out/app"
cp "$src/package.py" "$src/algorithms/main.m" "$out/alg/"
python3 -B "$out/alg/package.py" "$out/alg" "$PROFILE" --prior
python3 -B "$src/package.py" "$out/app" "$PROFILE" --prior
bundle=$(plutil -extract CFBundleIdentifier raw "$out/app/cpp/RuntimeBench.app/Info.plist")
```

Enable wireless development on a trusted network, unplug the phone and
confirm that devicectl can still reach it. Keep the phone unlocked and
leave it untouched during each run. Keep display brightness fixed.
The following commands run the final comparison in contiguous batches.
For a repeat of the intermediate comparison, build a separate distribution
from this revision with `kotlin-native/runtime/src/rust/strings/polyhash.rs`
from `35deef79c1e` and use that distribution for a second algorithm batch
in a separate output directory. Keep the reference KLIB and options fixed.

```sh
dest="$out/traces"
python3 -B "$src/campaign.py" "$out/alg" "$DEVICE" "$dest" algorithms
# Only continue with --installed for the temporary app just installed.
for phase in energy regular high; do
    python3 -B "$src/campaign.py" "$out/app" "$DEVICE" "$dest" "$phase" --installed
done
unzip -p "$src/energy.zip" expected.csv > "$dest/expected.csv"
python3 -B "$src/evaluate.py" "$dest" algorithms energy regular high > "$out/summary.json"
```

To resume after an interruption, inspect the partial capture, then add
`--installed --resume` to the same phase to skip existing files. New
captures require the same signed framework, driver and cycle count as in
`capture.json`. The archive contains completed traces for offline replay.
It omits signing metadata and does not support resuming those runs.

After verifying the bundle ID belongs only to the temporary test, remove
it with `xcrun devicectl device uninstall app --device "$DEVICE" "$bundle"`.


## Validation

- The optimized Rust suite passed 178 tests on macOS arm64. The same
  suite passed under LLVM 21 AddressSanitizer, followed by three focused
  runs of 122 tests. The sanitizer bundled with rustc stalled before
  discovery. Sanitizer coverage here applies to the host Rust unit tests.
- Under Rosetta, 179 optimized x86-64 tests passed in each of three
  runs using the default, exposed and hidden AVX feature settings.
- Native test executables passed 1,373 tests. The Kotlin integration
  script `bash kotlin-native/runtime/tests/rust/check.sh` returned 40
  successful runs, including runtime assertions and GC policy variants.
- `words/Check.kt` in the archive checks lengths 0 to 256 at randomized
  offsets in 1,024 seeded inputs, including individual UTF-16 surrogates.
  It compares hash and character search with scalar loops, checks equal
  and unequal keys and repeats the cached hash read. Run it with
  `kotlin-native/dist/bin/konanc "$data/words/Check.kt" -opt -Xbinary=gc=cms -Xbinary=latin1Strings=true -Xbinary=rustRuntime=true -o "$data/check"`
  and then `"$data/check.kexe"`. All four combinations of true and false
  for the two Boolean options returned `1034767040`.
- Replay tests rejected missing rows, incorrect digests, invalid power
  states and regressing counters. Resume checks rejected a changed
  framework, changed cycle count and missing capture manifest.

These checks do not establish production readiness or safety under all
concurrent schedules. This experiment covers a single iPhone and one
Apple silicon Mac.
