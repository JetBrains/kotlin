# khint: fix hints for resolution errors

Status: experimental prototype. The plugin is built and tested in this repository, and is not bundled with the
compiler distribution, published, or wired into any build tool.

## Problem

When a name does not resolve, the compiler reports that it does not resolve and stops there:

```
main.kt:10:10: error: Unresolved reference 'addItems' on receiver of type 'Cart'.
```

At that moment the compiler holds the scope of `Cart`, where `addItem` is declared, and the classpath, where a missing
class can be found. None of that reaches the message. `rustc` and `tsc` print the candidate for the same mistake
("a method with a similar name exists", "Did you mean 'addItem'?"), and `rustc` prints the import to add.

In the IDE this gap is closed by quick-fixes. On the command line nothing closes it, and the command line is where
coding agents read compiler output: after every build, without an IDE. An agent that gets no hint has to find the right
name itself, by opening sources, or by unpacking the jar of a dependency.

The same applies to a person reading a CI log.

## Goals

- For the common resolution errors, say what to write instead: the similar member, the import to add, or the declaration
  of the function that was called.
- Print nothing for code that compiles.
- Prefer no hint to a wrong hint. A reader who follows a wrong hint loses more than one who gets none.
- Keep the output short. Every hint is capped, and a hint that would repeat is printed once.

## Non-goals

