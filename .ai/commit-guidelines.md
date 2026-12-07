# Commit Guidelines

**BEFORE creating any commit, you MUST read `docs/code_authoring_and_core_review.md`** — it contains essential rules for commit messages, code review process, and MR structure.

IMPORTANT formatting rules:

- Reference relevant YouTrack issues with `^KT-XXXXX`, placed in a paragraph of their own after the body, separated from it by a blank line.
  - Put each reference on its own line, one issue per line.
  - Use a bare `^KT-XXXXX` to link an issue or append a YouTrack command such as `^KT-XXXXX Fixed` to also change the issue's state.
  - Within the body text, a plain `KT-XXXXX` (no `^`) is fine when mentioning an issue inside a sentence. Reserve the `^KT-XXXXX` reference for the issue(s) the commit actually addresses.
- Put git trailers (`Co-Authored-By:`, `Signed-off-by:`, etc.), if any, in the very last paragraph — after the `^KT-XXXXX` references, separated from them by a blank line.
  - `^KT-XXXXX` is not a git trailer. Git reads trailers only from the last paragraph, and stops recognizing them when they share it with `^KT-XXXXX` lines, so never merge the two paragraphs or put the references last.
- Prefix the subject line with an appropriate tag for the subsystem (such as, but not exhaustive, `[FIR]`, `[K/N]`, or `[BTA]`).
  - Consult the Subsystem Tags list below for the most popular tags.
- Keep the subject line to 72 columns (including the `[Tag]` prefix).
- Hard-wrap the body at 72 columns. This is a fill target, not just a ceiling — pack each line as close to 72 as it goes, and only wrap to a
  new line when the next word would cross 72. Do not wrap early.
