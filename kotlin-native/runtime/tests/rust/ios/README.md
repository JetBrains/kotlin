# Compose feed on a physical iPhone

See the [three-way iPhone and energy study](ENERGY.md) for updated measurements
of text processing, allocation pressure, CMS pacing and sustained Compose use.
The [original iPhone 15 Pro measurements](RESULTS.md) compare both runtimes.
The [follow-up profiling study](PROFILING.md) isolates collector waits and
short-pattern search using additional experiments on the same phone.
The [type-ahead study](../bench/RESULTS.md) compares the revised scheduler
and string search against both baselines and includes host stress tests.

Compare optimized builds using the same Kotlin application KLIB and default concurrent GC.
Only the runtime selector changes at the final Kotlin/Native link. The Objective-C driver is
compiled once per packaging invocation. The driver installs one version at a time under a
dedicated development identifier and starts a fresh process for every trial.

## Reproduce the recorded results offline

From the repository root, run the following with Python 3.9 or later. This checks
the 56 [recorded traces](iphone-15-pro.zip) and all three tables in [RESULTS.md](RESULTS.md).
The replay uses only the standard library and runs without a device or Xcode.

```sh
src=kotlin-native/runtime/tests/rust/ios
python3 -B "$src/replay.py"
```

Add `--output /path/to/new-directory` to keep the extracted traces and four
regenerated `summary.csv` files. The archive contains only the original app counters
from the corrected workload. Its SHA-256 is
`ca03575581c933336c12deb75e73ad5ff734c1dcff4a7cd5630ecd24f55506d7`.
Each directory represents one launch policy. File names encode the seed and runtime.
The replay validates all model checksums across identical inputs, checks the requested
rates and priming flags, and recomputes the tables directly from the traces.
The measured runtime revision is `047a411dc3e1bd615fb3f53a9e44ea92788820de`.
The benchmark commit adds the harness and data on top of that revision.

## Repeat the experiment on a phone

Use an Apple silicon Mac with an arm64 JDK, Xcode, Python 3.9 or later and a
paired iPhone running iOS 16 or later with Developer Mode enabled. The recorded
build used JDK 25, Xcode 27.2 and Python 3.10.11. The first build resolves
dependencies from Google Maven and Maven Central.
Use the Rust toolchain from the [runtime instructions](../../../src/rust/README.md) with
the `aarch64-apple-ios` target installed. The Compose compiler plugin and the front end
that compiles the shared application KLIB must match. The script uses a released Kotlin/Native
2.5.0 distribution for this step, including its iOS platform KLIBs. Override its location
with `COMPOSE_KONAN_HOME`. All runtime bitcode and both final links use this checkout.

From the repository root, build a local compiler and both iPhone runtimes. Check
that local properties enable Kotlin/Native. Use `-Pkotlin.native.rustc=/path/to/rustc`
if Gradle needs an explicit Rust compiler. Leave `KONANC` unset to use this checkout.

```sh
unset KONANC
rustc -Vv
./gradlew -Pkotlin.native.enabled=true -Pkotlin.native.rustRuntimeTargets=host,ios_arm64 \
    :kotlin-native:distCompiler :kotlin-native:ios_arm64CrossDistRuntime -q
src=kotlin-native/runtime/tests/rust/ios
out=$(mktemp -d)
bash "$src/build-compose.sh" "$out"
cmp "$out/cpp/Mobile.framework/Headers/Mobile.h" "$out/rust/Mobile.framework/Headers/Mobile.h"
```

Set `PROFILE` to an explicit iOS development provisioning profile with a matching signing
identity and `DEVICE` to the phone identifier from `xcrun devicectl list devices`.
Use a spare test identifier. Installation replaces any existing build with that ID.
Keep the phone unlocked and the app in the foreground. Avoid competing activity.
The app disables the idle timer while running and exits after printing its counters.

```sh
python3 "$src/package.py" "$out" "$PROFILE"
python3 "$src/run.py" "$out" "$DEVICE" "$out/high" --rate 120 --pairs 8
python3 "$src/run.py" "$out" "$DEVICE" "$out/regular" --rate 60 --pairs 8 --installed
python3 "$src/run.py" "$out" "$DEVICE" "$out/steady" --rate 60 --pairs 4 --prime --installed
python3 "$src/run.py" "$out" "$DEVICE" "$out/control" --rate 120 --pairs 8 --installed --rust-first --reinstall
python3 "$src/analyze.py" "$out/high" "$out/regular" "$out/steady" "$out/control"
```

