# Rust worker queues, string hashing and short searches

On 18 December 2026 we tested three optimized concurrent-GC builds with
identical application inputs. **Prior Rust** means `2de82c3a6a5c`. **Rust**
means the implementation accompanying this report. **C++** is the default
runtime. The compiler, application, boxing semantics and GC policy stayed
the same. The comparison measures the combined runtime changes.

## Compose feed on an iPhone 15 Pro

Median search model time fell **11.0% at 120 Hz** and **12.3% at 60 Hz**
relative to prior Rust. Every seed improved at both requested rates.
Most of the savings came on characters three through six. The slowest
individual update still took about 4.3 ms at 120 Hz and 7.1 ms at 60 Hz.

The clearest benefit is faster filtering. Full-run P99 callback gaps were
similar at 120 Hz and 0.57 ms lower at 60 Hz than prior Rust. CPU moved
in opposite directions at the two rates. With six launches per variant
on one device, the data support no broad claim about frame delivery or
battery life.

| Requested rate | Metric | C++ | Prior Rust | Rust |
| ---: | --- | ---: | ---: | ---: |
| 120 Hz | Search model total, ms | 74.511 | 74.345 | 66.149 |
| 120 Hz | Third through sixth characters, ms | 40.084 | 42.818 | 35.176 |
| 120 Hz | Slowest search update, ms | 7.148 | 4.050 | 4.292 |
| 120 Hz | Full-run P99 callback gap, ms | 9.268 | 9.292 | 9.284 |
| 120 Hz | Long gaps per 4,320 callbacks | 8 | 6 | 2 |
| 120 Hz | Unobserved updates per 4,320 callbacks | 0 | 0 | 0 |
| 120 Hz | Process CPU, ms | 2,955 | 2,990 | 2,954 |
| 120 Hz | Peak footprint, MiB | 139.54 | 132.26 | 132.26 |
| 120 Hz | Collections | 16 | 26 | 26 |
| 120 Hz | Stopped time, ms | 2.054 | 0.264 | 0.306 |
| 120 Hz | Request through resume, ms | 2.247 | 0.369 | 0.484 |
| 60 Hz | Search model total, ms | 118.570 | 122.056 | 107.085 |
| 60 Hz | Third through sixth characters, ms | 63.857 | 67.082 | 53.153 |
| 60 Hz | Slowest search update, ms | 6.914 | 7.157 | 7.123 |
| 60 Hz | Full-run P99 callback gap, ms | 21.215 | 21.035 | 20.470 |
| 60 Hz | Long gaps per 4,320 callbacks | 36 | 37 | 33 |
| 60 Hz | Unobserved updates per 4,320 callbacks | 42 | 43 | 38 |
| 60 Hz | Process CPU, ms | 3,815 | 3,833 | 3,843 |
| 60 Hz | Peak footprint, MiB | 139.03 | 132.42 | 132.07 |
| 60 Hz | Collections | 17 | 28 | 28 |
| 60 Hz | Stopped time, ms | 2.281 | 0.302 | 0.298 |
| 60 Hz | Request through resume, ms | 2.460 | 0.412 | 0.397 |

The search model total covers 240 display callbacks, including filtering,
ranking and publishing the result. The prefix row isolates the 17 changes
where the third through sixth characters actually extend a query. It excludes
repeated full words and clearing the search field. Each launch also includes
240 browsing updates and 240 sync updates. The callback gap is measured
between consecutive callback starts. A long gap spans at least 1.5 nominal
periods. An unobserved update is a submitted state the driver never saw
drawn during observation or the drain. These counters cannot identify GPU
presentation times.

Each cell is the median of six per-launch measurements except long gaps
and unobserved updates, which sum over 4,320 measured callbacks per runtime and requested rate.
The pause row sums the stopped intervals for each observed collection
starting in the measured window. The request-through-resume row
also includes waiting for suspension. Peak memory is sampled process footprint.

## Mac application benchmarks

| Mac workload | Metric | C++ | Prior Rust | Rust |
| --- | --- | ---: | ---: | ---: |
| Feed, two characters | P50, µs | 180.90 | 136.38 | 136.04 |
| Feed, other nonempty changes | P50, µs | 134.54 | 121.15 | 91.50 |
| Feed, other nonempty changes | P99, µs | 465.50 | 389.19 | 392.56 |
| Mixed UTF-16 scans | P50, µs | 69.86 | 37.17 | 28.15 |
| Mixed UTF-16 scans | P99, µs | 80.19 | 53.29 | 61.21 |
| Catalog sync | Active time, ms | 54.82 | 19.20 | 18.96 |
| Catalog sync | P99 per page, µs | 261.25 | 87.75 | 87.40 |
| Tile cache | Active time, ms | 21.76 | 27.27 | 27.98 |
| Tile cache | P50 per page, µs | 71.42 | 94.75 | 100.98 |
| Tile cache | P99 per page, µs | 452.25 | 281.17 | 269.19 |
| Tile cache | Peak RSS, MiB | 33.23 | 54.18 | 54.45 |

