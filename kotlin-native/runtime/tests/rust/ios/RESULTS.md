# Compose feed on an iPhone 15 Pro

Measured on 18 December 2026 with Kotlin/Native at `047a411dc3e`. See the
[benchmark instructions](README.md) for reproduction and counter definitions.

**The Rust runtime reduced GC pauses and peak footprint. Callback timing showed
no consistent improvement.** At 60 Hz the average cadence was essentially identical. The P99
callback gap increased in all eight ordinary pairs. The regression concentrated
in type-ahead search, where filtering and ranking run on the main thread.

## What ran

- Physical iPhone 15 Pro (`iPhone16,1`), iOS 27.2.1 (24B156), development signing,
  no debugger. Xcode 27.2 (27B52), iOS 27.2 SDK and arm64 device code.
- Compose Multiplatform 1.13.0, Skiko 0.156.1 and kotlinx.coroutines 1.11.0.
  A matched 2.5.0 Kotlin front end and Compose compiler plugin produced one
  application KLIB. Platform libraries came from the same release. Both links
  used the checkout's 2.5.255-SNAPSHOT compiler, `-opt`, `-Xbinary=gc=cms` and
  the checkout's runtime. Only `-Xbinary=rustRuntime=false` or `true` varied.
  The Rust build used rustc 1.93.1 with LLVM 21.1.8.
- The KLIB SHA-256 was
  `6c5dadc8fba1049a815f01c6e01d71f6fcad3505d17f3c015086f62a2f7daa7c`.
  Both frameworks exported identical Objective-C headers. Only the Rust variant
  contained Rust runtime symbols. The unsigned framework executable grew from
  29,570,336 to 30,228,576 bytes (+2.23%). Both apps used the same optimized
  Objective-C host.
- A real Compose lazy list displayed a local feed of 3,072 guides. Each process
  drove 60 warmup updates followed by 240 updates each for scrolling and favorites,
  five incremental searches, and scrolling during worker decoding and main-thread
  merging of 12 pages. The app requested 720 measured states in about 12 seconds
  at 60 Hz or 6 seconds at 120 Hz. The higher rate doubles the input pace.
  Compare runtimes within a column.

## Protocol

The batches ran in this order.

1. **120 Hz** used eight pairs with seeds 2026–2033. C++ launched first for the
   first pair and the order alternated thereafter. Every trial started a new
   process. Consecutive trials of the same runtime reused the installation.
2. **60 Hz** repeated the same order and seeds at the lower rate.
3. **60 Hz primed** used seeds 2026–2029. Each app completed an extra 720 updates
   before warmup. This retained caches, favorites and already merged content.
   First draw still refers to the start of the process.
4. **120 Hz control** repeated the original eight seeds, reversing each pair's
   order and installing the selected build before every launch. This checks
   sensitivity to launch conditions. It changes two factors together.

An earlier pilot sometimes composed zero-height rows while the item provider
was changing, causing the list to visit the whole dataset. We discarded that
pilot, ensured every item supplies a full-height row, added a composition counter
and reran both builds from the same corrected KLIB.

The 56 launches produced 40,320 measured updates. Model checksums matched
at every recorded step within each pair and across unprimed batches for the
same seed. Peak compositions per tick never exceeded 17. All thermal samples
in the measured windows were nominal and no run flagged Low Power Mode. Of
1,415 observed collections including warmup and priming, there were no
detected epoch gaps. One C++ collection in the control batch finished 0.875 ms
into search. Both pauses ended during browsing. The entire collection is
attributed to browsing by start time.

## Measurements

Each cell gives **C++ / Rust**. Values are medians across launches for that
runtime, except for rows marked total. Each eight-pair column covers 5,760
callback intervals per runtime, with 2,880 in the primed column. Long gaps
are at least 25 ms at 60 Hz and 12.5 ms at 120 Hz. P99 is computed within
each launch. Subtracting separate medians can give a different result from
the median of the seed-matched differences discussed below.

| Metric | 60 Hz | 60 Hz primed | 120 Hz | 120 Hz control |
|---|---:|---:|---:|---:|
| Callback rate, Hz | 59.99 / 59.99 | 59.99 / 59.99 | 119.73 / 119.48 | 119.89 / 119.81 |
| P99 callback gap, ms | 21.57 / 26.79 | 20.03 / 20.37 | 9.33 / 10.60 | 9.35 / 9.37 |
| Long callback gaps, total | 49 / 71 | 21 / 23 | 20 / 32 | 8 / 8 |
| Unobserved states, total | 75 / 79 | 24 / 27 | 0 / 0 | 0 / 0 |
| Model time, ms | 144.8 / 156.9 | 139.6 / 141.1 | 91.4 / 111.9 | 90.9 / 105.2 |
| Process CPU, ms | 3797 / 3895 | 3843 / 3913 | 2941 / 3033 | 2937 / 2964 |
| Peak footprint, MiB | 140.1 / 131.9 | 136.0 / 129.8 | 139.6 / 132.3 | 139.8 / 132.2 |
| Main to first observed draw, ms | 475.6 / 476.7 | 469.6 / 482.0 | 461.9 / 475.1 | 465.0 / 464.0 |

### Concurrent collection

