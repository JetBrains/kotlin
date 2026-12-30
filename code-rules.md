# code-rules.md format

Applies to: `code-rules.md`

A rule must define file patterns with an `Applies to:` directive right after the rule title (`# $name`).
Empty lines are allowed between the title and the directive.
Patterns go into a code block right after the directive, one pattern per line.
A single pattern can use the same syntax, or, alternatively, go on the same line as the directive,
in backticks instead of a code block.

A rule must have exactly one `Applies to:` directive. The directive is case- and whitespace-sensitive.

# Use check or require instead of assert

Applies to:
```
*.kt
!test*
!*Test
!*tests
!gen
!/benchmarks
!/libraries/stdlib
!/kotlin-native/runtime
```

An invariant that must always hold is enforced with `check(...)` or `require(...)`, not with
`assert(...)`. `assert` is evaluated only when assertions are enabled at runtime, which is usually
not the case for the compiler and the build tools, so the condition may never be checked and
a broken invariant goes unnoticed.

`require` is for conditions on arguments, `check` is for conditions on state.

The standard library and the Kotlin/Native runtime are not covered: they ship to users, and they
may use `assert` for internal checks that must cost nothing in production.

Bad:

```kotlin
assert(FqName.ROOT in packageTree)
```

Good:

```kotlin
check(FqName.ROOT in packageTree)
```

Good:

```kotlin
require(index >= 0) { "Negative index: $index" }
```
