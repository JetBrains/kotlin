# Vendored demangler

`vendored/` is an unmodified copy of these paths from the Swift project (github.com/swiftlang/swift), tag
`swift-6.3.3-RELEASE`, under Apache 2.0 with Runtime Library Exception (`vendored/LICENSE.txt`):

- `lib/Demangling/`: the demangler, remangler and printer
- `include/swift/Demangling/`: their headers
- `stdlib/include/llvm/`: the minimal LLVM ADT and Support subset the Swift runtime builds them against
- `include/swift/{ABI,AST,Basic,Runtime}/…`, `include/swift/Strings.h` and
  `stdlib/public/SwiftShims/swift/shims/Visibility.h`: the headers `lib/Demangling` includes

The manifest compiles it inside `inline namespace __rdsm_demangling` (`SWIFT_INLINE_NAMESPACE`), so its symbols don't
collide with the copy inside libswiftCore. `Shim.cpp` is the only code that uses its C++ API.

## Updating

1. Replace `vendored/` with the same paths from the new tag. Nothing of this package lives inside it.
2. `compile/` holds one wrapper per vendored `.cpp`, which includes it with its warnings silenced. Add or remove
   wrappers to match the new drop; a missing or stale wrapper fails the build.
3. Node kind values follow the order of `DemangleNodes.def` and change between drops. `include/rdsm/mangling_kinds.h`
   mirrors the def as a closed C enum, and `Shim.cpp` fails the build naming each kind that no longer matches.
   Update the header to match.
4. Add a struct to `Sources/Mangling/Kinds.swift` for each new kind, named after it and conforming to its node
   families; the def's `CONTEXT_NODE` entries mark the context kinds. `TaxonomyTests` and `PlatformSoak` fail until
   every kind has one.
5. Run `swift test`. The corpus round-trip in `ManglingTests` and `PlatformSoak` are the acceptance tests.

Never persist kind values: a kind's identity is its struct or case.
