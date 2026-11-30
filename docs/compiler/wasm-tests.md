# How Wasm tests are organised

## What the Wasm tests are

The Wasm test module contains compiler tests for wasm-js and wasm-wasi,
plus test fixtures and helpers. Most test cases are Kotlin test data
shared with other compiler backends.

## Directory layout

- `tests/` contains handwritten tests for the Wasm test infrastructure.
- `testFixtures/` contains shared test runners, helpers, and the
  generator for generated test classes.
- `klib-compatibility/` contains tests and fixtures for compatibility
  between Wasm KLIBs and compiler versions.
- `_additionalFilesForTests/` contains helper Kotlin files copied into
  test fixture resources.

## Generated test classes

The generator is `GenerateWasmTests.kt`. It creates test classes in the
build directory from data in `compiler/testData/` and
`js/js.translator/testData/`. For example, Wasm JS box tests use
`compiler/testData/codegen/box` and `js/js.translator/testData/box`.
Generated files are build outputs. Do not edit them by hand; edit the
test data or generator instead.

## Klib-compatibility tests

These tests check that Wasm KLIBs work across compiler versions. One
stage uses a previously released compiler to produce KLIBs, then the
current compiler links and runs them. Another stage checks KLIBs
produced by the current compiler with a custom compiler version. The
tests and their generator are under `klib-compatibility/`; their test
data is in `compiler/testData/codegen/` and
`compiler/testData/klib/klib-compatibility/sanity/`.

## How to run one test

Run a generated wasm-js box test by class and method name:

```bash
./gradlew :wasm:wasm.tests:wasmJsBoxTest --tests "org.jetbrains.kotlin.wasm.test.WasmJsCodegenBoxTestGenerated.testSomeTest"
```

Replace `testSomeTest` with the generated method name for the test data file.

## How to re-generate the tests

Run the module's generator task:

```bash
./gradlew :wasm:wasm.tests:generateTests
```

## Where to look next

- [Compiler structure](structure.md)
- [Updating test data](../updating_test_data.md)
- [Kotlin/Native testing](../../kotlin-native/HACKING.md#testing)
