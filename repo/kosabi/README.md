# Kosabi source-only ABIs in this build: chained mode (proof of concept)

[Kosabi](https://github.com/meta/buck2/tree/main/prelude/toolchains/android/src/com/facebook/buck/jvm/kotlin/compilerplugins/kosabi)
builds a source-only ABI of each Kotlin module from the module's own sources so the ABI does not wait for the full
compilations of the module's dependencies. Consumers compile against these ABIs instead of the full classes, so a
compilation waits only for the short ABI tasks of its dependencies.

This directory wires Kosabi into the normal `./gradlew` build. It is off by default: without
`-Pkotlin.build.kosabi.plugin`, `settings.gradle.kts` applies nothing from here and the build is unchanged.

## Chained mode

Every module with a Kosabi ABI compiles its ABI directly against the Kosabi ABIs of its dependencies (no stubs for
dependency modules; `kosabi-modes.chained.properties`; `class` modules publish their classes, unlisted modules keep
the stock build). Chained mode uses Kosabi's core Buck-first compiler plugin API (`com.facebook.k2.jvm.abi.gen`)
directly. No source changes and no stand-ins are needed.

## Use it

1. Get Kosabi: the prebuilt jars distributed via `meta/buck2` GitHub Releases (built from meta/buck2 `d717059f8c9b`),
   verified against the sha256s in `kosabi-release.sha256` and `kosabi-inputs.txt`:
   ```
   repo/kosabi/fetch-kosabi.sh /path/to/kosabi
   ```
   Or build the same sources yourself, with public inputs only:
   ```
   git clone https://github.com/meta/buck2 /path/to/buck2
   git -C /path/to/buck2 checkout d717059f8c9b07d6bd46f3a0a8a9f00fa79c65b2
   repo/kosabi/build-kosabi.sh /path/to/buck2 /path/to/kosabi
   ```
2. Build:
   ```
   ./gradlew :kotlin-compiler:dist -x test \
       -Pkotlin.build.kosabi.plugin=$(cat /path/to/kosabi/plugin-classpath.txt) -Pkosabi.pluginDir=/path/to/kosabi
   ```
   The plugin's settings (`kosabi.*`) are in `gradle.properties`; `-Pkosabi.<name>=` overrides one.

With the repository's default `gradle.properties` daemon (6 GB Gradle G1 / 3 GB Kotlin), the plugin automatically runs
Kosabi ABIs in persistent worker compile servers (`kosabi.isolation=worker`, heap sized from machine memory), giving
1.56x warm (1.62x with stdlib/generators cached) on an 88-core Linux machine. For the full in-daemon speed-up (1.91x
warm / 1.94x cached on the same machine class, about 100 GB of memory), pass these Gradle daemon settings for stock and
Kosabi alike as one argument (it overrides `org.gradle.jvmargs` of `gradle.properties`):
```
"-Dorg.gradle.jvmargs=-Xmx64g -Xms64g -Xmn40g -XX:ReservedCodeCacheSize=2040m -XX:ProfiledCodeHeapSize=1400m -XX:NonProfiledCodeHeapSize=600m -XX:NonNMethodCodeHeapSize=40m -XX:+UseParallelGC -XX:CompressedClassSpaceSize=3g -Dkotlin.daemon.jvm.options=-Xmx32g,-Xms64m,-XX:+UseG1GC -Duser.country=US -Dfile.encoding=UTF-8"
```

The build needs JDKs 8, 11, 17 and 21 (Gradle toolchains, not downloaded): pass
`-Porg.gradle.java.installations.paths=<jdk8>,<jdk11>,<jdk17>,<jdk21>`, or put
`org.gradle.java.installations.paths=<jdk8>,<jdk11>,<jdk17>,<jdk21>` in `~/.gradle/gradle.properties`. The environment
variables `JDK_1_8`, `JDK_11_0`, `JDK_17_0` and `JDK_21_0` alone are not enough: the included build
`repo/gradle-settings-conventions` still finds no JDK 17. On macOS on Apple silicon, Azul Zulu provides the JDK 8.
Behind an HTTP proxy, give the Gradle JVM the proxy too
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

Measure clean builds with a warm daemon and the same daemon settings for both stock and Kosabi, interleaved: for example
3 blocks of (stop the daemon, one warm-up build, 3 timed builds) per configuration, and compare medians. The benchmark
kit (`repo/kosabi-benchmark`, pull request #10421) automates this, together with the identity check, a check of every
kept inline body against the real classes and a check of the standard library's ABI.

## Limits

- **Distribution.** Prebuilt jars are distributed via `meta/buck2` GitHub Releases (meta/buck2 `d717059f8c9b`, sha256s
  pinned in `kosabi-release.sha256`), or built from source with `build-kosabi.sh` and pinned public inputs.
- **Property-based configuration.** The Kosabi plugin reads its settings as Gradle properties in `gradle.properties`.
- **Single hardware profile.** Measured on one machine class (88-core Linux, 176 hardware threads, 251 GB RAM).
- Proof of concept: needs a discussion before review or merge.