- Fixing the code. The plugin reports text; applying it is up to the reader.
- Hints for type mismatches, nullability, or any error outside name resolution.
- Platforms other than JVM, see [Limitations](#limitations).
- A stable feature. The intended end state is in [What the compiler should do instead](#what-the-compiler-should-do-instead).

## What it reports

The examples are the text of `testData/diagnostics/*.diag.txt`.

| Error | Hint |
|---|---|
| Unresolved member, a close name exists | `Hint: similar members of 'Cart': 'fun addItem(name: String, quantity: Int)'.` |
| Unresolved member, nothing close | `Hint: members of 'Ship': 'fun dock(berth: Int)', 'fun leave()', 'val name: String'. Extension 'fun load(tons: Int)' needs 'import harbor.ext.load'.` |
| Unresolved name that is declared in another package | `Hint: add 'import harbor.tools.highTide'.` |
| Unresolved name that is hidden by `@Deprecated(level = HIDDEN)` | `Hint: 'moor' is deprecated and hidden. Use 'Ship.dock' from 'harbor.ext' instead.` |
| Import that resolves to nothing, the name is in another package of the library | `Hint: add 'import java.util.concurrent.ConcurrentHashMap'.` |
| Import that resolves to nothing, no such name in the library | `Hint: 'java.util.concurrent' declares 'java.util.concurrent.atomic.AtomicInteger', ... and 16 more.` |
| Call that its only candidate rejects | `Hint: declared as 'fun assign(ship: String, hours: Int = ...)'.` |

The wording follows `docs/diagnostic_message_style_guide.md`.

## Design

### Extension point

The plugin is a `FirAdditionalCheckersExtension` with three checkers. It does not resolve anything itself: each checker
looks for the error node that resolution left in the tree, and asks `HintFinder` for alternatives.

| Checker | Reads | Built-in error it accompanies |
|---|---|---|
| `UnresolvedCallHintChecker` (`FirQualifiedAccessExpressionChecker`) | `ConeUnresolvedNameError` and `ConeDiagnosticWithCandidates` on the callee reference | `UNRESOLVED_REFERENCE`, `ARGUMENT_TYPE_MISMATCH` and the other inapplicable-candidate errors |
| `UnresolvedTypeHintChecker` (`FirResolvedTypeRefChecker`) | `ConeUnresolvedError` in a `FirErrorTypeRef` | `UNRESOLVED_REFERENCE` in a type position |
| `UnresolvedImportHintChecker` (`FirFileChecker`) | imports that name neither a class nor a callable | `UNRESOLVED_IMPORT` |

Checkers run after resolution. For valid code they cost a type check per call and type reference, and two symbol
lookups per import.

### Where the alternatives come from

| Question | Source |
|---|---|
| What does the receiver type have? | Its use-site scope: `type.scope(...)`, `collectAllFunctions`, `collectAllProperties` |
| Which extensions fit the receiver? | `FirSymbolNamesProvider.getTopLevelCallableNamesInPackage` for the default-import packages and the receiver's package, then `getTopLevelCallableSymbols` for the names that are similar |
| Is there a top-level callable with this name in another package? | `getTopLevelCallableSymbols(pkg, name)` for every known package |
| Is there a class with this name in another package? | `ClasspathIndex` for binaries, the source session's `FirSymbolNamesProvider` for the module itself |

`ClasspathIndex` exists because the symbol providers answer "what is `a.b.C`" and not "which packages have a `C`". It
maps simple class names to qualified names by reading the file names of the classpath roots and of `java.base` of the
JDK in use. It is built lazily, when the first hint needs it.

### Similar names

Two names are similar when one is made of the words of the other (`add` and `addItem`), or when their edit distance is
at most a third of the longer name. Two swapped letters count as one edit, so `frist` finds `first`. Of the names that
match, the two closest are shown, and the second one only when it is nearly as close as the first.

### When no hint is given

Each rule comes from a wrong or useless hint seen while building the prototype.

- The receiver has an error type. That error gets its own hint, and anything said about the outer call is a guess.
- An argument of the call has an error type. `println(cart.addItems("tea"))` makes `println` ambiguous, too; only the
  inner error is the one to fix. See `brokenArgument.kt`.
- The call has several rejected candidates. The built-in `NONE_APPLICABLE` lists them with the reason for each.
- The receiver is a `kotlin.*` or `java.*` type and nothing is similar. Listing the members of `String` helps nobody.
- An import names a package that is not known at all. That is a missing dependency, not a wrong name.
- A declaration with the same name exists, but outside the library of the import. The same name elsewhere is a
  coincidence: an early version suggested `kotlin.io.path.moveTo` for an unrelated `moveTo`.

The member list of a type, and every import hint, is printed once per session (`HintFinder.once`). Twenty unresolved calls
on one type would otherwise print the same list twenty times. See `membersListedOnce.kt`.

### The diagnostic

A plugin cannot change the text of a built-in diagnostic. The hint is therefore a second diagnostic on the same source
range, `WHAT_TO_DO` (`WHAT_TO_IMPORT` for imports, which needs the `IMPORT_LAST_NAME` positioning of `UNRESOLVED_IMPORT`).
Two properties of the CLI reporter shape it:

- It is an error. Warnings are not reported for a file that has errors, and a hint only ever appears in such a file.
- Its name starts with `W`. `FirDiagnosticsCompilerResultsReporter` orders diagnostics by range and then by factory name,
  so the hint is printed after `UNRESOLVED_REFERENCE` and the other resolution errors.

Both are workarounds, and both are reasons to move the hints into the compiler.

### Caps

| Constant | Value | Applies to |
|---|---|---|
| `MAX_SIMILAR_NAMES` | 2 | names in a "similar members" hint (each with all its overloads) |
| `MAX_SIGNATURES` | 8 | signatures in one hint, then "and N more" |
| `MAX_IMPORTS` | 4 | alternatives in "add one of" |
| `MAX_NAMES` | 6 | names in "'lib' declares ..." |

## Does it help?

Measured once, with a standalone build of the prototype for Kotlin 2.5.0, before it was moved here. That version
printed `help:` instead of `Hint:` and still listed the candidates of an ambiguous call. Claude Code with Haiku 5.5
repaired a small project whose binary dependency had renamed its API; 10 runs per arm, medians:

| The agent can | Arm | Solved | Wall time | Output tokens |
|---|---|---|---|---|
| use a shell (and unpack the jar) | plain | 10/10 | 37.2 s | 6,042 |
| | with hints | 10/10 | 33.0 s | 5,068 |
| only edit files and run the build | plain | 7/10 | 82.6 s | 13,932 |
| | with hints | 10/10 | 68.5 s | 11,082 |

This is an indication, not a result: one task, one model, a library written for the test. 7/10 against 10/10 is not
statistically significant (Fisher's exact test, p = 0.21). The time and output-token differences in the second scenario
are (Mann-Whitney, p ≈ 0.01). Input tokens and cost did not drop significantly.

Whether Kotlin is harder for agents than other languages has not been measured by anybody: the published benchmarks
either cover Kotlin alone or leave it out.

## Limitations

- **JVM only.** `ClasspathIndex` reads `.class` file names and a JDK runtime image. Klibs are not indexed, and a JDK 8
  home (no runtime image) gives no hints for JDK classes.
- **The library of a declaration is guessed.** There is no library boundary to ask for, so the first three package
  segments stand for it (`org.example.lib`). A library with a shorter root shares it with others; one that spreads over
  several roots loses the "another package of the library" hint.
- **State in a checker.** `HintFinder.once` makes the output depend on the order in which files are checked. That is
  fine for a CLI compilation and wrong for the Analysis API, where diagnostics are computed per file, on demand and
  repeatedly. For this reason the module has no LL FIR test runner, and the plugin must not be enabled in the IDE.
- **Top-level classes with `$` in the name** are skipped by the index together with the nested ones.
- **Signatures show declared types.** `List<String>.frist()` suggests `fun first(): T`, not `String`.
- **Cost of the first hint.** A compilation with a resolution error pays for listing the classpath once. Not measured on
  a large classpath.
- **Similarity is a heuristic** with one threshold, tuned on a handful of examples.

## What the compiler should do instead

The plugin shows that the information is there and that printing it is cheap. It is not the right place for it:

1. **Put the hint into the diagnostic.** `UNRESOLVED_REFERENCE` gets the candidates as a parameter, in the way
   KT-73431 gave it the receiver type. That is one message, with no second error and no ordering trick.
2. **Compute it in the resolver's error path**, where the scopes of the failed call are at hand, including the implicit
   receivers and local scopes the plugin does not look at. The IDE's import quick-fix already answers "which packages
   have a `C`" through indexes; the CLI needs an equivalent that does not scan jars.
3. **Make it machine-readable.** A hint that is a replacement ("write `addItem` here") is an edit with a range. With
   diagnostics rendered as structured data, a build tool or an agent can apply it without parsing prose. The Build Tools
   API already carries the diagnostic id to the build tool (KT-85567).

## Alternatives considered

- **A warning next to the error.** Dropped by the reporter for a file with errors.
- **An MCP server or LSP for API lookup.** Useful, and complementary: the agent has to decide to call it. Compiler
  output is read after every build.
- **Documentation for agents** (skills, `llms.txt`). Covers the standard library and popular frameworks, and cannot
  know the API of the project's own dependencies in their exact versions. The compiler does.

## Testing

`testData/diagnostics/` holds one file per case, with `RENDER_DIAGNOSTICS_FULL_TEXT`, so the `.diag.txt` next to each
test is the exact text a user gets. `noErrorsNoHints.kt` checks that valid code produces nothing.

```bash
analysis/test-data-manager/test-data-manager check --path plugins/khint/testData/diagnostics
./gradlew :plugins:khint:test
```

The tests use the mock JDK, whose `rt.jar` is an ordinary classpath root. Reading `java.base` from the runtime image of
a full JDK is not covered by a test.

## Trying it

```bash
./gradlew :plugins:khint:jar    # plugins/khint/build/libs/khint-<version>.jar
kotlinc -Xplugin=<that jar> ...
```

The jar matches the compiler of this checkout only. It has not been run through `kotlinc` from a built distribution;
the diagnostic tests are the verification so far.

## Open questions

- Is the hint worth a compiler-wide concept (a note attached to a diagnostic), or is a parameter of each message enough?
- Where does the class-name index for the CLI come from, and is it acceptable to build it only on the error path?
- Should the "once per session" rule become "once per file", which is order-independent, at the cost of more output?
- Which of the hints survive a measurement on real projects, and with which caps?
