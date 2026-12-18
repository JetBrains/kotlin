# Fast host feedback for the iPhone feed

The [allocation suite](ALLOCATION.md) compares throughput, process CPU,
peak memory and automatic GC across three runtime builds. See the
[results and replay instructions](ALLOCATION_RESULTS.md) for measurements
using seven workloads and two additional array sizes.

The [worker and string benchmarks](APPLICATIONS.md) compare the current
Rust build with its predecessor and C++ on iPhone and Mac. They include
the catalog and tile workloads, the search cutoff experiment and a replay
of both measurement rounds.

See the [iPhone and Mac results](RESULTS.md) for the comparison with C++,
the original Rust build and the revised Rust build. The report includes
offline replay instructions and the memory outliers found under stress.

Use the [Rust runtime build](../../../src/rust/README.md) to create a macOS
distribution with both runtimes. From the repository root, use Python 3.9+
to compile both optimized CMS executables and alternate fresh processes.

```sh
bench=kotlin-native/runtime/tests/rust/bench/run.py
out=$(mktemp -d)
python3 "$bench" "$out/base"
python3 "$bench" "$out/base" --reuse --rounds 12
```

After rebuilding the distribution, compare against the original executable.
Use `--konanc /path/to/konanc` to select another distribution. Keep the
benchmark and [feed](../ios/Feed.kt) sources identical for all variants.

```sh
python3 "$bench" "$out/new" --reference "$out/base/rust.kexe" --csv "$out/feedback.csv"
```

Six rounds cover all launch orders with three variants. Each round uses the
same seed across variants, starting at 2026. The driver checks sample counts
and checksums, then reports medians of per-process statistics in microseconds.
Quantiles use nearest rank. P99 equals the maximum for fewer than 100 samples.
Pass `--csv` with a new file name to keep each process's results, including
launch position, seed, checksum and timings in nanoseconds. Compare like
seeds and inspect individual peaks alongside the printed medians.
The `prior` rows use the executable passed to `--reference`.

- `feed_pair` times filtering and sorting at the two-character prefix of
  each query in the phone model. `feed_other` covers other nonempty changes.
  Replay the full search scene twice to warm up and eight times to measure.
- Each scan searches 3,072 strings for one needle. `latin_pair` and
  `wide_pair` cover two UTF-16 code units, including a surrogate pair in
  the latter. `wide_varied` mixes needle lengths and misses. `dense` stresses
  repetitive prefixes. Verify against a scalar search before warming up
  once per needle and recording ten passes.
- `burst` replaces 2,048 objects with variable-length byte arrays per update,
  retaining eight generations. Validate evictions outside the timed section.
  Record 256 updates after 32 warmups. Epochs count completed automatic
  collections between the two snapshot reads. No collection is forced.

Use these loops to investigate runtime changes quickly. They omit Compose,
display pacing and the device scheduler. Validate findings with the
[physical iPhone benchmark](../ios/README.md).

## Sustained allocation on macOS

Use `--stress` to build separate `stress-cpp.kexe` and `stress-rust.kexe`
executables. Pass the earlier **stress** executable to `--reference`.
Change payload size with `--item-bytes` (128, 512 by default, or 8192) and
long-lived array payload with `--retained-mib` (1, 6, or 16 by default)
without recompiling. The smaller rings exercise GC scheduling with a
smaller live set. Actual heap targets also include object overhead.

```sh
python3 "$bench" "$out/base" --stress --konanc /path/to/old/bin/konanc
python3 "$bench" "$out/new" --stress --reference "$out/base/stress-rust.kexe"
python3 "$bench" "$out/new" --stress --reference "$out/base/stress-rust.kexe" --reuse --item-bytes 128
for mib in 1 6 16; do
    python3 "$bench" "$out/new" --stress --reference "$out/base/stress-rust.kexe" --reuse --retained-mib "$mib"
done
```

Each process fills the retained ring, warms up with 64 MiB of
allocations and measures another 512 MiB in 256 KiB batches. Every sixteenth
array enters the retained ring. The rest pass through a small scratch ring.
The checksum covers the first and last byte of evicted and remaining arrays.
Collections occur automatically.

Read `p999` as the 99.9th percentile of batch time and MiB/s as payload
allocated per second. Peak RSS is the high-water mark of the entire macOS
child process, including startup and warmup, from `wait4`. Measure app
memory separately on the phone.

## Application workloads on macOS

Use the same [Applications.kt](Applications.kt) for both builds. A single
pair of `app-cpp.kexe` and `app-rust.kexe` binaries runs either scenario.
Each process runs only one so its peak RSS belongs to that workload.

```sh
bench=kotlin-native/runtime/tests/rust/bench/run.py
out=$(mktemp -d)
python3 "$bench" "$out/base" --konanc /path/to/old/bin/konanc --app tiles --rounds 2
prior="$out/base/app-rust.kexe"
python3 "$bench" "$out/new" --app tiles --reference "$prior" --rounds 12 --csv "$out/tiles.csv"
python3 "$bench" "$out/new" --app catalog --reference "$prior" --reuse --rounds 12 --csv "$out/catalog.csv"
```

