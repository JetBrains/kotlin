# Test Infrastructure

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
