# Third-party code

This repository vendors source from the Swift project and the LLVM project. Each vendored tree
keeps its own license, which applies to that tree only. Everything else in the repository is under
the Mozilla Public License 2.0 in [LICENSE](LICENSE).

| Tree | Origin | License | Notes |
|---|---|---|---|
| `Sources/RDSMManglingCore/vendored/` | Swift project, tag `swift-6.3.3-RELEASE`: `lib/Demangling`, its headers, and the minimal LLVM ADT and Support subset the Swift repository carries | Apache 2.0 with Runtime Library Exception, in `LICENSE.txt`; the LLVM subset is Apache 2.0 with LLVM Exceptions | Unmodified. Provenance and the update procedure are in `Sources/RDSMManglingCore/UPSTREAM.md`. |
| `Sources/ABI/` | Swift project, main branch as of 2026-01-13 (commit `12348bc86f1`, after `swift-DEVELOPMENT-SNAPSHOT-2026-01-09-a`; no release tag): the `include/swift` and `include/swift-c` header trees and the runtime headers under `stdlib/`, with the LLVM ADT, Support, and BinaryFormat headers they depend on | Apache 2.0 with Runtime Library Exception, in `LICENSE-SWIFT.txt`; LLVM headers are Apache 2.0 with LLVM Exceptions, in `LICENSE-LLVM.txt` | Two files carry local modifications and say so in a banner marked `REFLECTION-PATCH`: `include/ReflectionABI.h`, a replacement module umbrella, and `include/swift/ABI/Metadata.h`. Only `ReflectionABI.h` and the headers it reaches are compiled. |
| `Tests/ManglingTests/Vendored/manglings.txt` | Swift project, same tag as the demangler: the demangler's test corpus | Apache 2.0 with Runtime Library Exception, in `LICENSE.txt` | Unmodified. |