- Use imperative mood.
- Commit messages must explain not just WHAT but also WHY and HOW.
- Structure test changes as described in [Test Commit Structure](#test-commit-structure).
- Non-functional changes (refactorings, reformats) should be in separate commits.

#### Example

```
[FIR] Fix overload resolution for secondary constructors

Explain what changed and why, hard-wrapped at 72 columns. This also
unblocks KT-99999, which can now be revisited.

^KT-12345 Fixed
^KT-67890

Co-Authored-By: Name <name@example.com>
```

## Test Commit Structure

Split test changes so that the test data diff of each commit shows exactly how that commit changes behavior.
Every commit MUST pass all tests that cover the code it changes, not only the tests it adds.

- **New test data must be committed separately, before the production change.**
  - New test data means new test data files and new test cases added to existing test data files.
  - Generate the expected output (`.txt` dumps, diagnostic markers, etc.) with the current code. The test must pass in
    this commit and record the current, possibly incorrect, behavior.
  - Commit everything the test needs to run in the same commit. In modules that keep generated test runners in the
    repository (e.g. Analysis API), this includes the `*Generated.java` files regenerated with `./gradlew generateTests`.
  - The subject tag of a commit that only adds tests or reproducers depends on where the tests are:
    - Inside `compiler/testData`: `[Tests]`, e.g. `[Tests] Reproduce KT-12345`.
    - Anywhere else: the tag of the subsystem the tests belong to.
- **A test that fails without the production change**, because its expected output cannot record the current behavior
  (e.g. the current behavior is a crash) or its assertions in test code fail, is committed in one of two ways:
  - Preferably before the production change, muted with the ignore directive of its test runner (e.g. `IGNORE_BACKEND`
    in codegen box tests, `IGNORE_FIR` in Analysis API tests) and a comment that names the failure. Make sure that the test fails for the expected reason.
    The production change then removes the directive.
  - Together with the production change.
- **A test that needs the production change to compile or run** (e.g. it tests a new API, directive, test runner, or
  compiler option) is committed together with the production change.
- **Updated test data MUST be committed with the production change that causes the update.**
  - This includes output files that the change creates for existing test data, such as new variant files
    (`.latestLV.kt`, `.disabled.kt`, `.knm.*`, …), and ignore directives that the change adds or removes.
  - This helps reviewers see how the fix actually changes semantics.
- **Tests that check results with assertions in test code** (instead of expected output files) and pass without the
  change can be committed before, with, or after the production change, whichever reads best.
- **Each functional change MUST be covered by tests**: reverting it must make a test fail.
  - If a change cannot be tested, the commit message MUST explain why.
- Non-functional commits can go anywhere in the sequence. They must not change test data expectations.

#### Example

Commit 1, new test data:

```
[Tests] Add tests for overload resolution of secondary constructors

The expected diagnostics reflect the current incorrect behavior: the
call is reported as ambiguous.

^KT-12345
```

Commit 2, the fix with updated test data:

```
[FIR] Fix overload resolution for secondary constructors

Explain what changed and why. The test data added in the previous commit
no longer reports the call as ambiguous.

^KT-12345 Fixed
```

## Subsystem Tags

This is a list of the most popular subsystem tags to be used in the subject line prefix (see the formatting rules above).

Where a tag maps to an [Area](guidelines.md#areas), the area name is given so you can read its docs.

- `FIR` — *FIR (K2 frontend)* area.
- `Tests` — Commits that only add or update tests (see [Test Commit Structure](#test-commit-structure)) in some subsystems; also the
  *Test infrastructure* area.
- `Analysis API` — *Analysis API* area.
- `Gradle` — *Kotlin Gradle Plugin* area; general Gradle build integration.
- `K/N` — *Backend: Native* area (Kotlin/Native).
- `Build` — The Kotlin repository's own build configuration and infrastructure (Gradle build scripts, bootstrap, verification metadata).
- `IR` — *IR* area.
- `Wasm` — *Backend: WASM* area.
- `BTA` — *Build Tools API* area.
- `JS` — *Backend: JS* area.
- `Native` — *Backend: Native* area (alias of `K/N`).
- `JVM` — *Backend: JVM* area.
- `KDF` — The Kotlin DataFrame compiler plugin (under *Compiler plugins*).
- `LL` — Low-Level FIR API, part of the *Analysis API* area.
- `K/JS` — *Backend: JS* area (Kotlin/JS).
- `CLI` — Compiler command-line interface and the top-level compilation pipeline.
- `stubs` — PSI stub building for source and binary declarations (used by the *Analysis API*).
- `Reflection` — kotlin-reflect, the runtime reflection library.
- `K2` — The K2 compiler as a whole (FIR-based frontend and related machinery).
- `FE` — K2/FIR frontend work, especially type inference, call resolution, and checkers (a finer-grained sibling of `FIR`).
- `Swift Export` — Generating Swift API from Kotlin for Apple interop (Kotlin/Native).
- `Lombok` — The Lombok compiler plugin (under *Compiler plugins*).
- `Maven` — The Kotlin Maven plugin and Maven build integration.
- `PL` — Partial linkage in the KLIB/IR linker.
- `PSI` — *PSI* area.
- `Klib` — The KLIB format and Kotlin library artifacts (Native/JS/Wasm).
- `FIR2IR` — The fir2ir phase that lowers FIR to IR (part of the *FIR (K2 frontend)* area).
- `SLC` — Symbol Light Classes, part of the *Analysis API* area.
- `KGP` — *Kotlin Gradle Plugin* area.
- `stdlib` — *Standard library* area.
- `Scripting` — Kotlin scripting support (`.kts` files and the scripting API).
- `decompiler` — The Kotlin binary (`.class`/metadata) decompiler and cls stub builder (used by the *Analysis API*).
- `SSoT` — Single source of truth for compiler arguments, shared by the CLI and Build Tools API.
- `LC` — Light Classes, part of the *Analysis API* area.
- `Compose` — The Jetpack Compose compiler plugin (under *Compiler plugins*).
- `PowerAssert` — The power-assert compiler plugin (under *Compiler plugins*).
- `ObjCExport` — Objective-C export in Kotlin/Native.
- `ABI Validation` — Tooling that tracks public API/ABI changes for compatibility.