| Metric | 60 Hz | 60 Hz primed | 120 Hz | 120 Hz control |
|---|---:|---:|---:|---:|
| Collections | 17.0 / 28.0 | 16.0 / 26.0 | 16.0 / 26.0 | 16.5 / 26.0 |
| First pauses, ms | 0.697 / 0.261 | 0.658 / 0.217 | 0.664 / 0.239 | 0.687 / 0.235 |
| Second pauses, ms | 1.407 / 0.037 | 0.868 / 0.034 | 1.250 / 0.038 | 1.313 / 0.034 |
| Total paused, ms | 2.091 / 0.299 | 1.494 / 0.251 | 1.907 / 0.277 | 2.008 / 0.268 |
| Longest pause, µs | 372.2 / 25.5 | 151.4 / 18.8 | 299.1 / 32.2 | 372.3 / 31.4 |
| Total request to resume, ms | 2.241 / 0.467 | 1.666 / 0.452 | 2.169 / 0.376 | 2.364 / 0.401 |
| Summed GC elapsed, ms | 176.5 / 210.2 | 168.7 / 180.0 | 164.7 / 187.4 | 162.8 / 179.8 |

The first pause covers root capture. The second can include finishing the
mark, processing weak references and preparing to sweep. The request-to-resume
duration includes suspension and stopped time. Elapsed GC time includes work
concurrent with rendering and excludes finalization. These durations overlap.
Summing them would count some work twice. Process CPU includes all threads.

### Search alone

| Metric | 60 Hz | 60 Hz primed | 120 Hz | 120 Hz control |
|---|---:|---:|---:|---:|
| Long callback gaps, total | 48 / 71 | 21 / 23 | 15 / 31 | 6 / 7 |
| Unobserved states, total | 55 / 79 | 24 / 27 | 0 / 0 | 0 / 0 |
| Model time, ms | 118.1 / 130.4 | 113.7 / 115.6 | 72.5 / 92.5 | 71.6 / 86.0 |
| Slowest model update, ms | 6.83 / 10.52 | 6.54 / 10.83 | 4.29 / 8.47 | 3.75 / 8.46 |
| Process CPU, ms | 1348 / 1374 | 1327 / 1351 | 892 / 972 | 883 / 909 |

Each search scene contains 240 callbacks per run. Model time includes reading
the latest draw state and the Kotlin update. It excludes the separate scroll
request and asynchronous drawing.

## Ordinary 60 Hz runs

In each pair Rust had a smaller sampled peak and less total stopped time.
The median within-pair differences were −7.44 MiB and −1.79 ms respectively.
The typical 12-second run already spent only about 2 ms stopped with C++.
For Rust, both phases improved and the second phase contributed most of the saving.

The callback P99 increased by a median of 4.81 ms within pairs (range +1.38 to
+6.38 ms). There were 49 long gaps with C++ and 71 with Rust, out of 5,760
intervals per runtime. The difference persisted in both launch orders.
Search accounted for 48 of the C++ gaps and all 71 Rust gaps. Median P99
within search itself was similar (27.18 and 27.29 ms). More callbacks reached
this slow range in the Rust runs, moving the whole-run P99.

Only 28 of Rust's 71 long gaps overlapped a GC request-to-resume interval.
The largest overlap was 0.185 ms or less, far short of the 25 ms threshold.
This argues against direct suspension time accounting for the difference.
It leaves concurrent CPU contention, allocation, scheduling, and other work
on the main thread as possibilities.

The median paired CPU difference was +129 ms, with Rust higher in five of
eight pairs. The effect was sensitive to order. The median difference was
−22 ms in the C++-first pairs and +202 ms in the Rust-first pairs. There was
no consistent change in time to first observed draw across launch orders.

## Priming and launch order

An extra full pass through the app narrowed the paired P99 difference to
+0.46 ms (range −0.53 to +0.70 ms). The four primed pairs still showed lower
peak footprint and shorter pauses with Rust. There were 21 long gaps with
C++ and 23 with Rust, all during search. The smaller sample and previously
merged model limit how much this says about a long session.

The original 120 Hz batch showed strong sensitivity to launch order. For
the four seeds with C++ first, C++ had 16 long gaps and Rust had 3. For the
four seeds with Rust first, C++ had 4 and Rust had 29. The first launch
in a pair usually reused an installation and the second followed an install.
Seeds, order and install history vary together.

Reversing the order for each seed and installing before every launch yielded
eight long gaps per runtime with almost identical P99s. All requested draw
states were observed in both 120 Hz batches. In the control, Rust still took
longer in the search model in all eight pairs (median paired increase 13.82 ms
across the 240 updates). Its process CPU was higher in six pairs (median
+34 ms across all three scenes). The smaller GC pauses and lower peak
footprint persisted across **all 28 pairs**. Rust collected more frequently
and accumulated more elapsed collection time in every pair.

There were also four C++ suspension handshakes longer than 1 ms in the two
120 Hz batches, with a maximum of 5.27 ms. These waits precede the stopped
interval and can be missed by looking only at pauses. The controller measures
neither which thread delayed suspension nor how long the main thread waited.

## Limits and next experiment

- These are paired observations from one phone and an offline Compose screen.
  The app exercises real layout, text, drawing, Kotlin workers and Objective-C
  calls, with programmatic scroll positions and queries. It omits network and
  storage variability, image decoding, touch delivery, a software keyboard and
  extended thermal load. The small samples include repeated seeds across batches.
- The display link measures callback delivery. A coalesced state or a sampling
  gap can leave a draw unobserved. Neither establishes that the GPU dropped a
  frame. Startup includes fixture construction after native main and uses
  system caches. The physical footprint can miss peaks between samples.
- The GC probe polls every fourth update. A collection still in flight after
  the drain could escape observation. The probe and the visual workload both
  contribute to process CPU. CPU time does not measure energy.
- Profile main-thread filtering and sorting alongside allocation and concurrent
  GC activity using the same seeds. Compare equal installation conditions at
  both rates and collect compositor hitch measurements before treating the
  callback results as a user-visible frame rate change.