Both scenarios generate input in memory before timing, warm up for 32 pages
and measure 256 pages without file or network access. The driver validates
per-seed checksums and page counts. Read `p50` through `max` as latency per
page in microseconds and `active ms` as the sum of those latencies in
milliseconds. The CSV stores all timings in nanoseconds. Epochs include
automatic collections completed during idle intervals. RSS covers the full
process, including fixture construction.

- `tiles` sends each 344 KiB packet to one background Kotlin worker. It
  unpacks 32 separate 2–32 KiB byte arrays and hands them back to the
  caller, which replaces one page of a 32-page cache (10.75 MiB). Each
  sample includes the round trip, copying and cache replacement. The
  caller requests 8 ms of idle time before each eight-page burst outside
  the timed samples. The checksum covers sizes and three sampled bytes
  per evicted and retained tile. This models in-memory unpacking and
  lifetime across worker handoffs. It omits image codecs and GPU uploads.
- `catalog` processes 512 incoming records per page drawn from 4,096
  shuffled guides. It decodes UTF-8 identifiers and uses a fresh hash set
  to discard 128 duplicates. For the other 384 it decodes paths and titles,
  then looks up saved paths and featured titles. The corpus mixes ASCII,
  accented Latin, Arabic, East Asian text and emoji. The checksum combines
  identifier hashes and both lookup results. This measures decoding and
  hash-table work together.

## Worker futures on macOS

The [worker future results](FUTURES.md) compare C++, prior Rust and the
Rust future implementation. The report includes raw timings, a checksum
verifier and the tile workload as a larger integration case.

Use [Futures.kt](Futures.kt) to measure worker synchronization with a
single integer XOR as the job. All four scenarios share the same
`futures-cpp.kexe` and `futures-rust.kexe` binaries. Each fresh process
warms up with 512 payloads and measures another 4,096. It checks every
result by submission slot and hashes the measured results in that order.
The same seed yields the same checksum across all four scenarios.

```sh
bench=kotlin-native/runtime/tests/rust/bench/run.py
out=$(mktemp -d)
python3 "$bench" "$out/base" --konanc /path/to/old/bin/konanc --futures roundtrip --rounds 2
prior="$out/base/futures-rust.kexe"
python3 "$bench" "$out/new" --futures roundtrip --reference "$prior" --rounds 12 --csv "$out/roundtrip.csv"
for case in ready poll wait; do
    python3 "$bench" "$out/new" --futures "$case" --reference "$prior" --reuse --rounds 12 --csv "$out/$case.csv"
done
```

- `roundtrip` times each submission to one worker through the blocking
  read of its result, for 4,096 samples.
- `ready` times consumption of 256 batches of 16 completed futures. A final
  untimed job on the same FIFO queue ensures completion. The timed section
  includes the state check performed by each `Future.result` call.
- `poll` uses the same batches as `ready` and adds four explicit reads of
  every future's state before consuming the results.
- `wait` times 1,024 batches of four submissions, one per worker. It calls
  `waitForMultipleFutures` on outstanding jobs and consumes completions
  until the batch is empty. Timing includes collection bookkeeping. The
  number of calls varies with scheduling and some calls can return immediately.

Latency percentiles describe **one sample** of the selected scenario.
Compare builds within a scenario. The `active ms` column sums timed intervals,
excluding worker creation, warmup, result validation and shutdown. An epoch
count of zero is expected in short runs. CSV timings and RSS follow the same
conventions as `--app`.

`--stress`, `--app`, `--futures`, `--handoff`, `--threads` and `--transfer`
report process CPU from
`wait4` (user plus system time across all threads). This includes startup,
warmup, validation and shutdown. It can exceed elapsed time when threads run
in parallel. The console uses milliseconds. New CSVs append `cpu_ns` after
`rss_mib`. Earlier results without this field remain comparable on
the other metrics.

## Worker handoffs on macOS

See the [dispatch and handoff results](HANDOFFS.md) for the three-runtime
comparison, raw recordings and replay instructions.

[Handoff.kt](Handoff.kt) separates local queue operations from cross-thread
delivery. Build the three cases together and run each in a fresh process.

```sh
bench=kotlin-native/runtime/tests/rust/bench/run.py
out=$(mktemp -d)
python3 "$bench" "$out/base" --konanc /path/to/old/bin/konanc --handoff split --rounds 2
prior="$out/base/handoff-rust.kexe"
python3 "$bench" "$out/new" --handoff split --reference "$prior" --rounds 12 --csv "$out/split.csv"
for name in inline burst; do
    python3 "$bench" "$out/new" --handoff "$name" --reference "$prior" --reuse --rounds 12 --csv "$out/$name.csv"
done
```

Each case warms up with 512 jobs and measures 4,096. It checks every result
in submission order outside the timed interval. The first two cases use the
same inputs, integer XOR and checksum as `--futures roundtrip`.

