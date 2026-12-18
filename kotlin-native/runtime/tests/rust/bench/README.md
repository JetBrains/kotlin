# Fast host feedback for the iPhone feed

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
