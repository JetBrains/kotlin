# Kosabi benchmark kit

This directory measures how much faster a clean build of the Kotlin compiler gets when every module
compiles against **Kosabi source-only ABIs** of its dependencies instead of waiting for their full
compilation. It is a measurement harness. It is not used by the repository's own build: `./gradlew`
does not read anything in this directory, and the repository's build is byte-for-byte unchanged.

Kosabi is an open-source source-only ABI generator for Kotlin. It is two Kotlin compiler plugins,
`stubsgen` and `k2-jvm-abi-gen`, developed in [meta/buck2](https://github.com/meta/buck2) under
`prelude/toolchains/android/src/com/facebook/buck/jvm/kotlin/compilerplugins/kosabi/`. A Kosabi ABI of a
module is built from the module's own sources only: declarations that come from other modules of the
build are replaced by generated stubs, so the ABI does not have to wait for the dependencies' compiles.
A Gradle plugin (`com.facebook.kosabi`, published separately) publishes each module's Kosabi ABI as a
secondary variant of `apiElements`, and consumers compile against it.

The generated build is made from the v2.4.21 sources and builds them with the stock Kotlin Gradle plugin
2.4.21. For the repository's own build of later sources, see "JetBrains' own build" below.

## What the kit measures

`generator/generate.py` writes a standalone Gradle build of the 184 Gradle projects that make up the
compiler (`generator/compiler-modules.txt`, the contents of `CompilerModules.compilerModules`, and their
project dependencies) from this checkout. The numbers that the kit reports are for that generated build,
not for the repository's own `./gradlew` build.

| Kept from the repository's build | Replaced in the generated build |
|---|---|
| module boundaries and main sources (`src/`, `gen/`) and resources | the build-logic plugins of `repo/gradle-build-conventions` |
| project dependencies and their configurations (`embedded` becomes `api`) | the bootstrap compiler: stock Kotlin Gradle plugin 2.4.21 |
| language and API versions per module | the JDK toolchains: one JDK 21, `-jvm-target 1.8`, javac `-source/-target 8`; JDK 8 only for the modules that compile against `tools.jar` |
| common compiler arguments (`common-configuration.gradle.kts`), per-module opt-ins and free arguments, `-XXexplicit-return-types` | IntelliJ platform 251 classes from the Android Studio 2025.1.2.13 distribution (the repository uses IntelliJ 251.27812.49) |
| JVM target 1.8 | tests and test fixtures are not built |

A clean build is `clean`, then `compileKotlin compileJava` for every module.

## Modes

The Kosabi Gradle plugin reads a modes file: one line per module, `<project path without the first
colon>=<mode>`.

| Mode | The module's ABI is built against | It waits for |
|---|---|---|
| `chained` | the Kosabi ABIs of all its project dependencies | those ABIs |
| `class` | no Kosabi ABI: consumers read the module's class jar | the module's compile |

`chained/kosabi-modes.chained.properties` sets every module to `chained`, except `kotlin-daemon` and
`plugins:compose-compiler-plugin:compiler-hosted`, which publish their classes (`class`).

## Prerequisites

- Linux or macOS, JDK 21, Gradle 9.4.1 (the version the numbers were measured with), Python 3.10 or later,
  and `matplotlib` for the charts.
- A JDK 8 (its `lib/tools.jar`).
- The Android Studio 2025.1.2.13 Linux distribution, `android-studio-2025.1.2.13-linux.tar.gz`, from
  [developer.android.com/studio/archive](https://developer.android.com/studio/archive).
- The Kosabi compiler plugins `stubsgen_k2.jar` and `k2-jvm-abi-gen.jar`, built from
  [meta/buck2](https://github.com/meta/buck2) with Buck2 (targets
  `prelude//toolchains/android/src/com/facebook/buck/jvm/kotlin/compilerplugins/kosabi/stubsgen:stubsgen_k2` and
  `prelude//toolchains/android/src/com/facebook/buck/jvm/kotlin/compilerplugins/kosabi/k2-jvm-abi-gen:k2-jvm-abi-gen`),
  in one directory (`kosabi.pluginDir`). For the ABI comparison, add JetBrains'
  [`jvm-abi-gen` 2.4.21](https://repo.maven.apache.org/maven2/org/jetbrains/kotlin/jvm-abi-gen/2.4.21/) as
  `jvm-abi-gen.jar` and the CompareABI tool as `compareAbi.jar`.
- The Kosabi Gradle plugin: a local build of it (`kosabi.pluginBuild=<dir>`) or a published version
  (`kosabi.pluginVersion=<version>`). Its source is public in
  [meta/buck2 at 64fbc3d82aca](https://github.com/meta/buck2/tree/64fbc3d82acad4c1f74fd9b1d9240e96f5a806e7/prelude/toolchains/android/src/com/facebook/buck/jvm/kotlin/compilerplugins/kosabi/gradle):
  `git clone https://github.com/meta/buck2 && git -C buck2 checkout 64fbc3d82aca`, then
  `kosabi.pluginBuild=<buck2>/prelude/toolchains/android/src/com/facebook/buck/jvm/kotlin/compilerplugins/kosabi/gradle`.

## Steps

```bash
cd repo/kosabi-benchmark
python3 generator/make_deps.py --android-studio /path/to/android-studio-2025.1.2.13-linux.tar.gz --jdk8 /path/to/jdk8
python3 generator/generate.py --jdk8 /path/to/jdk8        # writes build/generated
cat >> build/generated/gradle.properties <<'EOF'
kosabi.pluginBuild=/path/to/kosabi-gradle-plugin
kosabi.pluginDir=/path/to/kosabi-jars
EOF
cd build/generated
gradle compileKotlin compileJava                            # stock build
gradle clean
gradle compileKotlin compileJava -Pkosabi.enabled=true \
    -Pkosabi.modesFile=kosabi-modes.chained.properties -Pkosabi.javaAbi=stripped
```

`kosabi.mavenCentralUrl=<url>` (for example in `~/.gradle/gradle.properties`) points the generated build
at a Maven Central mirror. Run `generate.py` again after any source change: it copies the sources.

### Correctness checks

```bash
K="-Pkosabi.enabled=true -Pkosabi.modesFile=kosabi-modes.chained.properties -Pkosabi.javaAbi=stripped"
../../bench/identity.sh . stock.json                       # stock: clean build + SHA-256 of every class file
../../bench/identity.sh . chained.json $K
python3 ../../bench/compare_hashes.py stock.json chained.json   # must report 0 different files
../../bench/compare_abi.sh . cmp.log $K                    # CompareABI: Kosabi ABI vs jvm-abi-gen's class ABI
```

`compare_abi.sh` starts from `clean`, builds every Kosabi ABI, compiles the classes with JetBrains'
`jvm-abi-gen`, and compares the two ABIs of each module.

### Benchmark and charts

A blocks file has one configuration per line: `name<TAB>generated-build-dir<TAB>daemon heap<TAB>Gradle arguments`.
List the configurations several times to interleave them.

```bash
printf 'stock\t.\t-Xms64g -Xmx64g -Xmn32g\t-Pkosabi.enabled=false\n' > blocks.tsv
printf 'chained\t.\t-Xms64g -Xmx64g -Xmn32g\t%s\n' "$K" >> blocks.tsv
cat blocks.tsv blocks.tsv > blocks2.tsv
../../bench/bench.sh run1 3 blocks2.tsv                     # per block: warm-up + 3 timed clean builds
python3 ../../bench/summarize.py bench-out/runs_run1.tsv    # median, min, max, IQR per configuration
python3 ../../bench/timeline.py bench-out --median chained  # longest tasks and the critical path
python3 ../../bench/charts.py bench-out charts stock chained
```

`charts.py` writes `timelines.png` (one row per module, all configurations on one time axis, critical path
in red), `critical_path.png` (the tasks of the critical path as bars over time, first and last
configuration on one time axis) and `wall_time.png` (median wall time with the min-max range). All three
use one style: 6.5 inches wide at 300 dpi, one color per configuration and per task kind.

## Flat mode

In chained mode a module's ABI still waits for the ABIs of its dependencies, so ABI tasks form chains as
long as the module graph is deep. In flat mode a module's ABI is built from its own sources and the
external jars only, with Kosabi stubs for every declaration that comes from another module of the build:
it waits for nothing. Most ABIs then run in the first seconds of the build, and every compile can start as
soon as the few ABI jars it reads exist.

| Mode | The module's ABI is built against | It waits for |
|---|---|---|
| `flat` | external jars and Kosabi stubs | nothing |
| `flatsi` | `flat`, plus declaration-only copies ("stand-ins") of the sibling source files the module needs | nothing |
| `flat:<p1>,<p2>` | `flat`, plus the ABIs of the listed project dependencies | those ABIs |

`flat/kosabi-modes.flat.properties` makes 148 of the 167 modules that have a Kosabi ABI flat (`flat`,
`flatsi`, or `flat:` with a short list); 19 modules stay `chained` or `class` (see "Limitations").

The flat mode needs four more inputs:

- **Explicit types in the sources.** A flat ABI cannot see sibling declarations, so a public declaration
  whose type is inferred from an expression that uses them gets a wrong or unresolvable type. The same
  series writes those types explicitly (the commits before this one). Every edit keeps the classes of the
  stock build byte-identical.
- **Stand-in sources** (`flat/standins/<project>.txt`): for each `flatsi` module, the sibling files whose
  declarations it needs. `flat/make_headers.sh` writes declaration-only copies of all module sources to
  `build/generated/kosabi-headers` (Kotlin: `flat/headers/Header.kt`; Java: `JavaBodies` from the Kosabi
  Gradle plugin jar), and `generate.py` writes the lists with absolute paths into the generated build.
- **The stand-ins' `-jvm-default` modes** (`flat/jvm-default-modes.txt`): `core:descriptors` compiles with
  `-jvm-default=disable`, so its stand-ins must too. Pass the generated file with
  `-Dkosabi.standInJvmDefaultPaths=<generated build>/jvm-default-modes.txt`.
- **A cap on concurrent ABI tasks.** About 140 ABIs become ready at once and run in the Gradle daemon.
  Uncapped, their allocations cause long stop-the-world pauses and slow the ABI on the critical path.
  `-Pkosabi.maxParallelAbis=24` bounds them; with a pre-sized daemon heap (`-Xms24g -Xmx24g -Xmn16g`) the
  build is fastest. On the measurement machine, caps from 16 to 32 tied, 8 was too low and 64 or more lost
  the gain.

```bash
python3 generator/generate.py --jdk8 /path/to/jdk8
flat/make_headers.sh build/generated /path/to/kosabi-gradle-plugin.jar
cd build/generated
FLAT="-Pkosabi.enabled=true -Pkosabi.modesFile=kosabi-modes.flat.properties -Pkosabi.javaAbi=stripped \
  -Dkosabi.standInJvmDefaultPaths=$PWD/jvm-default-modes.txt -Pkosabi.maxParallelAbis=24"
gradle clean
gradle compileKotlin compileJava $FLAT "-Dorg.gradle.jvmargs=-Xms24g -Xmx24g -Xmn16g -XX:+UseParallelGC"
```

Run `make_headers.sh` again after every regeneration. The correctness checks and the benchmark take the
same arguments; a three-way benchmark block file:

```bash
printf 'stock\t.\t-Xms64g -Xmx64g -Xmn32g\t-Pkosabi.enabled=false\n' > blocks.tsv
printf 'chained\t.\t-Xms64g -Xmx64g -Xmn32g\t%s\n' "$K" >> blocks.tsv
printf 'flat\t.\t-Xms24g -Xmx24g -Xmn16g\t%s\n' "$FLAT" >> blocks.tsv
```

## Results

Measured on a 160-core x86_64 Linux machine (about 300 GB of RAM) with Gradle 9.4.1 and JDK 21: the median
of 6 timed clean builds per configuration, in interleaved blocks (each block: fresh daemons, one warm-up
build, 3 timed builds; configuration cache on).

| Configuration | Daemon heap | Median | Min-max | Speedup |
|---|---|---|---|---|
| Stock (`kosabi.enabled=false`) | 64 GB | 49.2 s | 48.3-50.3 s | 1.00x |
| Kosabi chained | 64 GB | 20.0 s | 19.4-21.2 s | 2.46x |
| Kosabi flat, `maxParallelAbis=24` | 24 GB | 15.2 s | 15.0-15.5 s | 3.23x |

Correctness (every CompareABI run starts from `gradle clean`):

- Explicit types: a clean stock build with the explicit types gives all 21,075 class files byte-identical
  to the stock build without them.
- Flat: all 21,075 class files of a clean flat build are byte-identical to the stock build, and CompareABI
  matches for all 167 modules with a Kosabi ABI.
- Chained (on these sources): 166 of 167 modules match; `compiler:fir:tree` differs in one InnerClasses
  entry of `ClassMembersKt`, a difference that comes and goes between runs.
- These CompareABI results use the newest CompareABI, which also compares the synthetic `$annotations`
  methods of properties, and two Kosabi fixes for those methods that are not public yet. Without the two
  fixes, the newest CompareABI matches 127 of 167 modules in flat mode and 124 in chained mode.

## JetBrains' own build

`realbuild/` runs Kosabi inside the repository's own `./gradlew :kotlin-compiler:dist` build, without
editing any build file: `realbuild/kosabi.init.gradle` applies the Kosabi Gradle plugin to every project
with the Kotlin JVM plugin, from each project's own buildscript classpath. Never put the plugin on the root
project's buildscript classpath: a jar there makes the build's in-process Build Tools API compiles cold for
the whole build (`kotlin-build-tools-api` took 13-35 s instead of 2-3 s). Every `:dependencies:*` project except the two Kotlin ones that
read the standard library (`intellij-core-implementation`, `intellij-java-psi-api`) keeps the stock build.

Prerequisites, beyond those of the generated build:

- The Kosabi compiler plugins built for the build's bootstrap compiler (for master `fedb7538732`, as for `52cc39cb0b85`:
  Kotlin 2.5.20-dev-6103). Kosabi needs a compatibility layer for 2.5.20 that is not public yet.
- The Kosabi Gradle plugin at meta/buck2 `64fbc3d82aca` or later. It has the attribute rules that
  Gradle 9.9 can instantiate, `kosabi.compilerClasspath` (the compiler version of the ABI tasks when the
  Kotlin Gradle plugin is a bootstrap build), and passes the module name unchanged (`group:name`).
- Plugin features newer than `64fbc3d82aca` that this real-build route relies on, not public yet:
  - one compiler class loader per compiler version shared by every copy of the plugin and kept from
    build to build. `realbuild/kosabi.init.gradle` puts the plugin on each project's own classpath; with
    `64fbc3d82aca` that works and gives the same class files, but the ABI tasks load their compilers cold
    and the build is slower. The loaders must also survive from one build to the next in the daemon:
    Gradle resets the daemon's system properties after every build and reloads the plugin's classes, and
    without a JVM-wide anchor every build starts a cold compiler (the first ABIs take 5-9 s each instead
    of under 1 s);
  - `kosabi.abiClasspathSubstitutions`, which lets ABIs read the bootstrap standard library (below);
  - Java constructor stubs that keep `this(...)`/`super(...)` behind a qualified annotation with
    arguments (without it `compiler:psi:psi-api` must publish its classes).
  With `64fbc3d82aca` alone: the generated-build kit, and the real build without the standard-library
  substitution (the modes files here already keep `psi-api` in `class` mode).
- In `~/.gradle/gradle.properties` (or `$GRADLE_USER_HOME`): `systemProp.SPDXParser.OnlyUseLocalLicenses=true`
  on a machine without internet access (the SBOM task of `dist` otherwise waits for a download of the SPDX
  license list), and the daemon settings both configurations are measured with:
  `org.gradle.jvmargs=-Xmx32g -Xms32g -XX:+UseParallelGC -XX:ReservedCodeCacheSize=1g -XX:CompressedClassSpaceSize=3g`
  followed by the repository's own `-Dkotlin.daemon.jvm.options=...` and other arguments from its
  `gradle.properties`.

```bash
export KOSABI_PLUGIN_JARS=/path/to/kosabi-gradle-plugin.jar:/path/to/kotlin-metadata-jvm.jar:/path/to/asm.jar
export KOSABI_JARS=/path/to/kosabi-jars                        # stubsgen_k2.jar, k2-jvm-abi-gen.jar
repo/kosabi-benchmark/realbuild/identity.sh stock /tmp/stock.json
repo/kosabi-benchmark/realbuild/identity.sh chained /tmp/chained.json
python3 repo/kosabi-benchmark/bench/compare_hashes.py /tmp/stock.json /tmp/chained.json
BENCH_OUT=/tmp/rb repo/kosabi-benchmark/realbuild/bench.sh rb1 2 3 stock chained
python3 repo/kosabi-benchmark/bench/summarize.py /tmp/rb/runs_rb1.tsv
python3 repo/kosabi-benchmark/bench/charts.py /tmp/rb /tmp/rb/charts stock chained
```

`realbuild/bench.sh` caps concurrent ABI tasks at 12 in flat mode (`-Pkosabi.maxParallelAbis=12`). With
the plugin features listed above and a 64 GB daemon heap, a controlled comparison (median of 6 timed
builds each) gave 43.25 s at cap 12 against 45.4 s at cap 48 (median of 4); exempting the critical-path
modules from the cap changed nothing (43.1 s).

Run the identity check after every change to the modes file, the stand-in lists, the Kosabi jars or the
plugin. A Kosabi ABI can build green and still differ from what the real classes give; the consumers'
class files then differ from the stock build, and only this check sees it.

**Mandatory next to the identity check: the ABI-vs-real inline-body check.** The identity check only sees
a wrong ABI body when some consumer in this build happens to inline it. For every module it compares the
Kosabi ABI (`build/kosabi/abi.jar`) with the real classes:
- what it compares: every kept inline body, the `$default` stub of every inline function with default
  values, and the `$$forInline` copy of every suspend inline function;
- what it ignores: line numbers and the class SMAP.
Run it after every Kosabi or plugin change and require 0 new differences:

```bash
export ROOT=$PWD OUT=/tmp/abi-body-check STDLIB_CHECK_CP=<asm>:<asm-tree>:<kotlin-metadata-jvm>:<kotlin-stdlib>
find . -maxdepth 8 -path '*/build/kosabi/abi.jar' -not -path './repo/*' | sed 's#^\./##; s#/build/kosabi/abi.jar##' |
  xargs -P 8 -n1 repo/kosabi-benchmark/realbuild/abi-body-check.sh | awk '$2 > 0'
```

Each output line is `<module> <differing bodies> inline functions <abi>/<real>`; the details are in
`$OUT/out/<module>.txt`. On master `fedb7538732` the only known difference is benign: `compiler/backend`
`listOfSynthetics`, a member of a private class. The check found two bugs:
- a plugin bug: ABI compiles ran on the daemon's JDK instead of the compile task's toolchain JDK, so
  `List.removeLast()` resolved to the JDK 21 member;
- a Kosabi bug: a default value in the stdlib ABI read `List.getSize()`.

To let ABIs read the bootstrap compiler's standard library instead of waiting for the build's own
(`-Pkosabi.abiClasspathSubstitutions=:kotlin-stdlib=<kotlin-stdlib jar of the bootstrap compiler>`, a
plugin option that is not public yet), first compare the two jars: a mismatch does not fail the build.
`realbuild/stdlib-api-check/StdlibApiCheck.java` reports public API differences, public inline functions
whose bytecode differs (kept inline bodies inline them, line numbers included), and which API differences
the ABI jars reference; then run the identity check.

```bash
repo/kosabi-benchmark/realbuild/stdlib-api-check/run.sh <bootstrap kotlin-stdlib.jar> \
  libraries/stdlib/build/libs/kotlin-stdlib-<version>.jar $(find . -path '*build/kosabi/abi.jar')
```

For master `52cc39cb0b85` with bootstrap 2.5.20-dev-6103: no public API difference; 55 of 971 public inline
functions differ, only in line numbers (all in `kotlin/sequences/_Sequences.kt`); no kept inline body of
the configurations here inlines them (the identity check passes).

`GRADLE_ARGS` passes extra arguments to every build, for example `-x` for tasks a machine cannot run.
`realbuild/kosabi-modes.chained.properties` sets the modules to `chained`, except ten that publish their
classes: seven modules compiled at language version 2.1 (`native:kotlin-konan-targets` is new on master
`fedb7538732`), which the 2.5.20 compiler of the ABI tasks no longer accepts, and `compiler:psi:psi-api`, `compiler:frontend.common-psi` and `core:util.runtime`, whose
Kosabi ABIs are not correct yet.

Measured on master `52cc39cb0b85` (median of 6 timed clean builds, 2 interleaved blocks): with the daemon
settings above and the configuration cache reused between runs, stock 59.5 s (58.5-60.9 s) and Kosabi
chained 52.1 s (47.5-57.8 s), 1.14x. With JetBrains' default daemon settings (a 6 GB daemon) and without
configuration-cache reuse, stock takes 79.1 s and chained 79.4 s: no gain, and the daemon settings alone
take stock from 79 s to 59 s. The compiles run in a warm Kotlin daemon, so the ABI of a hub module costs
about as much as its compile. All 23,574 class files the two builds compile are byte-identical.

### Flat mode in JetBrains' own build

`realbuild/kosabi-modes.flat.properties` is the flat configuration for master `fedb7538732`: 97 modules
`flat`, 34 `flatsi`, 19 `chained` and the 10 `class` modules of the chained configuration (on
`52cc39cb0b85`, where the numbers below were measured: 91, 34, 18 and 9). The 34 `flatsi`
modules read stand-ins from `realbuild/standins`, selected from what each module's chained ABI references.
`realbuild/make_headers.sh` writes the headers (the `flat/headers` tool, built with the Kotlin 2.5.0-RC
parser, which reads master's syntax) and the absolute stand-in lists the plugin reads from
`kosabi-standins/`. The flat mode relies on the plugin (meta/buck2 `64fbc3d82aca`) keeping, as jars, the
project dependencies on flat ABI classpaths that have no Kosabi ABI (`:kotlin-stdlib` is a project of this
build) or that are in `class` mode.

```bash
repo/kosabi-benchmark/realbuild/make_headers.sh /tmp/headers /path/to/kosabi-gradle-plugin.jar
repo/kosabi-benchmark/realbuild/identity.sh flat /tmp/flat.json
python3 repo/kosabi-benchmark/bench/compare_hashes.py /tmp/stock.json /tmp/flat.json
BENCH_OUT=/tmp/rb repo/kosabi-benchmark/realbuild/bench.sh rb2 2 3 stock flat
```

Measured on master `52cc39cb0b85` with the explicit types of this series, with the daemon settings above
for all configurations and the configuration cache reused (median of 6 timed clean builds, 2 interleaved
blocks): stock 59.5 s (58.5-60.9 s), Kosabi chained 52.1 s (47.5-57.8 s, 1.14x), Kosabi flat 53.6 s
(50.5-59.2 s, 1.11x). Chained and flat are within each other's spread: the 18 chained hubs decide the
critical path in both. Kosabi builds vary more than stock; the ABI tasks can get slower from one build to
the next in the same daemon. 23,573 of the 23,574 class
files the two builds compile are byte-identical; the one that differs is the configuration keys generator,
changed on purpose in this series.

### Explicit types for the repository's own build

`explicit-types/` writes the explicit types: `round.sh` builds the draft flat ABIs, `explicit_types.py`
reads the types that the ABIs could not infer from the stock classes (TypeDump) and writes them into the
sources (ExplicitTypes), and `gate.py` puts back every file whose classes change or that does not compile.
The draft run uses the Kosabi Gradle plugin option `kosabi.consume=false` (the ABIs are built, but the
compiles read classes). Five rounds gave the 275 files of this series;
`explicit-types/reverted-master-52cc39cb0b85.txt` lists the files whose edits changed class files.

### Sharded modules need generous stand-ins

With compile sharding (`-Pkosabi.shards=<project regex>=<N>,...`), each shard compiles against the module's own
Kosabi ABI and reads its internal declarations from it. Every sharded module therefore uses generous stand-ins:
the headers of all its project dependencies plus `core:util.runtime`, not the selected list in
`realbuild/standins`. With the selected list, an internal implicit-type declaration of
`:compiler:fir:checkers:checkers.common` came out typed `Object` and two shards failed to compile; with generous
stand-ins all 649 classes were byte-identical to stock. Generate the lists after `make_headers.sh`:

    ./gradlew -q -I realbuild/projects.init.gradle help -Pkosabi.projectsFile=/tmp/projects.tsv
    ./gradlew -q --no-configuration-cache -I realbuild/deps.init.gradle help -Pkosabi.depsFile=/tmp/deps.tsv
    realbuild/generous_standins.py "$PWD" /tmp/headers/kosabi-headers /tmp/deps.tsv /tmp/projects.tsv \
      realbuild/kosabi-modes.flat.properties "$SHARDS"

and check before every sharded run (it fails if a sharded module has a selected list):

    realbuild/generous_standins.py ... "$SHARDS" --check

## Version 3.4: the measured configuration

**Kosabi and its Gradle plugin, public.** Every Kosabi and Gradle-plugin change this configuration uses is in
meta/buck2 `d180ec93ffed` (build the compiler plugins and the Gradle plugin from that commit). The abi-gen jar of that
commit carries the marker `kosabi-kmp-abi-v1`; the plugin refuses the multiplatform ABIs this configuration uses with
an older jar.

**Reproduce the measurement** (after `make_headers.sh`, which writes `kosabi-standins/` from `realbuild/standins/`
and fails through `realbuild/check_standins.py` if a `flatsi` module has no stand-in list):

    export KIT=$PWD/repo/kosabi-benchmark/realbuild CFG_DIR=$KIT/bench/configs OUT=/tmp/bench
    export KOSABI_PLUGIN_JARS=<plugin jar>:<kotlin-metadata-jvm jar>:<asm jar> KOSABI_JARS=<dir with both jar sets>
    $KIT/bench/bench2.sh final 3 3 stock kosabi stock-cache kosabi-cache

**Configuration.** `realbuild/kosabi-modes.flat.properties` and `realbuild/kosabi.properties` hold the measured best
setup, and `realbuild/bench.sh` passes them:
- modes: `compiler:fir:tree` chained; `compiler:psi:psi-api` abidep, so its consumers read its ABI whole (in flat mode
  they would stub it and miss annotation-only and facade-inferred types); `compiler:arguments` class; the modules at
  language version 2.1 flat on their own compiler; the standard library `abidep+mainJdk7,mainJdk8` and
  `core:language.syntax` abidep (multiplatform JVM ABIs); the two Kotlin `:dependencies` projects class;
- plugin properties: at most 12 concurrent ABI tasks; `compileClasspathSubstitutions` for the class-less
  `:kotlin-stdlib-jdk7`/`-jdk8` projects; `declarationCompilations` (the standard library's ABI compiles its
  `compileOnly` declarations itself instead of waiting for their compilation); Java ABIs stripped.

**Build edits made by the init script, not by source edits.** `realbuild/kosabi.init.gradle` runs the source
generators and `:compiler:arguments:generateJson` on the bootstrap standard library, so neither waits for this
build's standard library and `compiler:arguments` can read ABIs. Measured equal to the same edits made in the
sources (warm 39.5 s against 40.1 s, cache 31.4 s against 30.2 s, 9 builds each), with identical class files.
`-Pkosabi.kitNoEdits=false` turns it off.

`-Pkosabi.kitGenOff=true` (off by default) also excludes the generator tasks whose outputs are checked in under
`gen/`, so compilations read the checked-in sources. It speeds up the stock build as much as the Kosabi build;
quote a number with it only against stock with the same exclusion.

**Mandatory checks after every change** to the modes, the stand-in lists, the Kosabi jars or the plugin:
1. Identity: `realbuild/class_hashes.py` on stock and Kosabi, then `bench/compare_hashes.py` (23,541 of the
   23,558 stock class files are compiled by both builds and must be identical).
2. ABI-vs-real inline bodies: `realbuild/abi-body-gate.sh <expected modules>` (156 Kosabi ABIs; 151 with
   `kitGenOff`). It needs `STDLIB_CHECK_CP` and a JDK 17+ `JAVA_HOME`, refuses to run without them, fails when a
   module's check does not run or the module count differs, and passes only when every difference is on
   `realbuild/abi-body-allowlist.txt` (one benign function of a private class in `compiler/backend`).
3. The standard library's ABI: `realbuild/stdlib-api-check/run.sh` with the same environment (0 kept inline
   bodies may differ).

**Results** (JetBrains master `fedb7538732` with this kit; Kosabi and the Kosabi Gradle plugin built from meta/buck2
`d180ec93ffed`; one Linux machine, AMD EPYC 9D64 88-core, 176 hardware threads, 251 GB RAM; each configuration 3
interleaved blocks of 1 cold and 3 timed clean `:kotlin-compiler:dist` builds, a fresh Gradle daemon per block, median
of the 9 timed builds, range in parentheses; `realbuild/bench/bench2.sh` with `realbuild/bench/configs`):

| configuration | warm daemon | vs stock | with the build cache | vs stock |
|---|---|---|---|---|
| stock | 78.0 s (76.5-80.8) | 1.00x | 63.1 s (60.5-70.8) | 1.00x |
| Kosabi, this kit, with the explicit-types patch (PR 2) | **40.2 s** (38.9-43.9) | **1.94x** | **31.4 s** (29.8-32.5) | **2.01x** |
| Kosabi, this kit, without the explicit-types patch (PR 2) | pending | | pending | |

This is one run on one machine. An earlier run on the same machine type and protocol, with the same configuration
built from the then-unlanded Kosabi changes, measured stock 81.0 s / 64.6 s and Kosabi 40.3 s / 30.6 s (2.01x /
2.11x). Kosabi took the same time in both runs; the difference is the stock build's run-to-run and machine variance.

Without the explicit-types patch, 39 modules have public declarations whose implicit types come from calls into
other modules. A flat ABI sees those modules only as stubs, so it cannot compute the types and fails with an
unresolved type (fail closed, not a wrong ABI). The row above runs those 39 modules chained, where they read their
dependencies' ABIs: `realbuild/kosabi-modes.flat-no-explicit-types.properties` (pass it as `kosabi.modesFile` on a tree
without the patch). Giving them the full headers of their dependencies as stand-ins instead also builds identical
classes, but is slower.

How each part adds up (the earlier run): stock 81.0 s / 64.6 s; standard library ABI through the plugin
42.5 s / 32.5 s; + the `compiler:arguments` and jdk7/jdk8 shell changes 41.5 s / 32.2 s; + `psi-api` abidep
40.7 s / 30.8 s; + `declarationCompilations` 40.3 s / 30.6 s.

`realbuild/bench/limit.py` and `realbuild/bench/scen.py` compute critical-path bounds and what-ifs from a recorded build. They have
overstated every lever measured so far; quote measured numbers only.