- `inline` submits to `Worker.current`, calls `processQueue()` and consumes
  the result on the same thread. A job may take only a few clock ticks.
  Use `active_ns / samples` for the mean per job alongside the percentiles.
- `split` sends one request at a time to a background worker. Both threads
  take monotonic timestamps. The main row covers submission through result
  consumption. `dispatch` ends at entry to the worker job. `return` starts
  just before the job returns. Both include runtime and OS scheduling costs.
  The CSV appends `dispatch_` and `return_` timings for each phase. Compute
  percentiles independently. They need not add up to the total percentile.
  Compare with the uninstrumented `--futures roundtrip` to check probe cost.
- `burst` measures 512 batches of eight thumbnail contrast scores on one
  worker. Each sample submits all eight jobs before consuming their results.
  The worker scans preloaded 32 × 32 RGB previews for horizontal luminance
  differences. Each score is checked against a direct calculation from setup.

## Thread state on macOS

See the [thread state results](THREADS.md) for measurements against prior
Rust and C++, first pauses with parked workers and offline replay.

[ThreadState.kt](ThreadState.kt) measures three frequently executed runtime
paths and one thread lifecycle. Build once per revision. The driver opts
into the runtime's internal worker termination wait for this benchmark.

```sh
bench=kotlin-native/runtime/tests/rust/bench/run.py
out=$(mktemp -d)
python3 "$bench" "$out/base" --konanc /path/to/old/bin/konanc --threads roots --rounds 2
prior="$out/base/threads-rust.kexe"
python3 "$bench" "$out/new" --threads roots --reference "$prior" --rounds 12 --csv "$out/roots.csv"
for name in frames alloc startup; do
    python3 "$bench" "$out/new" --threads "$name" --reference "$prior" --reuse --rounds 12 --csv "$out/$name.csv"
done
```

The first three modes warm up with 128 batches and measure 1,024 batches
of 2,048 operations. Each computes the same rolling hash in the same order.
The CSV follows `--handoff` conventions. Latency percentiles describe whole
batches. Use `active_ns / (samples * 2048)` for the mean per operation.

- `roots` reads and replaces a single hot `@ThreadLocal` object reference
  using 256 preallocated cells. This exercises repeated access to one slot.
- `frames` performs 128 descents to a depth of 16. Each call keeps a cell
  reference live across recursion and reads it on return. To check a new
  compiler, inspect `fold#internal` in `otool -tvV` output for the recursive
  call, reference slot and shadow stack updates. Frame helpers can be inlined.
- `alloc` creates small objects with one integer field and writes them into
  a 256-entry ring. It includes reference stores and naturally triggered GC.
- `startup` warms up with 32 workers and measures 256 workers, one at a time.
  Each sample starts a worker, runs one job that checks and sets a fresh
  thread-local slot, consumes its result and waits for termination. This
  includes scheduling, futures and teardown. Use `active_ns / samples` for
  the mean per lifecycle.

## Large buffer transfers on macOS

[Transfers.kt](Transfers.kt) compares allocation on the consumer thread
with allocation on a persistent worker. Each sample produces a 256 KiB
batch of four arrays. The default uses four 64 KiB buffers. The producer
writes a seeded byte every 4 KiB and at the end of each buffer. This
touches the backing memory without a full payload copy. The consumer
keeps the last 32 batches (8 MiB).

```sh
bench=kotlin-native/runtime/tests/rust/bench/run.py
out=$(mktemp -d)
python3 "$bench" "$out/base" --konanc /path/to/old/bin/konanc --transfer local --rounds 2
prior="$out/base/transfer-rust.kexe"
python3 "$bench" "$out/new" --transfer local --reference "$prior" --rounds 12 --csv "$out/local.csv"
for name in worker local-idle worker-idle local-mixed worker-mixed; do
    python3 "$bench" "$out/new" --transfer "$name" --reference "$prior" --reuse --rounds 12 --csv "$out/$name.csv"
done
```

- `local` allocates and replaces a batch on one thread.
- `worker` sends the first buffer ID to the worker and receives the batch
  by reference. Latency includes submission and waiting for the result.
  Only one request is outstanding at a time.
- `local-idle` and `worker-idle` repeat the same operations with a 1 ms
  park between bursts of 16 batches. The park is outside timed intervals.
- `local-mixed` and `worker-mixed` use uneven buffers without idle gaps.
  The sizes in bytes are 3,073, 17,409, 44,031 and 197,631. This exercises
  partially filled size classes and a dedicated allocation in one batch.

Each process warms up for 128 batches, then times 1,024 batches (256 MiB).
On eviction the consumer hashes the stamped bytes in order and checks
adjacent untouched bytes for zero. It also checks the final 32 batches
outside the timed interval. For a given seed and buffer layout all
modes produce the same checksum, including warmup. The CSV follows
`--threads` conventions.
Compare latency per batch alongside total active time, process CPU,
peak RSS and completed GC epochs. Epoch counts include collections that
finish during idle gaps. These timings measure sparse writes and retention.
A decoder that fills every byte would also spend time writing the payload.
See [transfer measurements and reproduction instructions](TRANSFERS.md).