Use the 120 Hz runs on a ProMotion phone. The OS can limit the actual cadence.
For a 60 Hz phone, start with the regular run and omit its `--installed` option.
`--installed` resumes using an existing benchmark installation. The runner refuses
to overwrite a trace. Use separate output directories and pass `--seed` for another
sequence. When finished, remove only the temporary test app.

```sh
bundle=$(/usr/libexec/PlistBuddy -c 'Print CFBundleIdentifier' "$out/cpp/RuntimeBench.app/Info.plist")
xcrun devicectl device uninstall app --device "$DEVICE" "$bundle"
```

## Scenario

The workload is a Compose Multiplatform `LazyColumn` in a `ComposeUIViewController`.
The visible rows contain drawn artwork, text, labels and saved state. Kotlin creates
3,072 deterministic travel guides and local UTF-8 update pages. There are no network
requests, synthetic GC calls, forced heap targets or simulated pauses.

The display link issues 60 warmup updates and then 240 updates per scene.

1. Browse a scrolling feed and toggle a favorite every 24 ticks.
2. Enter five type-ahead searches, filter locally and rank matching guides.
3. Scroll while a Kotlin worker decodes 12 pages of 256 changes. Merge each page
   on the main thread two ticks after submission. A late worker delays that update.

The optional priming pass runs all three scenes once before the ordinary warmup,
without restarting the process or clearing caches. This tests how much the result
depends on launch. At 120 Hz the workload requests twice as many actions per second
as at 60 Hz. Compare runtimes within each mode.

## Interpretation

- Each seed is a matched pair. C++ goes first for the first seed, Rust for the next.
  Consecutive launches of the same runtime reuse the installation. `--rust-first`
  reverses the order within each pair. `--reinstall` installs before every launch.
  The runner compares every model checksum and the final checksum. A failure invalidates
  the pair. The runner also rejects zero or 128 or more row compositions at peak in
  one tick, guarding against empty and accidentally unbounded lists. Output contains
  app counters only. Signing data stays outside the traces.
- Each app launch writes a `KNBEGIN` header, 793 `KNFRAME` records (60 warmup,
  720 measured and 13 drain samples), one `KNGC` array and `KNEND`. The optional
  priming pass precedes the frame log. The app buffers the log until measurement
  ends. The driver uses monotonic raw nanoseconds for app and GC timing and compares
  display-link target timestamps only with each other.
- `summary.csv` contains per-process and per-scene values. The console reports medians
  across processes and the median of within-pair differences. These can disagree,
  especially for startup and memory. Inspect individual runs.
- `long_callbacks` counts gaps between callback entries lasting at least 1.5 requested
  periods (25 ms at 60 Hz or 12.5 ms at 120 Hz). `gap_p99_ms` uses the nearest rank
  within each run. `long_targets` applies the threshold to target timestamps instead.
  iOS can follow a long interval with a short one.
  `unseen` counts submitted states never observed in Compose's completed draw pass
  by the next samples, allowing 12 extra callbacks for the final update. A coalesced
  state or a sampling gap can cause this. These counters do not measure GPU presentation.
- `first_observed_ms` starts at native main and ends at the first display-link observation
  of a Compose draw. It includes local fixture preparation and excludes pre-main startup.
  These process launches reuse system caches.
- `cpu_ms` is process user plus system CPU during measured callbacks. It includes
  background work. `model_ms` includes the draw-state read and the Kotlin model update.
  `submit_ms` covers the state update and scroll request. Drawing occurs asynchronously.
- Memory uses the process physical footprint sampled every fourth tick. The peak is
  a sampled maximum. GC heap counters use different accounting in the two runtimes.
- The collector probe polls `GC.lastGCInfo` every fourth tick. Use the actual GC start
  time on the same monotonic clock as the driver to assign a collection to a scene.
  `gc_paused_ms` sums both stopped intervals for each observed collection.
  `gc_request_worst_us` includes the suspension handshake. `long_with_gc_request`
  counts long callback gaps overlapping at least one request-to-resume interval.
  `long_max_gc_request_us` is the maximum total overlap within any one long gap.
  These measure coincidence only. Concurrent collection elapsed time overlaps
  rendering and excludes finalization. Epoch gaps are recorded, and a collection still
  in progress after the drain can go unobserved. Startup skips are reported separately.
- Check low-power mode and the highest sampled thermal state before drawing conclusions.
  Measurements apply to this particular offline app, device and build configuration.
