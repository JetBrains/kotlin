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
