## Testing the Kotlin/JS compiler

This module contains test runner classes and helpers for testing the Kotlin/JS compiler.

The following Gradle tasks make running tests in batch more convenient:
- `:js:js.tests:jsTest` — run JS tests with ES5 as the target.
- `:js:js.tests:jsSwcTest` — run JS tests with ES5 as the target, using `swc` tool as a transpiler.
- `:js:js.tests:jsES6Test` — run JS tests with ES6 as the target.
- `:js:js.tests:test` — run all JS tests

The JavaScript files generated from the test files are located in the following directories, divided by the translation mode:
- `js/js.tests/build/node/out` — JS files generated with the `FULL` translation mode (all modules are compiled into one big JS file)
- `js/js.tests/build/node/out-min` — the same as previous, but with DCE and optional optimizations applied.
- `js/js.tests/build/node/out-per-module` — JS files generated with the `PER_MODULE` translation mode (each module is compiled into a separate JS file)
- `js/js.tests/build/node/out-per-module-min` — the same as previous, but with DCE and optional optimizations applied.

The box tests of `js/js.translator/testData/box`, `compiler/testData/codegen/box`, `compiler/testData/codegen/boxInline`,
`compiler/testData/codegen/boxWasmJsInterop` and `compiler/testData/klib/syntheticAccessors` with ES5 as the target are run
in batches, and so are those of `js/js.translator/testData/box` and `compiler/testData/codegen/box` with ES6 as the target:
every test is compiled into a KLIB of its own, and the KLIBs of a batch of tests are linked into one executable, which calls
`box()` of each of them
(see "Grouped tests" in [compiler/test-infrastructure/ReadMe.md](../../compiler/test-infrastructure/ReadMe.md#grouped-tests)).
So such a test has no JS file of its own:
- The JS of a batch is located in the directory of the first test of the batch, as `<first test>-launcher_v5.js`.
  A `<test>_v5.js` file next to it is of a test that failed in its batch and was rerun alone, or a leftover of an earlier run.
- To get the JS of one test, run this test alone, e.g. with `--tests`: it makes a batch of its own then.
- A test that checks more than the result of `box()` (dumps, JS AST checks, several modules, `IGNORE_BACKEND`, etc.,
  see `JsGroupingTestIsolator`) is not batched, and its JS is in `<test>_v5.js`, as for the other test runners.

There are multiple kinds of tests. Here are some of them:

- Box tests. Those are the tests that we are often most interested in. 
  They are located in`js/js.translator/testData/box` (Kotlin/JS-specific) and `compiler/testData/codegen/box` (not specific to any backend).
  Such tests must contain a `fun box(): String` function. If this function returns `"OK"`,
  the test is considered passing, and if it returns anything else, the test is considered failing.
- Line number tests, located in `js/js.translator/testData/lineNumbers`.
  These are to ensure that the debug info in the generated JavaScript matches some expectation.
  The expectation is written in a comment staring with `// LINES:`.
  These comments contain a list of line numbers in the test file that the compiler output is generated from.
  The actual line numbers can be viewed in the generated JS file whose name ends with `-lines.js`.
- TypeScript export tests, located in `js/js.translator/testData/typescript-export`.
  These test that the generated `.d.ts` (TypeScript definitions) file matches the reference `.d.ts` file.
- Also, some tests located in `compiler/testData/codegen` are shared among all backends.

### Enabling swc-related tests in :test task

By default, `swc` tests are excluded from a regular `:js.tests:test` Gradle task,
because they trigger `swc` CLI tools downloading & installation, which is not something expected by default.
Also, `swc` tests are not a part of the safe-merge aggregate.

But to explicitly run such tests via Kotlin Compiler DevKit, it can be useful.

To enable them, there is a special Gradle property:
```
kotlin.js.enable.swc.tests=true
```

### Manually running the generated JS files
There is a helpful tool for running and debugging JS code generated from test files right in IntelliJ IDEA.

Note that this will only work for files generated in the `FULL` translation mode,
because these files are self-sufficient and don't require any dependencies.

The run configuration calls `box()` of the test, which the JS of a batch of tests (see above) does not export.
For a test that is run in batches, generate the JS with every test run alone first:
with `-Pkotlin.test.grouping.engine.all.tests.isolated=true` in Gradle, or with
`-Dkotlin.test.grouping.engine.all.tests.isolated=true` in the VM options of a JUnit run configuration in IDEA.

Open a generated JS file located in `js/js.tests/build/node/out`, select
the "run IR test in node.js" run configuration in IDEA, and click on the "Run" or "Debug" icon.
The test output will be printed in the console.

Bonus: debugging is supported! You can set a breakpoint in a test file, open the generated JS file,
select the "run IR test in node.js" run configuration and click on the "Debug" icon.
The execution should pause and the breakpoint will be hit.
This works because a source map located next to the generated JS file.
