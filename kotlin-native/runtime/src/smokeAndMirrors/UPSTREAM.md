# SmokeAndMirrors

The C and C++ part of [SmokeAndMirrors](https://github.com/glukianets/SmokeAndMirrors), vendored as is.

- Version: 0.2.0
- Commit: `5128aa5ccdf017a4aff79318cb08e35c2abeba76`
- License: Mozilla Public License 2.0, in `LICENSE`. The vendored Swift and LLVM sources keep their Apache 2.0 licenses;
  see `THIRD-PARTY.md`.

## Copied paths

These come from the upstream repository unchanged:

- `CMakeLists.txt`
- `LICENSE`
- `THIRD-PARTY.md`
- `Sources/ABI`
- `Sources/RDSMCommon`
- `Sources/RDSMCore`
- `Sources/RDSMManglingCore`
- `Sources/RDSMTypeEncodingCore`, copied but not built
- `Tests/CMakeSmoke`, which `CMakeLists.txt` builds when it is the top-level project

Everything else in this directory is ours: this file, and `.gitignore`, which re-includes `lib/` directories that
`kotlin-native/.gitignore` would otherwise hide.

## Updating

1. Delete the copied paths above.
2. Copy them again from an upstream checkout.
3. Update the version and commit above.
4. Compare the targets `RDSMCommon`, `RDSMManglingCore` and `RDSMCore` in the new `CMakeLists.txt` with the modules
   `smokeAndMirrorsCommon`, `smokeAndMirrorsManglingCore` and `smokeAndMirrorsCore` in
   `kotlin-native/runtime/build.gradle.kts`: their sources, include directories and defines must match.

## How it is built

The Kotlin/Native runtime is LLVM bitcode built by its own Gradle plugin, so `CMakeLists.txt` isn't used directly.
Each module mirrors one CMake target:

| Module | CMake target | Sources | Notes |
|---|---|---|---|
| `smokeAndMirrorsCommon` | `RDSMCommon` | `RDSMCommon/*.c` | C |
| `smokeAndMirrorsManglingCore` | `RDSMManglingCore` | `RDSMManglingCore/*.cpp`, `RDSMManglingCore/compile/*.cpp` | The three `SWIFT_*` defines and the private `vendored/` include directories |
| `smokeAndMirrorsCore` | `RDSMCore` | `RDSMCore/**/*.cpp` | `ABI/include` as a private include directory, and an empty `__ptrauth_objc_method_list_pointer`, which our clang's `<ptrauth.h>` leaves undefined |

All three are built with `-O2 -DNDEBUG` and, for C++, `-std=gnu++17`, like a release build of `CMakeLists.txt`, and with
`-fvisibility=hidden`, since only the runtime calls them. They are built and linked into the runtime only for 64-bit
Apple targets (`KonanTarget.supportsSmokeAndMirrors()`), since the library declares nothing on `arm64_32`.
