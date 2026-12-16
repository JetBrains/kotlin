# Test Infrastructure

## What the Test Infrastructure Can Do

**If in doubt, check if the test infrastructure supports something instead of doing complicated manual tests.** Don't build `dist` and
script `kotlinc` invocations to check a configuration before you have looked for a directive or a test runner that covers it.

| To check                                                     | Use                                                                                               |
|--------------------------------------------------------------|---------------------------------------------------------------------------------------------------|
| Behavior with a language feature on and off                  | `LANGUAGE: +Feature` / `-Feature`; in diagnostic tests, `LANGUAGE_FEATURE_TOGGLED` runs both       |
| Compiled Java classes as well as Java sources                | A diagnostic test in `foreignAnnotationsTests/`, which runs with both                             |
| Both implementations of the Java model (java-direct and PSI) | Often covered by the runners of a test already; `USE_PSI_JAVA_FACADE` selects one                 |
| Another JDK                                                  | `JDK_KIND`, `FULL_JDK`, or a directory that sets it, e.g., `testsWithJava17/`                      |
| Several modules, friend and `dependsOn` dependencies         | `MODULE: name(dependencies)(friends)(dependsOn)`                                                  |
| The text of diagnostic messages                              | `RENDER_DIAGNOSTICS_FULL_TEXT`                                                                    |
| Compiler arguments and the output of the CLI                 | The CLI tests over `compiler/testData/cli/`                                                       |

The Java directives and the variants of diagnostic tests are described in
[compiler/testData/diagnostics/AGENTS.md](../compiler/testData/diagnostics/AGENTS.md).

The table is not complete. To find out what else is supported:
- Search the directive containers, i.e., the inheritors of `SimpleDirectivesContainer`. Each directive has a description. Most of them
  are in the `directives` packages of the test fixtures of `compiler/test-infrastructure`, `compiler/tests-common-new` and
  `compiler/jvm.tests`.
- Look at the configuration of the test runners (`Abstract*Test`), which can enable directives for all their tests or for a directory.
- Search the test data for tests of a similar case, and see which directives they use.

## Test Data Files

Tests use `.kt` files in `testData/` directories with special directive comments:

```kotlin
// FILE: fileName.kt           - Split test into multiple files
// MODULE: moduleName          - Define module boundaries
// MODULE: name(dep1, dep2)    - Module with dependencies

// Common directives for language features and compiler options
// LANGUAGE: +Feature          - Enable language feature
// API_VERSION: 1.9            - Set API version
// WITH_STDLIB                 - Include stdlib in compilation
```

## Test Generation
Tests are generated from abstract test runners on demand for most runners like diagnostics, box, etc.

For Analysis API, CLI tests and some others:

After adding test data:
1. Add test data file to appropriate `testData/` directory
2. Run `./gradlew generateTests`
3. New test methods appear in `*Generated.java` files in `tests-gen/`

## Grouped tests

Some test runners (those extending `AbstractTwoStageKotlinCompilerTest`, like the Native, Wasm and JS codegen box tests)
link and execute their tests in batches. Before running such tests or investigating their failures, read
"Grouped tests" in [compiler/test-infrastructure/ReadMe.md](../compiler/test-infrastructure/ReadMe.md#grouped-tests).
