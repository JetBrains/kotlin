# Don't lose IR nodes

Applies to: `src`

When transforming Kotlin backend IR, make sure to preserve all expression nodes,
unless it is known that the node can't have side effects.

# Fail fast on broken invariants

Applies to:
```
**/src/**/*.kt
```

Code that relies on a condition that must always hold enforces it: a violation fails immediately
and loudly (throws) at the place where the assumption is made, instead of being tolerated silently.
In particular:

- a nullable value that the surrounding code treats as always present gets an explicit non-null
  check where that assumption is made (`!!`, `?: error("...")`, `checkNotNull(...)`); it is not
  passed on as-is or force-unwrapped only much later, far from where it is first assumed to be
  non-null. A value that can legitimately be null needs no such check;
- a lookup of a declaration or value that must exist fails with an error that says what is
  missing; the "not found" case is not skipped or replaced with a default;
- a map lookup that should always succeed fails when the key is missing, e.g. with `getValue(key)`;
  it does not fall back to a default (`map[key] ?: default`, `map[key]?.let { ... }`) or pass
  the null on;
- a `when` without a subject (a list of conditions), or an `if`/`else if` chain, that is expected
  to cover every possible case ends with a branch that throws (e.g. `else -> error("...")`), so an
  unexpected case is not silently skipped. A `when` over a sealed type, an enum or a `Boolean`
  subject needs no such branch: the compiler checks that it is exhaustive, and an `else` branch
  there would hide newly added cases from that check.

A condition that genuinely can be false during normal operation, and is handled as a real
(non-exceptional) outcome, is not a broken invariant. Neither is a case where a comment explains
why tolerating it silently is intentional.

Code that already fails at the place of the assumption, such as `!!`, `map[key]!!`, `single { ... }`
or `as`, enforces the invariant, even if its failure message could be more specific.

Bad:

```kotlin
val cAdapterElements = k1CAdapterElements
```

Good:

```kotlin
val cAdapterElements = k1CAdapterElements!!
```

Bad:

```kotlin
val index = libraryReverseTopoRank[library]
```

Good:

```kotlin
val index = libraryReverseTopoRank.getValue(library)
```

Good (a missing key is a normal outcome here, nothing to enforce):

```kotlin
val cached = cache[library] ?: return null
```

Bad:

```kotlin
when {
    isHeader -> deserializeHeadersWithInlineBodies(dependency, kotlinLibrary)
    isFullyCachedLibrary -> deserializeOnlyHeaderModule(dependency, kotlinLibrary)
    kotlinLibrary != null -> deserializeIrModuleHeader(dependency, kotlinLibrary)
}
```

Good:

```kotlin
when {
    isHeader -> deserializeHeadersWithInlineBodies(dependency, kotlinLibrary)
    isFullyCachedLibrary -> deserializeOnlyHeaderModule(dependency, kotlinLibrary)
    kotlinLibrary != null -> deserializeIrModuleHeader(dependency, kotlinLibrary)
    else -> error("Unexpected dependency $dependency without a resolved kotlinLibrary")
}
```

Good (the subject is an enum, so the compiler checks exhaustiveness and no `else` is needed):

```kotlin
when (variance) {
    Variance.INVARIANT -> type
    Variance.IN_VARIANCE -> lowerBound
    Variance.OUT_VARIANCE -> upperBound
}
```