Each launch runs one of the [application scenarios](README.md#application-workloads-on-macos)
or the existing [feed and scan tests](README.md#fast-host-feedback-for-the-iphone-feed).
The catalog and tile workloads each time 256 page updates after 32 warmups.
Catalog sync includes decoding and hash-table operations. Tile timing
includes worker submission, unpacking, waiting for the result, cache
replacement and sampling the evicted data. It excludes the 8 ms idle
interval before each burst. RSS is the process high-water mark including
setup. It cannot be compared directly with iPhone footprint.

Median time for feed changes other than two-character queries fell on
all 18 seeds. The mixed UTF-16 scan also improved at the median, but
its P99 rose. With only 70 samples per launch, its nearest-rank P99 is
the maximum. The isolated two-unit UTF-16 scan went from 19.69 to 20.15 µs
at the median. Catalog time was close to prior Rust. Most of the catalog
advantage over C++ was present before this change.

Tile results were mixed. The new build used less active time than prior
Rust in 26 of 54 pairs. P99 was lower in 32 of 54. Against C++, median
peak RSS was 21.22 MiB higher and median page latency was 29.56 µs higher,
even with a lower P99. Profile the costs of allocating, copying and freeing
buffers across threads separately before changing the allocator.

The runtime still calls C++ for dispatching Kotlin jobs, managing futures
and starting native workers. The Rust worker code now owns the ready queue,
timer waits, wakeups and deferral of graceful shutdown. The Rust string
hash no longer calls C++ through `Kotlin_Rust_polyHash`. The shared support
module still compiles the older implementation for compatibility tests.

## Why eight code units

The first ARM64 implementation compared both ends of patterns up to 16
UTF-16 code units in parallel. Each plausible position still needed scalar
verification of the interior. An adversarial probe searched repetitive text
with the only mismatching unit near the end. On a near miss, many lanes
passed both endpoint comparisons. The final implementation limits this path
to eight units and keeps the general algorithm for longer patterns.

| Pattern length | Prior Rust | Pilot, cutoff 16 | Rust, cutoff 8 |
| ---: | ---: | ---: | ---: |
| 3 | 405.69 | 101.19 | 97.56 |
| 5 | 366.20 | 166.10 | 163.67 |
| 8 | 325.89 | 269.96 | 265.72 |
| 12 | 318.99 | 407.49 | 315.56 |
| 16 | 309.29 | 559.82 | 306.90 |
| 17 | 304.83 | 301.80 | 303.50 |

The probe reports nanoseconds per search. It scans 512 strings 12 times
per sample, takes the median of nine samples, then the median of six
launches covering all execution orders. Each query ends in `ba` after a
run of `a`. The control at 17 units uses the general algorithm in every
build. This stress input is separate from the application results.

## Reproduce

The [evidence archive](application-results.zip) includes the raw phone traces,
per-process host measurements, the false-match probe, the original three-way
phone driver and an offline verifier. Its SHA-256 is
`5af97803fab1344a005a3a7378f52ab6c264132eb1230d95a75c07ea8b5fc0fc`.
The archive excludes signed apps, provisioning profiles and device identifiers.

```sh
bench=kotlin-native/runtime/tests/rust/bench
out=$(mktemp -d)
python3 -m zipfile -e "$bench/application-results.zip" "$out"
python3 -B "$out/applications/replay.py"
```

Use Python 3.10 or later. Replay checks completeness, trace ordering,
cross-runtime checksums, prefix counts, thermal and power flags and GC
sequence numbers. It validates 36 phone launches and 270 Mac launches
**per build comparison**, plus 18 launches of the false-match probe.
The pilot and final measurements use separate baseline launches.
The tables above use the final group. Replay also prints the median
of paired differences, new Rust minus prior Rust, and the number of lower
values. A difference of medians can differ from a paired median.

The host was an M4 Max running macOS 26.6.2. The phone ran iOS 27.2.1.
We used Rust 1.93.1, Xcode 27.2 and Compose 1.13.0. All application links
used `-opt -Xbinary=gc=cms` and selected the runtime at link time. Build
both [distributions](../../../src/rust/README.md) with the same toolchain.
For the pilot, change only the ARM64 cutoff in `View::find_string` from
8 to 16. Keep that build separate.

### Repeat on macOS

Use the current benchmark sources with both distributions. Set `OLD` and
`NEW` to the two absolute paths to `bin/konanc`. Run from the repository root
with the variables from the extraction step. The first four commands build
and validate the binaries. The tables use only the CSV runs. Each timed process gets one seed. Every block
of six rounds covers all orderings.

```sh
python3 "$bench/run.py" "$out/prior" --konanc "$OLD" --rounds 2
python3 "$bench/run.py" "$out/prior" --konanc "$OLD" --app catalog --rounds 2
python3 "$bench/run.py" "$out/current" --konanc "$NEW" --rounds 2
python3 "$bench/run.py" "$out/current" --konanc "$NEW" --app catalog --rounds 2
python3 "$bench/run.py" "$out/current" --reuse --rounds 18 \
  --reference "$out/prior/rust.kexe" --csv "$out/feedback.csv"
python3 "$bench/run.py" "$out/current" --reuse --rounds 18 --app catalog \
  --reference "$out/prior/app-rust.kexe" --csv "$out/catalog.csv"
python3 "$bench/run.py" "$out/current" --reuse --rounds 54 --app tiles \
  --reference "$out/prior/app-rust.kexe" --csv "$out/tiles.csv"
"$NEW" -opt -Xbinary=gc=cms -Xbinary=rustRuntime=true \
  "$out/applications/FalsePositive.kt" -o "$out/check"
"$out/check.kexe" 12
```

The pilot ran the first 18 tile seeds three times. Two repetitions
overlapped builds on the Mac and ran much faster than the first.
The final measurements used 54 distinct seeds with local builds finished.
The phone runner remained active. Absolute host timings can vary substantially
with system activity and power management.

### Repeat on iOS

Follow the [device setup](../ios/README.md#repeat-the-experiment-on-a-phone).
All phone builds used the same application KLIB and resolved
libraries. The benchmark KLIB had SHA-256
`6c5dadc8fba1049a815f01c6e01d71f6fcad3505d17f3c015086f62a2f7daa7c`.
The corresponding framework and runtime bitcode hashes are in
`applications/builds.txt` in the archive. To use one application KLIB,
run the following in Bash with both compilers configured as above.

```bash
set -e
src=kotlin-native/runtime/tests/rust/ios
phone=$(mktemp -d)
KONANC="$OLD" bash "$src/build-compose.sh" "$phone/prior"
mkdir -p "$phone/capped/rust" "$phone/prior/high" "$phone/report"
cp -R "$phone/prior/cpp" "$phone/capped/"
cp "$out/applications/runs/main120/"*-cpp.trace "$phone/prior/high/"
libs=()
for list in "$phone"/prior/resolver.*/{deps,platform}.txt; do
    while IFS= read -r lib; do libs+=(-library "$lib"); done < "$list"
done
"$NEW" -target ios_arm64 -opt -produce framework -Xinclude="$phone/prior/Mobile.klib" \
    -Xbinary=gc=cms -Xbinary=rustRuntime=true -Xbinary=bundleId=org.jetbrains.bench.mobile \
    "${libs[@]}" -o "$phone/capped/rust/Mobile"
cmp "$phone"/{prior,capped}/rust/Mobile.framework/Headers/Mobile.h
```

Set `PROFILE` and `DEVICE` as in the device setup. Use a dedicated test
profile. The archived driver reinstalls the app under the specified ID
for every launch, so check that the ID is unused before starting. The
following preflight checks the actual packaged bundle IDs. Keep the
phone unlocked. Remove the temporary test app after the run.

```bash
for build in prior capped; do python3 "$src/package.py" "$phone/$build" "$PROFILE"; done
id=$(/usr/libexec/PlistBuddy -c 'Print CFBundleIdentifier' "$phone/prior/cpp/RuntimeBench.app/Info.plist")
for plist in "$phone"/{prior,capped}/rust/RuntimeBench.app/Info.plist; do
    test "$id" = "$(/usr/libexec/PlistBuddy -c 'Print CFBundleIdentifier' "$plist")"
done
xcrun devicectl device info apps --device "$DEVICE" --filter "bundleIdentifier == '$id'" \
  --json-output "$phone/apps.json"
python3 -c 'import json,sys; sys.exit(bool(json.load(open(sys.argv[1]))["result"]["apps"]))' "$phone/apps.json"
for group in main120 main60; do
    PYTHONPATH="$src" python3 -B "$out/applications/trials.py" "$phone/report" "$DEVICE" "$id" "$group" 0
done
```

Seeds 2026–2031 each exercised all three runtimes in a fresh process with
60 warmup updates. The six launch orders each occurred once per requested
rate, reversed within each seed at 60 Hz. The driver checked every checksum
against the original C++ workload. The recipe uses this study's matching
C++ traces as references. It captures model and display-link counters
without an attached profiler.
