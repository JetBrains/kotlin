# Kotlin Gradle Plugin

Gradle plugin for building Kotlin projects. Supports JVM, JavaScript, WebAssembly, Native targets, and Kotlin Multiplatform.

## Module Structure

Main sources in [`src/common/kotlin/org/jetbrains/kotlin/gradle/`](src/common/kotlin/org/jetbrains/kotlin/gradle):
- [`plugin/`](src/common/kotlin/org/jetbrains/kotlin/gradle/plugin) - Core plugin classes (`KotlinJvmPlugin`, `KotlinAndroidPlugin`, etc.)
- [`tasks/`](src/common/kotlin/org/jetbrains/kotlin/gradle/tasks) - Compilation and tooling tasks
- [`targets/`](src/common/kotlin/org/jetbrains/kotlin/gradle/targets) - Target platform configurations (JVM, JS, Native, WASM)
- [`dsl/`](src/common/kotlin/org/jetbrains/kotlin/gradle/dsl) - Kotlin DSL extensions
- [`internal/`](src/common/kotlin/org/jetbrains/kotlin/gradle/internal) - Internal utilities
- [`incremental/`](src/common/kotlin/org/jetbrains/kotlin/gradle/incremental) - Incremental compilation support

Gradle version-specific code in `src/gradle*/` directories.

## Related Modules

| Module | Description |
|--------|-------------|
| [`kotlin-gradle-plugin-api`](../kotlin-gradle-plugin-api) | Public API surface (binary-compatible) |
| [`kotlin-gradle-plugin-idea`](../kotlin-gradle-plugin-idea) | IDE import models |
| [`kotlin-gradle-plugin-integration-tests`](../kotlin-gradle-plugin-integration-tests) | Integration tests |
| [`kotlin-gradle-plugin-annotations`](../kotlin-gradle-plugin-annotations) | API annotations |
| [`build-tools/libraries`](../../../build-tools/libraries) | Build tool independent libraries shared with other build tool integrations; move Gradle-free logic here |

## Build Commands

```bash
# Install to local Maven repository
./gradlew :kotlin-gradle-plugin:install

# Install subplugins
./gradlew :kotlin-allopen:install :kotlin-noarg:install :kotlin-sam-with-receiver:install
```

## Testing

### When to Use Which Tests

- **Functional tests** - for configuration state checks (verifying tasks, extensions, properties are configured correctly)
- **Integration tests** - for everything else (actual builds, compilation, task execution, file outputs)

### Functional Tests (in this module)

Unit-style tests using Gradle's `ProjectBuilder` API. Located in [`src/functionalTest/`](src/functionalTest).

```bash
./gradlew :kotlin-gradle-plugin:functionalTest
./gradlew :kotlin-gradle-plugin:functionalRepositoriesTest
```

The tests run in two tasks:

- `functionalRepositoriesTest` runs the test classes annotated with `@KotlinBuildRepositoryTest`. Annotate a test class with it when it resolves Kotlin artifacts built in this repository, through `kotlinBuildDeps()` or `configureRepositoriesForTests()`. Before the task runs, KGP and the modules it requires are published to a local dev Maven repository with [dev-publish](https://github.com/adamko-dev/dev-publish-plugin). Only modules that changed are republished.
- `functionalTest` runs all other test classes, and depends on `functionalRepositoriesTest`, so running it runs every functional test. A `--tests` filter only applies to the task it follows, so `functionalTest --tests X` still runs all of `functionalRepositoriesTest`.

A test that uses the dev repository but isn't annotated fails with `NoClassDefFoundError: dev/adamko/gradle/dev_publish/DevPublishTestKit`.

Use `buildProject {}` or `buildProjectWithMPP {}` from [`util/buildProject.kt`](src/functionalTest/kotlin/org/jetbrains/kotlin/gradle/util/buildProject.kt) to create test projects.

**Assertions on generated text (manifests, build scripts, source files, etc.):** never assert `contains`/`!contains` on a raw `String`. Substring checks pass or fail for reasons unrelated to what's being tested (whitespace, unrelated text elsewhere in the blob, coincidental substring matches) and give useless failure diffs. Instead, parse or extract the specific structured value being asserted on (a field, a block, a single line) and assert on that with `assertEquals`/`assertNull`/etc. This applies to functional and integration tests alike.

### Integration Tests

End-to-end tests using Gradle TestKit. Located in [`kotlin-gradle-plugin-integration-tests`](../kotlin-gradle-plugin-integration-tests).

```bash
# Run all integration tests
./gradlew :kotlin-gradle-plugin-integration-tests:check

# Platform-specific tests
./gradlew :kotlin-gradle-plugin-integration-tests:kgpJvmTests
./gradlew :kotlin-gradle-plugin-integration-tests:kgpMppTests
./gradlew :kotlin-gradle-plugin-integration-tests:kgpNativeTests
```

## API Annotations

- `@ExperimentalKotlinGradlePluginApi` - unstable public API
- `@InternalKotlinGradlePluginApi` - internal API, no compatibility guarantees

## Conventions

Conventions are located in [docs/build-tools/gradle/guidelines](../../../docs/build-tools/gradle/conventions) directory.

Don't put build tool independent logic that other build tool integrations (Maven, JPS, kotlin-toolchain, Bazel)
could share into KGP. Put it in a Kotlin Build Tools library and keep only the Gradle adapter here;
see [its AGENTS.md](../../../build-tools/libraries/AGENTS.md).
