## Build Tools API integration tests

This module contains integration tests covering the build tools API implementation using the DSL
built on top of the [Build Tools API](../kotlin-build-tools-api/README.md).

#### How to run

To run all tests use the `check` task.

The module defines test suites using the `jvm-test-suite` plugin.

#### Test suites:

* Compatibility: a special test suit that runs against a set of implementation versions
    * Use `./gradlew :compiler:build-tools:kotlin-build-tools-api-tests:testCompatibility<version>`
      to run the tests against a specific BTA implementation version (see `compatibilityTestsVersions` in the [build.gradle.kts](./build.gradle.kts))
    * Use `./gradlew :compiler:build-tools:kotlin-build-tools-api-tests:testCompatibilitySnapshot`
      to run the tests against the current BTA implementation
    * Avoid adding new tests here unless you can articulate their necessity as they will be executed multiple times significantly increasing
      the overall test execution time.
* Escapable characters: a special test suit that runs against classpath and module paths containing symbols that typically should be escaped (whitespaces, hashes, etc)
    * Use `./gradlew :compiler:build-tools:kotlin-build-tools-api-tests:testEscapableCharacters` to run them
* Restricted arguments: verifies that arguments not supported via `applyCommandLineArguments` (e.g. `-Xbuild-file`, `-d`) are properly rejected
    * Use `./gradlew :compiler:build-tools:kotlin-build-tools-api-tests:testRestrictedArguments` to run them
* Argument parsing warnings: verifies that warnings produced while parsing compiler arguments (duplicated arguments, unknown `-X` flags,
  deprecated and removed arguments) are reported through the `KotlinLogger`
    * Use `./gradlew :compiler:build-tools:kotlin-build-tools-api-tests:testArgumentParsingWarnings` to run them
* Classpath metadata: verifies incremental compilation of common sources within a KMP module on every platform
    * Use `./gradlew :compiler:build-tools:kotlin-build-tools-api-tests:testClasspathMetadata` to run them
* JPS: verifies the JPS-managed incremental compilation configuration (`kotlin-build-tools-api-jps`): the
  client-owned IC configuration, its trackers and its incremental cache
    * Use `./gradlew :compiler:build-tools:kotlin-build-tools-api-tests:testJps` to run them
* Example: provides examples of the DSL usage. Excluded from the `check` task
    * Use `./gradlew :compiler:build-tools:kotlin-build-tools-api-tests:testExample` to run them
* Native image daemon execution policy: verifies the native image daemon execution policy works correctly; excluded from the default `check` task
    * Use `./gradlew -Pkotlin.build.native-image.kotlin-daemon=true :compiler:build-tools:kotlin-build-tools-api-tests:testNativeImage` to run them
    * To additionally run all the parameterized execution policy tests of the other suites with the native image daemon execution policy,
      add `-Pkotlin.build-tools-api.test.native-image-daemon-policy=true` (together with `-Pkotlin.build.native-image.kotlin-daemon=true`)
      and run a regular check task: `./gradlew :compiler:build-tools:kotlin-build-tools-api-tests:check -Pkotlin.build.native-image.kotlin-daemon=true -Pkotlin.build-tools-api.test.native-image-daemon-policy=true`

#### How to work with the tests

Few rules you should follow while writing tests:

- All tests should be written using [JUnit 5 platform](https://junit.org/junit5/docs/current/user-guide/#overview).
- Add `@DisplayName(...)` with meaningful description both for test class and methods inside. This will allow developers easier
  to understand what test is about.
- Don't create one big test class. Consider splitting tests into smaller classes. All tests can run in parallel, thus having small tests
  classes should improve overall tests running time.
- Don't create one big test suit. Consider grouping test classes semantically into test suits. Adding a new test suit is as easy as adding
  an entry to `businessLogicTestSuits` in the [build.gradle.kts](./build.gradle.kts)
- All test classes should extend [BaseTest](./src/main/kotlin/BaseTest.kt)
- Set the `@TestMetadata(...)` annotation to provide convenient Intellij IDEA navigation to the test data. It does not support navigation to multiple test data locations, thus please put a link to at least one tested module
- Test what BTA itself implements, not what the Kotlin compiler implements. Check compiler output only where it matters for the
  integration of BTA with the compiler (for example, an option or a plugin setting reached the compiler), and do not cover the
  variants of a compiler feature here
- Compare versions with `KotlinToolingVersion`, not as strings: as a string, a pre-release (`X.Y.Z-Beta1`) is greater than its release
  (`X.Y.Z`). For a feature new in `X.Y.Z`, use `KotlinToolingVersion(X, Y, Z, "snapshot")` as the threshold: every `-dev`, `-Beta`
  and `-RC` build of `X.Y.Z` passes it. With `null` instead of `"snapshot"`, pre-release builds of `X.Y.Z` do not pass.
  Skip with `assumeTrue`, not with an early `return`, so that the test is reported as skipped
- Look through `src/main/resources/modules` for a suitable module before adding new test data

The rules specific to compilation tests:

- All the compilation test classes should extend [BaseCompilationTest](./src/main/kotlin/compilation/BaseCompilationTest.kt)
- Consider using the scenario DSL for the incremental compilation tests, a usage example is
  located [here](src/testExample/kotlin/ExampleIncrementalScenarioTest.kt)
- Pick the parameterized annotation from [TestAnnotations.kt](src/main/kotlin/compilation/model/TestAnnotations.kt) by what the test
  depends on: BTA v1 and v2 or v2 only, execution policy, platform. For example, use `DefaultStrategyAgnosticCompilationTest` if the test
  is expected to perform exactly the same on BTA v1 and v2 using the daemon or in-process compiler execution strategy
- If you're writing a test for a specific strategy, consider configuring it manually
  through `KotlinToolchains.createInProcessExecutionPolicy()` or `KotlinToolchains.daemonExecutionPolicyBuilder()`
- Check the result, not only that the compilation succeeded or failed:
  - success: prefer exact checks (`assertOutputs`, `assertCompiledSources`, `assertClassDeclarations`); the `*Contain(s)` variants do not
    notice extra files or declarations, so use them only when the full set does not matter
  - expected failure: check the error, for example with `expectFailWithError`; a bare `expectFail()` passes on any compilation error

#### The scenario DSL

The incremental compilation tests written using the scenario DSL are subject to some optimizations and automatic checks, allowing you to
avoid boilerplate.

Please refer to the example test [class](src/testExample/kotlin/ExampleIncrementalScenarioTest.kt) for more information
