# Building an experimental Kotlin/Native SDK

A custom SDK adds a target to a released Kotlin/Native compiler. It contains the description of the target,
a build of the runtime, platform libraries and, optionally, Kotlin code that extends the compiler. Check out Kotlin at the tag
of the compiler, build the SDK there and use it with that compiler. The runtime and the compiler have
no stable ABI, so an SDK only works with one Kotlin revision.

The SDK format, the compiler interfaces and the Gradle DSL are experimental. Complete ports for
Linux, OpenHarmony, RISC-V and Windows with the Microsoft ABI are in the separate
`kotlin-native-custom-sdk-samples` project.

## Build an SDK

Prepare a checkout for [building Kotlin/Native](../README.md#building-from-source) on Linux x64.
Then describe the target in `target.json`, in a directory outside the checkout.

```json
{
  "id": "my-device",
  "targetTriple": "aarch64-unknown-linux-ohos",
  "family": "openharmony"
}
```

Put the headers and libraries of the OS in `files/sysroot` next to it and build the SDK:

```sh
./gradlew :kotlin-native:assembleCustomSdk -PcustomSdk.description=/path/to/target.json
kotlin-native/dist/bin/konanc -Xcustom-sdk=kotlin-native/build/customSdk/my-device.knsdk main.kt -o main
```

Use `-PcustomSdk.output=<directory>` to choose the directory of the SDK and `-Pkonan.home=<directory>`
to build it with a ready distribution. The result is relocatable. To change it, rebuild it.

| Key in `target.json` | Meaning |
| --- | --- |
| `id` | Required. The name of the target. It can't be a name of a Kotlin/Native target. |
| `targetTriple` | Required LLVM triple. The architecture, the object file format and the default compiler flags follow from it. |
| `family` | OS name for `Platform.familyId`. By default, the OS from the triple. For Android triples it is always `android`. |
| `abiVersion` | Positive integer, by default 1. The version of the [ABI for libraries](#libraries-for-an-sdk). |
| `runtimeCompilerArgs` | Array of extra Clang arguments for the runtime. |
| `compilerExtension` | Name of the class that [extends the compiler](#extend-the-compiler). |
| [konan.properties](../konan/konan.properties) options | Strings with the options of the target, without the target suffix. For example, `targetCpu`, `targetSysRoot`, `linker`, `clangFlags` or `linkerKonanFlags`. [TargetDescription](../../native/utils/src/org/jetbrains/kotlin/konan/target/TargetDescription.kt) lists the supported ones. |

`clangDriverFlags` is an additional option with Clang flags for all C and C++ code: the runtime,
cinterop and platform libraries. In all options `@SDK@` stands for the directory of the SDK.
An option can also refer to the ones of Kotlin/Native. For example, `"$toolchainDependency.linux_arm64"` is
the GCC toolchain that Kotlin/Native downloads for Linux on ARM64. List it in `dependencies` to download it.

By default, a target uses the bundled LLVM tools and the sysroot in `files/sysroot`. The default linker for
ELF targets also passes the startup files and libraries of GCC, so set `libGcc`, `dynamicLinker` and
`crtFilesLocation`. Without GCC, an SDK usually needs its own [linker](#extend-the-compiler).

Clang finds the C++ headers in `gccToolchain` only for an OS that it knows, for example Linux. For another OS, pass
their directories in `clangDriverFlags` with the option `-cxx-isystem`. It doesn't affect C code and cinterop.

To start from a target of Kotlin/Native, print its description and remove what your target doesn't need:

```sh
./gradlew -q :kotlin-native:printTargetDescription -PcustomSdk.target=linux_arm64
```

| Directory next to `target.json` | Contents |
| --- | --- |
| `files/` | Copied to the SDK. Headers in `files/include` and libraries in `files/lib` are found automatically. |
| `defs/*.def` | Definitions of the platform libraries. An option can have the `id`, the family or the architecture as a suffix, for example `linkerOpts.openharmony` or `compilerOpts.arm64`. |
| `providers/<name>/` | Kotlin sources of a platform library with [implementations of SDK functions](#portable-libraries). |
| `port/` | Replacements for [services of the runtime](#port-the-runtime). |
| `extensions/` | Kotlin sources of the compiler extension. |

A sysroot or a toolchain outside this directory needs an absolute path and must exist at the same path
wherever the SDK is used.

### Release and local SDKs

An SDK built from a clean checkout works with every compiler built from the same Kotlin revision.
Changes to C and C++ implementation files of the runtime are allowed, because the SDK contains its own build of the runtime.
With any other change the build creates a local SDK, which only works with the distribution that built it.
The build log explains the reason.

The revision comes from Git. A release build without a Git checkout can pass
`-Pkotlin.native.sourceRevision=<commit>` to state that the sources are unmodified.

## Port the runtime

The [Porting API](../runtime/src/porting/README.md) contains everything that the runtime needs from
the OS, split into services. To replace a service, copy its default implementation from
[runtime/src/porting/cpp](../runtime/src/porting/cpp) to `port/` under the same name and edit the copy.
For example, `port/Clock.cpp` replaces the clock. The other services keep the default implementation.

## Extend the compiler

Set `compilerExtension` to the name of a subclass of
[NativeSdkExtension](../../native/utils/src/org/jetbrains/kotlin/konan/target/NativeSdkExtension.kt) in `extensions/`.
The compiler loads this class from the SDK, so only use SDKs you trust.

```kotlin
package port

import org.jetbrains.kotlin.konan.exec.Command
import org.jetbrains.kotlin.konan.target.*

class MyPort : NativeSdkExtension() {
    override fun createLinker(sdk: NativeCustomSdk, platform: Platform): LinkerFlags = MyLinker(platform.linker)

    override fun createTargetAbi(sdk: NativeCustomSdk): TargetAbi = MyAbi()
}

private class MyLinker(private val default: LinkerFlags) : LinkerFlags(default.configurables) {
    override fun filterStaticLibraries(binaries: List<String>) = default.filterStaticLibraries(binaries)

    override fun LinkerArguments.finalLinkCommands(): List<Command> {
        val commands = with(default) { finalLinkCommands() }
        // Static libraries are created with llvm-ar, which doesn't accept linker options.
        if (kind == LinkerOutputKind.STATIC_LIBRARY) return commands
        return commands.onEach { it.apply { +"-Map=$executable.map" } }
    }
}

private class MyAbi : TargetAbi() {
    override fun integerExtension(type: IntegerType, default: Extension) = when (type) {
        IntegerType.Int, IntegerType.UInt -> Extension.SIGNEXT
        else -> default
    }
}
```

This linker adds an option to the default command. A linker can also create its own commands.
See the [linker of the test SDK](tests/extensions/TestSdk.kt).

[TargetAbi](../../native/utils/src/org/jetbrains/kotlin/konan/target/TargetAbi.kt) describes how
Kotlin code calls C and C++ functions. Its rules must match the ABI that Clang uses for the target triple:

* `integerExtension` is the attribute of integer arguments and results.
* `vector128Representation` is the LLVM type of `Vector128` arguments and results.
* `exceptionModel` selects between the Itanium and the Microsoft C++ exceptions.

### Other architectures and operating systems

The LLVM backend for the architecture of `targetTriple` must be a part of the compiler. On Linux x64, it includes RISC-V.
For an architecture that Kotlin/Native doesn't support itself, set `targetCpu` and `targetCpuFeatures`. Usually it also
needs an extension with a linker and a `TargetAbi`. The runtime is compiled without unaligned memory access.
Targets with the Mach-O format and WebAssembly aren't supported.

Before compiling the runtime, the build checks that Clang uses the pointer size, the byte order and the object file format
that the compiler expects for `targetTriple`. Options of Clang must not change them.

The runtime chooses the system API by the OS in the triple and not by `family`. For example, OpenHarmony uses
the implementation for Linux.

`Platform.architectureId` and `Platform.familyId` return the names from the SDK. The enums `CpuArchitecture`
and `OsFamily` have the value `UNKNOWN` for an architecture or a family that Kotlin/Native doesn't support itself.

## Portable libraries

A library compiled with `-target custom_sdk` works with every SDK. It can only depend on the standard library
and other portable libraries. It can declare functions that the SDK or the application implements.

```kotlin
@kotlin.native.DefinedInSdk
external fun timeMillis(): Long
```

```kotlin
@kotlin.native.ProvidesSdkFunction("clock.timeMillis")
fun readTime(): Long = 42L
```

The argument is the fully qualified name of the declaration. The parameter and return types must be the same.
The compiler reports missing, mismatched and duplicate implementations when it links a program.
Generic, inline and suspend functions, extensions and varargs aren't supported.

## Libraries for an SDK

A library compiled with an SDK can use its platform libraries and C headers. It works with every SDK that has the same
`id` and `abiVersion`, including SDKs for later Kotlin versions. So you can fix the port or the linker
without asking the authors of libraries to publish them again.

Increase `abiVersion` after an incompatible change: if you remove or change declarations in the headers, `defs/` or
`providers/`, replace the C library or change the C ABI, for example with the option `-mabi`. The compiler can't detect
such changes. For example, a library with an old layout of a C structure links without an error and corrupts memory.

To find out whether to check for such changes, compare `interfaceFingerprint` in `manifest.properties`
with the last published SDK. It changes together with the headers in the `include` directories of `files/`,
`defs/`, `providers/`, the triple and `clangDriverFlags`. Keep the headers for libraries in such directories.

SDKs of different vendors need different IDs. For example, start the ID with the name of the vendor: `acme.router`.
Libraries compiled with a local SDK only work with the compiler that built it.

## Compiler caches

To cache dependencies in a directory of KLIBs, pass the SDK when linking the program.

```sh
mkdir -p cache
kotlin-native/dist/bin/konanc -Xcustom-sdk=/path/to/my-device.knsdk \
    -Xauto-cache-from="$PWD/libs" -Xauto-cache-dir="$PWD/cache" \
    -Xdump-built-caches-to=built.txt -library libs/example.klib main.kt -o main
```

Run the command twice. The compiler lists newly built archives in `built.txt`. On the second run it should be empty.
For optimized builds, add `-opt -Xbinary=enableReleaseBinaryCache=true`.

Automatic and incremental caches account for the SDK's manifest, runtime, compiler extension and platform libraries.
For manual caches, use a separate `-Xcache-directory` for each SDK build and pass `-Xcustom-sdk` when producing and using the cache.
Libraries that declare or provide SDK functions and their dependents are compiled at the final link, when all providers are known.

## Gradle

```kotlin
@OptIn(org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi::class)
kotlin {
    // A portable library
    customSdk()
}
```

```kotlin
@OptIn(org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi::class)
kotlin {
    customSdk(file("phone.knsdk"), name = "phone") { binaries.executable() }
    customSdk(file("tablet.knsdk"), name = "tablet") { binaries.executable() }
}
```

The targets share the source sets `customSdkMain` and `customSdkTest`. If there is only one target,
omit its name. The task `generateCustomSdkBindings` (`generatePhoneBindings` for a target named `phone`) finds the SDK functions that the
dependencies require and writes templates of their implementations to `build/generated/`.

The Kotlin Gradle plugin enables static compiler caches by default when linking debug binaries for a concrete SDK.
The portable `customSdk()` target has no binary to link. On Linux targets, set `kotlin.incremental.native=true`
in `gradle.properties` to also cache the project's own code between debug links.

## Publish an SDK

[Test the SDK](#test-an-sdk) and check whether it needs a new [ABI version](#libraries-for-an-sdk). Users can only
work with a [release SDK](#release-and-local-sdks) that contains its sysroot and tools in `files/` or downloads them with
`dependencies`. It can't have absolute paths to your machine or symbolic links to other directories.

An SDK can be published to any Maven repository. Use this layout, so that all tools can find its parts:

| File | Contents |
| --- | --- |
| `<artifact>-<version>[-<host>].knsdk.tar.gz` | The directory `<id>.knsdk`. The archive must keep symbolic links and executable bits. |
| `<artifact>-<version>[-<host>].knsdk.properties` | All keys of `manifest.properties` and `archive.sha256`, the checksum of the archive. Tools can read it before they download the archive. |
| `<artifact>-<version>.pom` | A POM with the packaging `pom` and without dependencies. |

Add the Kotlin version to the version of the SDK, for example `1.0-2.5.20` or `1.0-2.5.20-SNAPSHOT`, because the SDK
only works with this version.
Add the host only if the manifest has the key `host`. Then the SDK contains or uses tools for this host.

| Key in `manifest.properties` | Meaning |
| --- | --- |
| `formatVersion` | Version of the manifest and of the layout of the SDK. Check it before you read other keys. |
| `id`, `abiVersion`, `family`, `compilerExtension` | The same as in `target.json`. |
| `mode` | `release` or `local`. |
| `revision` | Kotlin commit that the SDK was built from. |
| `compilerFingerprint` | The compiler that a local SDK works with. |
| `interfaceFingerprint` | Hash of the C headers and platform libraries. It doesn't affect compatibility. |
| `host` | Host that can use the SDK. Without this key, every host can. |
| `konan.<option>` | An option of the target from `target.json`. |

The Gradle plugin doesn't download SDKs. Unpack the archive and pass the directory to `customSdk()`.

## Test an SDK

```sh
./gradlew :kotlin-native:customSdkTest --continue -Pkonan.home=/path/to/kotlin-native \
    -Pkn.customSdk=/path/to/my-device.knsdk -Pkn.executor=/path/to/run-on-device
```

The executor is an executable file, such as a shell script. Its arguments are the path to a test program and the arguments of the
program. It must forward the standard streams and the exit code. Use `/usr/bin/env` to run
programs on the host. To only compile the tests, replace the executor with `-Pkn.compileOnly=true`.

`-PcustomSdk.testSuite` selects the tests:

| Suite | Tests |
| --- | --- |
| `smoke` | Default. The executor, the runtime, C interop, portable, static and dynamic libraries. |
| `stdlib` | The standard library and `kotlin.test`. |
| `box` | Code generation tests of the compiler in debug and release mode. |
| `full` | All of the above and the tests of the GC, standalone programs and cinterop. |

The reports are in `kotlin-native/build/test-results/customSdkTest`. Every test runs in its own
process. To run tests of one program together, pass `-Pkn.sharedTestExecution=true`.

### Known test failures

List the tests that an SDK can't pass in a file and pass it as `-Pkn.expectedFailures=<file>`. Each line has four
fields separated by tabs: the test, `DEBUG`, `OPT` or `NO` for the optimization mode, `FAIL` or `SKIP`, and the reason.

```text
org.jetbrains.kotlin.konan.test.blackbox.FirNativeStandaloneTestGenerated$Console#testPrintln	DEBUG	FAIL	Truncated output
```

`FAIL` runs the test and reports an error if it passes. `SKIP` doesn't run it.

## Work on this feature

The [test SDK](tests) for Linux x64 has its own linker, platform libraries and strict implementations of the
threading services. After changing the runtime, the SDK build or the compiler, build it and run the smoke tests.

```sh
./gradlew :kotlin-native:assembleCustomSdk -PcustomSdk.description=kotlin-native/custom-sdk/tests/target.json
./gradlew :kotlin-native:customSdkTest --continue -Pkn.executor=/usr/bin/env \
    -Pkn.customSdk=kotlin-native/build/customSdk/test-sdk.knsdk
```

The other tests don't need an SDK:

```sh
./gradlew :native-build-tools:test :native:kotlin-native-utils:test --continue
./gradlew :native:native.tests:standaloneTest --tests '*CustomSdkTest'
./gradlew :native:native.tests:cli-tests:test --tests '*NativeCliTestGenerated.testCustomSdk*'
./gradlew :kotlin-gradle-plugin:functionalTest --tests '*CustomSdkTargetTest'
```
