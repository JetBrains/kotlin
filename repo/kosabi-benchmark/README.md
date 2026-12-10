# Kosabi benchmark kit for this repository's build (proof of concept, do not merge)

This kit measures [Kosabi](https://github.com/meta/buck2/tree/main/prelude/toolchains/android/src/com/facebook/buck/jvm/kotlin/compilerplugins/kosabi)
source-only ABIs in this repository's own `./gradlew :kotlin-compiler:dist` build. It changes nothing outside
`repo/kosabi-benchmark`: an init script (`realbuild/kosabi.init.gradle`) applies the Kosabi Gradle plugin to the
Kotlin/JVM projects. The integration pull requests (chained mode #10430, flat mode #10422) do the same from the
build logic.

A Kosabi ABI of a module is built from the module's own sources so the ABI does not wait for the full compilations of
the module's dependencies. Consumers compile against the ABIs, so a compilation waits only for the short ABI tasks of
its dependencies.

| Mode | A module's ABI is built against | It waits for |
|---|---|---|
| `chained` | upstream Kosabi ABIs directly, no dependency stubs (core Buck-first API `com.facebook.k2.jvm.abi.gen`) | those ABIs |
| `flat` | own sources with lazy on-demand sibling Kotlin skeletons and Java declarations (Gradle-only API `com.facebook.k2.jvm.abi.gen.gradle`, `kosabi.standInSelection=lazy`) | nothing |
| `abidep` | like `chained`, for a multiplatform project | its dependencies' ABIs |
| `class` | no ABI: consumers read the classes | the compilation |

## Reproduce everything with one command

On a clone of this branch (Linux or macOS, JDK 21 as `JAVA_HOME`, python3, curl, git):

    repo/kosabi-benchmark/realbuild/reproduce.sh            # the published protocol: 3 blocks x 3 timed builds
    repo/kosabi-benchmark/realbuild/reproduce.sh 1 1        # a quick pass

It runs, in order:

1. **Kosabi.** `fetch-kosabi.sh` downloads the prebuilt jars distributed via `meta/buck2` GitHub Releases (built from
   meta/buck2 `d717059f8c9b`) and verifies them against `kosabi-release.sha256`. `KOSABI_SOURCE=build` builds the same
   sources instead (`build-kosabi.sh`, below).
2. **One online stock build**, which fills the Gradle user home. Everything after it runs offline (`OFFLINE=1`).
3. **Identity.** A clean stock build and a clean Kosabi build; every class file both compile must be byte-identical
   (`identity.sh`, `class_hashes.py`, `compare_hashes.py`).
4. **Kept inline bodies.** `abi-body-gate.sh <n>` compares the inline function bodies of every Kosabi ABI with the
   real classes; `reproduce.sh` passes the number of projects that ran both `:kosabiAbi` and `:compileKotlin` in the
   Kosabi identity build. It fails when a module's check does not run, when the module count differs, or on any
   difference not on `abi-body-allowlist.txt` (one function of a private class in `compiler/backend`).
5. **The standard library's ABI.** `stdlib-api-check/run.sh`: no public inline function may differ.
6. **Timing.** `bench/bench2.sh`: per block and configuration a fresh Gradle daemon, one warm-up build, then the
   timed clean builds, configurations interleaved. It records wall times (`runs_<tag>.tsv`), per-task timelines
   (`times_<run>.tsv`) and the task graph (`graph_cfg_<config>.tsv`). `DIR_<config>` lets one bench interleave
   different checkouts.
7. **Results** in `repo/kosabi-benchmark/work/results.md`. `bench/gantt.py` draws the critical path of the median runs
   as a mermaid chart.

No explicit-type source edits and no manual stand-in lists are needed.

## Build Kosabi from source

    git clone https://github.com/meta/buck2 && git -C buck2 checkout d717059f8c9b07d6bd46f3a0a8a9f00fa79c65b2
    repo/kosabi-benchmark/realbuild/build-kosabi.sh buck2 /path/to/kosabi

It compiles the two compiler plugins with the Kotlin compiler they run in (the bootstrap compiler 2.5.20-dev-6103,
and 2.4.20 for the projects at language version 2.1) and builds the Kosabi Gradle plugin. Every input jar is listed
in `kosabi-inputs.txt` with its sha256 and verified after download.

## Configurations

`realbuild/bench/configs`: `stock`, `kosabi` (flat mode with `kosabi.standInSelection=lazy`), and the same with the
build cache (`*-cache`). The plugin properties of the measured configuration are in `realbuild/kosabi.properties`.
"With the build cache" caches **only the standard library and the source generators** (`bench/cache.init.gradle`);
every other task always runs.

## Results

JetBrains master `ebfb791d4bfe`; table measured on meta/buck2 `d717059f8c9b`; `kosabi-release.sha256` pinned to `d717059f8c9b` (identical compiler jars, plus opt-in `kosabi.kspUseAbi` and plugin config caching).
Each daemon setting ran as one interleaved run of all configurations (`DIR_<config>` points each at its checkout):
3 blocks, each with a fresh Gradle daemon, one warm-up build that is not counted and 3 timed clean
`:kotlin-compiler:dist -x test` builds per configuration, offline, Gradle 9.9.2. Median of 9, range in parentheses;
no build failed. Linux machines: AMD EPYC 9D64 88-core (176 hardware threads), 251 GB RAM.

### Repository default daemon (`gradle.properties`: 6 GB Gradle G1 / 3 GB Kotlin)

Below 12 GiB of daemon heap the plugin automatically runs Kosabi ABIs in persistent worker compile servers
(`kosabi.isolation=worker`, heap sized from machine memory).

| Configuration | Warm daemon | vs stock | Build cache (stdlib and generators only) | vs stock |
|---|---|---|---|---|
| Stock (no Kosabi) | 89.6 s (88.4-91.0) | 1.00x | 75.9 s (74.2-79.0) | 1.00x |
| This kit: init script, flat modes (0 source edits) | 57.0 s (55.0-62.8) | 1.57x | 47.9 s (45.7-50.6) | 1.58x |
| Chained-mode pull request (#10430: core API, chained modes) | 57.5 s (55.4-64.1) | 1.56x | 46.9 s (45.6-50.1) | 1.62x |
| Flat-mode pull request (#10422: Gradle-only lazy API, 0 source edits) | 57.0 s (55.6-63.1) | 1.57x | 47.6 s (46.3-50.5) | 1.60x |

### Tuned daemon (`realbuild/daemon.jvmargs`: 64 GB Gradle ParallelGC / 32 GB Kotlin)

At 12 GiB or more of daemon heap the plugin runs Kosabi ABIs in-daemon (`kosabi.isolation=in-process`).

| Configuration | Warm daemon | vs stock | Build cache (stdlib and generators only) | vs stock |
|---|---|---|---|---|
| Stock (no Kosabi) | 79.0 s (77.1-80.6) | 1.00x | 62.5 s (60.6-66.1) | 1.00x |
| This kit: init script, flat modes (0 source edits) | 38.2 s (36.5-39.0) | 2.07x | 30.9 s (29.0-32.0) | 2.03x |
| Chained-mode pull request (#10430: core API, chained modes) | 41.5 s (40.0-44.5) | 1.91x | 32.3 s (31.2-34.2) | 1.94x |
| Flat-mode pull request (#10422: Gradle-only lazy API, 0 source edits) | 37.5 s (36.8-39.9) | 2.11x | 29.5 s (28.8-31.8) | 2.12x |

Every configuration passed all three checks at both daemon settings on this commit: 23,477 of 23,477 class files
identical to stock (the Kosabi builds do not compile the 17 classes of `kotlin-build-tools-cri-impl`, which `dist`
needs only as an ABI), the inline-body gate (156 of 156 ABIs) and the standard library check (0 differing public
inline functions).

The raw data behind every number and chart (per-run wall times, the task timelines of the median runs and the task
graphs) is in `results/`:
- `results/2026-12-10-ebfb791d4bfe-6g/` (`b35_6g`, repository default 6 GB / 3 GB daemon)
- `results/2026-12-10-ebfb791d4bfe-64g/` (`b35_64g`, 64 GB / 32 GB daemon)

`realbuild/bench/gantt.py results/2026-12-10-ebfb791d4bfe-64g b35_64g <title> <config>...` redraws the charts.

## Environment

What a fresh machine needs, beyond a clone of the branch:

- **JDKs 8, 11, 17 and 21.** The repository's build compiles with Gradle toolchains for all four and does not download
  them. Without them the first stock build fails with `Cannot find a Java installation ... languageVersion=17`. Point
  Gradle at them with `GRADLE_ARGS="-Porg.gradle.java.installations.paths=<jdk8>,<jdk11>,<jdk17>,<jdk21>"` (every script
  passes `GRADLE_ARGS` to each of its Gradle calls; the `-x` task exclusions only to builds of this repository), or with
  the line `org.gradle.java.installations.paths=<jdk8>,<jdk11>,<jdk17>,<jdk21>` in `~/.gradle/gradle.properties`.
  The environment variables `JDK_1_8`, `JDK_11_0`, `JDK_17_0` and `JDK_21_0` alone are not enough: the included build
  `repo/gradle-settings-conventions` still finds no JDK 17. `JAVA_HOME` must be the
  JDK 21. On macOS on Apple silicon, Eclipse Temurin has no JDK 8; Azul Zulu 8 works.
- **python3, curl and git.** Linux and macOS both work; on Linux `reproduce.sh` excludes four wasm browser-test setup
  tasks that need a macOS Node.
- **Network for the first steps.** The Kosabi jars (meta/buck2's release), the libraries of `kosabi-inputs.txt` (Maven
  Central, and the Kotlin bootstrap repository when building Kosabi from source) and the first stock build download
  what they need. Everything after them runs offline.
- **Behind an HTTP proxy,** curl honours `https_proxy` but the Gradle wrapper and daemon do not: pass the proxy to the
  JVM too, e.g. `JAVA_TOOL_OPTIONS="-Dhttps.proxyHost=<host> -Dhttps.proxyPort=<port>"`.
- **Gradle daemon settings.** By default `reproduce.sh` runs every build, stock and Kosabi alike, with the JVM arguments
  in `realbuild/daemon.jvmargs` (64 GB Gradle daemon heap with parallel GC and a 2 GB code cache, 32 GB Kotlin daemon;
  about 100 GB of memory). `KOSABI_DAEMON_JVMARGS` replaces them — for example, pass the repository's default 6 GB / 3 GB
  `org.gradle.jvmargs` from `gradle.properties`. Below 12 GiB of Gradle daemon heap the plugin automatically isolates
  Kosabi ABIs in persistent worker compile servers, giving 1.56-1.57x warm (1.58-1.62x cached) at the repository's
  defaults without needing extra daemon heap; with a 64 GB / 32 GB daemon ABIs run in-daemon for 1.91-2.11x warm
  (1.94-2.12x cached).
- **Machine size.** The published numbers come from machines with 176 hardware threads and 251 GB of memory. On a
  smaller machine every step passes, but the times and the speed-up differ.

## Limits

- **Distribution.** Prebuilt jars are distributed via `meta/buck2` GitHub Releases (meta/buck2 `d717059f8c9b`, sha256s
  pinned in `kosabi-release.sha256`), or built from source with `build-kosabi.sh` and pinned public inputs.
- **Core vs Gradle-only API and incremental body edits.** Chained mode (#10430) uses Kosabi's core Buck-first compiler
  plugin API (`com.facebook.k2.jvm.abi.gen`), compiling directly against upstream Kosabi ABIs with no stubs for
  dependency modules. Flat mode (#10422 and this kit) layers the dedicated Gradle-only lazy-skeleton API
  (`com.facebook.k2.jvm.abi.gen.gradle`, `kosabi.standInSelection=lazy`) on top to eliminate all explicit-type source
  edits and manual stand-in lists; unlike Buck2's pure source-only ABI, `KosabiAliasesTask` currently hashes raw
  upstream `.kt` bytes, so editing a function body in an upstream module re-runs downstream flat `:kosabiAbi` tasks,
  while downstream `:compileKotlin` tasks stay `UP-TO-DATE` because the regenerated ABI jar is unchanged.
- **What stays on the critical path.** In flat mode, the critical path runs through `kotlin-stdlib` ABI →
  `intellij-java-psi-api` → `arguments` → `frontend.common-psi` → `fir:tree` ABI → `checkers-component-generator` →
  `checkers.api` ABI → `checkers.common` → `packCompiler`/`jar`/`distKotlinc` (and in chained mode through
  `kotlin-stdlib` → `fir:tree` ABI → `checkers-component-generator` → `checkers.common`/`fir-jvm`/`fir2ir` ABIs →
  `backend.js`). Kosabi does not remove the standard library, the `class`-mode modules, or the code-generator chain.
- **Single hardware profile.** Measured on one machine class (88-core Linux, 176 hardware threads, 251 GB RAM).
- **Property-based configuration.** Plugin settings are read as Gradle properties (`gradle.properties` or `-Pkosabi.*`).
- `realbuild/bench/limit.py` and `scen.py` estimate bounds and what-ifs from a recorded build; they overstated every
  change measured so far, so only measured numbers are quoted.
