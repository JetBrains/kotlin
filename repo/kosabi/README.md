# Kosabi source-only ABIs in this build: flat mode (proof of concept)

[Kosabi](https://github.com/meta/buck2/tree/main/prelude/toolchains/android/src/com/facebook/buck/jvm/kotlin/compilerplugins/kosabi)
builds a source-only ABI of each Kotlin module from the module's own sources: declarations of other modules are
stubbed, so the ABI does not wait for the compilation of the module's dependencies. Consumers compile against the
ABIs instead of the full classes, so a compilation waits only for the short ABI tasks of its dependencies.

This directory wires Kosabi into the normal `./gradlew` build. It is off by default: without
`-Pkotlin.build.kosabi.plugin`, `settings.gradle.kts` applies nothing from here and the build is unchanged.

## Flat mode

Most modules build their Kosabi ABI from their own sources only (`kosabi-modes.flat.properties`, the default in
`gradle.properties`): `flat` modules stub every declaration of another module, `flatsi` modules add declaration-only
stand-ins of the sibling sources their ABI needs (the lists in `standins/`), and nine modules stay `chained`. Their
ABIs wait for nothing, so most of them run at the start of the build.

A flat ABI cannot compute a public declaration's type when the compiler would infer it from a declaration of
another module. This change writes those 1,937 types explicitly (in 275 files), each the type the compiler inferred,
so every class file stays byte-identical. Without them, `kosabi-modes.flat-no-explicit-types.properties` runs the
affected modules chained.

Chained mode, where every ABI is built against its dependencies' ABIs, stays available:
`-Pkosabi.modesFile=repo/kosabi/kosabi-modes.chained.properties`.

## Use it

1. Get Kosabi: the prebuilt jars of a release built from meta/buck2 `d180ec93ffed`, verified against the sha256s in
   `kosabi-release.sha256` and `kosabi-inputs.txt`:
   ```
   repo/kosabi/fetch-kosabi.sh /path/to/kosabi
   ```
   Or build the same sources yourself, with public inputs only:
   ```
   git clone https://github.com/meta/buck2 /path/to/buck2
   git -C /path/to/buck2 checkout d180ec93ffedc3fd1c6282f3d3996ce9e2f8084b
   repo/kosabi/build-kosabi.sh /path/to/buck2 /path/to/kosabi
   ```
2. Write the stand-ins once per checkout (declaration-only headers; keep the directory outside `build/`):
   ```
   repo/kosabi/make_headers.sh /path/to/kosabi-headers /path/to/kosabi/kosabi-gradle-plugin.jar
   ```
   It writes `kosabi-standins/` at the repository root and fails if a `flatsi` module's list names a missing file.
3. Build:
   ```
   ./gradlew :kotlin-compiler:dist -x test \
       -Pkotlin.build.kosabi.plugin=$(cat /path/to/kosabi/plugin-classpath.txt) -Pkosabi.pluginDir=/path/to/kosabi
   ```
   The plugin's settings (`kosabi.*`) are in `gradle.properties`; `-Pkosabi.<name>=` overrides one.

The published numbers use these Gradle daemon settings for every build, stock and Kosabi alike (about 100 GB of
memory). Pass them as one argument; it overrides `org.gradle.jvmargs` of `gradle.properties`:
```
"-Dorg.gradle.jvmargs=-Xmx64g -Xms64g -Xmn40g -XX:ReservedCodeCacheSize=2040m -XX:ProfiledCodeHeapSize=1400m -XX:NonProfiledCodeHeapSize=600m -XX:NonNMethodCodeHeapSize=40m -XX:+UseParallelGC -XX:CompressedClassSpaceSize=3g -Dkotlin.daemon.jvm.options=-Xmx32g,-Xms64m,-XX:+UseG1GC -Duser.country=US -Dfile.encoding=UTF-8"
```
With the repository's own, smaller daemon the results differ: about 140 ABI tasks become ready at once, and their
garbage collection slows the ABIs on the critical path.

The build needs JDKs 8, 11, 17 and 21 (Gradle toolchains, not downloaded): set `JDK_1_8`, `JDK_11_0`, `JDK_17_0` and
`JDK_21_0`, or pass `-Porg.gradle.java.installations.paths=<jdk8>,<jdk11>,<jdk17>,<jdk21>`. On macOS on Apple silicon,
Azul Zulu provides the JDK 8. Behind an HTTP proxy, give the Gradle JVM the proxy too
(`JAVA_TOOL_OPTIONS="-Dhttps.proxyHost=<host> -Dhttps.proxyPort=<port>"`).

`kosabi.settings.gradle` applies the Kosabi Gradle plugin to the Kotlin/JVM projects (each on its own buildscript
classpath, never the root's) and makes two build changes that matter only with Kosabi: the code generators and the
`:compiler:arguments` JSON generator run on the bootstrap standard library, so they do not wait for the build's own.

## Check that the output does not change

Kosabi must not change a single class file. Build stock and Kosabi from `clean` and compare every class file:
```
./gradlew clean && ./gradlew :kotlin-compiler:dist -x test
find . -path '*/build/classes/*' -name '*.class' -exec sha256sum {} + | sort -k2 > /tmp/stock.sha
./gradlew clean && ./gradlew :kotlin-compiler:dist -x test -Pkotlin.build.kosabi.plugin=... -Pkosabi.pluginDir=...
find . -path '*/build/classes/*' -name '*.class' -exec sha256sum {} + | sort -k2 > /tmp/kosabi.sha
join -1 2 -2 2 /tmp/stock.sha /tmp/kosabi.sha | awk '$2 != $3' | wc -l   # expected: 0
```
The Kosabi build compiles 17 fewer class files (`kotlin-build-tools-cri-impl`; `dist` needs only its ABI).

## Time it

Measure clean builds with a warm daemon and the daemon settings above, interleaved with stock: for example 3 blocks of (stop the daemon, one
warm-up build, 3 timed builds) per configuration, and compare medians. The benchmark kit (`repo/kosabi-benchmark`,
pull request #10421) automates this, together with the identity check, a check of every kept inline body against
the real classes and a check of the standard library's ABI.

## Limits

- No Kosabi artifact on a public package repository yet: the jars come from a release built from meta/buck2
  `d180ec93ffed`, or from `build-kosabi.sh`.
- The Kosabi plugin reads its settings as Gradle properties, so they live in `gradle.properties`.
- Proof of concept: needs a discussion before review or merge.
