# Kosabi benchmark kit for this repository's build (proof of concept, do not merge)

This kit measures [Kosabi](https://github.com/meta/buck2/tree/main/prelude/toolchains/android/src/com/facebook/buck/jvm/kotlin/compilerplugins/kosabi)
source-only ABIs in this repository's own `./gradlew :kotlin-compiler:dist` build. It changes nothing outside
`repo/kosabi-benchmark`: an init script (`realbuild/kosabi.init.gradle`) applies the Kosabi Gradle plugin to the
Kotlin/JVM projects. The integration pull requests (chained mode, flat mode) do the same from the build logic.

A Kosabi ABI of a module is built from the module's own sources; declarations of other modules are stubbed, so the
ABI does not wait for the compilation of the module's dependencies. Consumers compile against the ABIs, so a
compilation waits only for the short ABI tasks of its dependencies.

| Mode | A module's ABI is built against | It waits for |
|---|---|---|
| `chained` | the Kosabi ABIs of its dependencies | those ABIs |
| `flat` | stubs only | nothing |
| `flatsi` | stubs plus declaration-only stand-ins of the sibling sources it needs (`realbuild/standins`) | nothing |
| `abidep` | like `chained`, for a multiplatform project | its dependencies' ABIs |
| `class` | no ABI: consumers read the classes | the compilation |

## Reproduce everything with one command

On a clone of this branch (Linux or macOS, JDK 21 as `JAVA_HOME`, python3, curl, git):

    repo/kosabi-benchmark/realbuild/reproduce.sh            # the published protocol: 3 blocks x 3 timed builds
    repo/kosabi-benchmark/realbuild/reproduce.sh 1 1        # a quick pass

It runs, in order:

1. **Kosabi.** `fetch-kosabi.sh` downloads the prebuilt jars of the release in `KOSABI_RELEASE` (built from
   meta/buck2 `d180ec93ffed`) and verifies them against `kosabi-release.sha256`. `KOSABI_SOURCE=build` builds the same
   sources instead (`build-kosabi.sh`, below).
2. **One online stock build**, which fills the Gradle user home. Everything after it runs offline (`OFFLINE=1`).
3. **Stand-ins.** `make_headers.sh` writes declaration-only headers of the main sources and the stand-in lists of
   the `flatsi` modules; it fails if a list names a file that does not exist (`check_standins.py`).
4. **Identity.** A clean stock build and a clean Kosabi build; every class file both compile must be byte-identical
   (`identity.sh`, `class_hashes.py`, `compare_hashes.py`).
5. **Kept inline bodies.** `abi-body-gate.sh 156` compares the inline function bodies of every Kosabi ABI with the
   real classes. It fails when a module's check does not run, when the module count differs, or on any difference
   not on `abi-body-allowlist.txt` (one function of a private class in `compiler/backend`).
6. **The standard library's ABI.** `stdlib-api-check/run.sh`: no public inline function may differ.
7. **Timing.** `bench/bench2.sh`: per block and configuration a fresh Gradle daemon, one warm-up build, then the
   timed clean builds, configurations interleaved. It records wall times (`runs_<tag>.tsv`), per-task timelines
   (`times_<run>.tsv`) and the task graph (`graph_cfg_<config>.tsv`). `DIR_<config>` lets one bench interleave
   different checkouts.
8. **Results** in `repo/kosabi-benchmark/work/results.md`. `bench/gantt.py` draws the critical path of the median runs
   as a mermaid chart.

On a tree with the explicit types of the flat-mode pull request, the Kosabi configuration uses
`kosabi-modes.flat.properties`; without them, `kosabi-modes.flat-no-explicit-types.properties` (the projects whose
flat ABIs need those types are chained). `reproduce.sh` picks the right one.

## Build Kosabi from source

    git clone https://github.com/meta/buck2 && git -C buck2 checkout d180ec93ffedc3fd1c6282f3d3996ce9e2f8084b
    repo/kosabi-benchmark/realbuild/build-kosabi.sh buck2 /path/to/kosabi

It compiles the two compiler plugins with the Kotlin compiler they run in (the bootstrap compiler 2.5.20-dev-6103,
and 2.4.20 for the projects at language version 2.1) and builds the Kosabi Gradle plugin. Every input jar is listed
in `kosabi-inputs.txt` with its sha256 and verified after download.

## Configurations

`realbuild/bench/configs`: `stock`, `kosabi` (flat, with the explicit types), `kosabi-noet` (flat, without them), and
the same with the build cache (`*-cache`). The plugin properties of the measured configuration are in
`realbuild/kosabi.properties`. "With the build cache" caches **only the standard library and the source generators**
(`bench/cache.init.gradle`); every other task always runs.

## Results

JetBrains master `ebfb791d4bfe`; Kosabi and its Gradle plugin built from meta/buck2 `d180ec93ffed`. One interleaved run
of all configurations (`DIR_<config>` points each at its checkout): 3 blocks, each with a fresh Gradle daemon, one
warm-up build that is not counted and 3 timed clean `:kotlin-compiler:dist -x test` builds per configuration, offline,
Gradle 9.9.2. Median of 9, range in parentheses; no build failed. One Linux machine: AMD EPYC 9D64 88-core (176
hardware threads), 251 GB RAM. Every build, stock and Kosabi alike, ran with the Gradle daemon settings of
`realbuild/daemon.jvmargs` (see Environment).

| Configuration | Warm daemon | vs stock | Build cache (stdlib and generators only) | vs stock |
|---|---|---|---|---|
| Stock (no Kosabi) | 78.2 s (76.8-80.5) | 1.00x | 63.0 s (61.9-64.2) | 1.00x |
| This kit: init script, flat modes without the explicit types | 43.2 s (41.3-44.4) | 1.81x | 33.8 s (32.0-35.2) | 1.86x |
| Chained-mode pull request (build logic, chained modes) | 42.0 s (39.9-43.8) | 1.86x | 33.7 s (31.6-35.6) | 1.87x |
| Flat-mode pull request (build logic, flat modes, explicit types) | 41.2 s (38.4-42.1) | 1.90x | 30.3 s (29.8-32.4) | 2.08x |
| Flat-mode pull request without its explicit types | 42.8 s (40.8-45.0) | 1.82x | 33.3 s (32.5-35.9) | 1.89x |

Every configuration passed the three checks on this commit: 23,477 of 23,477 class files identical to stock (the
Kosabi builds do not compile the 17 classes of `kotlin-build-tools-cri-impl`, which `dist` needs only as an ABI), the
inline-body gate (156 of 156 ABIs) and the standard library check.

The raw data behind every number and chart (per-run wall times, the task timelines of the median runs and the task
graphs) is in `results/`; `realbuild/bench/gantt.py results/2026-12-04-ebfb791d4bfe b31 <title> <config>...` redraws
the charts.

## Environment

What a fresh machine needs, beyond a clone of the branch:

- **JDKs 8, 11, 17 and 21.** The repository's build compiles with Gradle toolchains for all four and does not download
  them. Without them the first stock build fails with `Cannot find a Java installation ... languageVersion=17`. Point
  Gradle at them with the environment variables `JDK_1_8`, `JDK_11_0`, `JDK_17_0` and `JDK_21_0` (each a JDK home), or
  with `GRADLE_ARGS="-Porg.gradle.java.installations.paths=<jdk8>,<jdk11>,<jdk17>,<jdk21>"`. `JAVA_HOME` must be the
  JDK 21. On macOS on Apple silicon, Eclipse Temurin has no JDK 8; Azul Zulu 8 works.
- **python3, curl and git.** Linux and macOS both work; on Linux `reproduce.sh` excludes four wasm browser-test setup
  tasks that need a macOS Node.
- **Network for the first steps.** The Kosabi jars (meta/buck2's release), the libraries of `kosabi-inputs.txt` (Maven
  Central, and the Kotlin bootstrap repository when building Kosabi from source), the stand-in header tool and the first
  stock build download what they need. Everything after them runs offline.
- **Behind an HTTP proxy,** curl honours `https_proxy` but the Gradle wrapper and daemon do not: pass the proxy to the
  JVM too, e.g. `JAVA_TOOL_OPTIONS="-Dhttps.proxyHost=<host> -Dhttps.proxyPort=<port>"`.
- **Gradle daemon settings.** Every build of the measurement, stock and Kosabi alike, runs with the JVM arguments in
  `realbuild/daemon.jvmargs`: a 64 GB Gradle daemon heap with parallel GC and a 2 GB code cache, and a 32 GB Kotlin
  daemon. The scripts pass them as `-Dorg.gradle.jvmargs=...`, which overrides the repository's `gradle.properties`;
  `KOSABI_DAEMON_JVMARGS` replaces them. The machine needs about 100 GB of memory for them. With the repository's own,
  smaller daemon settings the results differ: about 140 ABI tasks become ready at once, and their garbage collection
  slows the ABIs on the critical path.
- **Machine size.** The published numbers come from a machine with 176 hardware threads and 251 GB of memory. On a
  smaller machine every step passes, but the times and the speed-up differ.

## Limits

- **No Kosabi artifact on a public package repository yet.** The kit pins a release built from meta/buck2
  `d180ec93ffed` and can build the same sources itself.
- **What stays on the critical path.** The compilations need the build's own standard library, and the tree and
  checkers generators need real compilations. Kosabi does not remove these.
- **One machine type was measured.**
- `realbuild/bench/limit.py` and `scen.py` estimate bounds and what-ifs from a recorded build; they overstated every
  change measured so far, so only measured numbers are quoted.
- `explicit-types/` is the tool that wrote the explicit types of the flat-mode pull request: it writes the type the
  compiler inferred and keeps a change only if every class file of a stock build stays byte-identical.
- `make_headers.sh` writes `kosabi-standins/` at the repository root (not ignored by this kit; delete it after use).
