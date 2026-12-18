# Automatic GC and allocation throughput on macOS

See the [measured results](ALLOCATION_RESULTS.md) for the comparison with the
previous Rust runtime and C++, including instructions for offline verification.

Use two Kotlin/Native distributions built with the same compiler, standard library
and host target. Each must include the Rust runtime. Point `PRIOR_KONANC` at the
earlier distribution's `bin/konanc`. The current compiler defaults to this
checkout's `kotlin-native/dist/bin/konanc` and can be overridden with `KONANC`.

From the repository root, run the following with Python 3.9 or later.

```sh
driver=kotlin-native/runtime/tests/rust/bench/allocation.py
out=$(mktemp -d)
python3 -B "$driver" "$out" --prior-konanc "$PRIOR_KONANC" --build-only
python3 -B "$driver" "$out" --reuse
python3 -B "$driver" "$out" --replay
```

The first command using the driver compiles one workload library and links
three optimized executables with concurrent mark-and-sweep. The current
compiler links C++ and current Rust. The reference compiler links prior Rust.
Wait for other work to finish before starting measurement. Omitting
`--build-only` compiles and measures in one invocation.

Each case uses a fresh process. For each of 12 seeds, the driver rotates the
cases and runs all three variants consecutively on the same input. Every
case sees all six launch orders twice, for 252 processes overall. Use
`--seeds 1` for a smoke run and specify the same value during replay.
Only complete multiples of six balance the launch orders. To vary the input
set, pass `--first-seed` (default 2026). Use `--extra-sizes` to cover the
two remaining power-of-two payloads. Supply the same options on replay.

## Work per update

The measured update counts for bytes32, bytes96, bytes128 and bytes512 are
16,777,216, 10,485,760, 8,388,608 and 3,145,728 respectively. The cells
case runs 16,777,216 updates, mixed runs 4,194,304 and bins runs 2,097,152.

- **bytes32, bytes96, bytes128 and bytes512** allocate one byte array with the
  indicated payload length, store two bytes and later read the ends and check
  an untouched byte. The two shorter sizes exercise exact sizes in Rust.
  With the header and GC word the larger two use rounded slots.
- With `--extra-sizes`, **bytes256** runs 5,242,880 updates and **bytes1024**
  runs 1,572,864 updates. Both perform the same checks as the other arrays.
- **cells** allocates an immutable cell. Alternating turns retain and release
  a link to the previous version, limiting history to one previous turn.
- **mixed** creates a record containing a substring and a buffer. Payloads
  vary between 11 and 1,023 bytes. Consumption hashes the label and inspects
  the buffer.
- **bins** uses the upper four bits of each pseudorandom key to choose a
  payload of 136, 168, 200, 232, 296, 360, 424, 488, 616, 744, 872, 1,000,
  1,256, 1,512, 1,768 or 2,024 bytes. Adding 24 bytes of array header and
  GC metadata exactly fills one of the earlier Rust allocator's rounded
  slots. This checks how a policy tuned for power-of-two payloads handles
  sizes that favored the previous policy.

Every update replaces a reference in a ring of 4,096 slots. The test reads
each item once, including a final pass over the last turn. The runtime schedules
collections automatically. The driver requires at least one completed GC per
measured case and matching warmup and measured digests across each trio.

## Interpreting the files

`allocation.csv` preserves launch order, counts, checksums, GC epoch changes
and times in nanoseconds, plus peak resident bytes. Replay reads this CSV
and prints the same JSON summary as the original `allocation.json`.
Replay works without a compiler.
Capture refuses to overwrite an existing result.

Throughput counts **millions of updates per second**. One mixed update
creates several objects. The measured wall interval includes allocation,
stores, reads, digest calculation and GC during the loop. Process wall and CPU
time also include startup, a separate warmup of one sixteenth the measured
count, reporting and shutdown. Process CPU is the child's user plus system
time across all threads from `wait4`. It can exceed process wall time. Peak
resident memory in MiB uses the same child's `ru_maxrss` in macOS byte units.

The JSON shows the median for each runtime and the median of within-seed
percentage changes for current Rust against each reference. Higher throughput
and lower times indicate improvement. GC epochs indicate completed collections
between observations, including any started before the first observation.
