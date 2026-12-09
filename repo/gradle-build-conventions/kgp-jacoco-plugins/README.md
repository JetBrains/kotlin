# kgp-jacoco-plugins

Build conventions for collecting KGP test coverage with JaCoCo.
See also [`kotlin-gradle-plugin-test-coverage/README.md`](../../../libraries/tools/kotlin-gradle-plugin-test-coverage/README.md)

## `kgp-jacoco-instrumenter`

Replaces the output of the `jar`/`embeddableJar` tasks with an offline-instrumented version produced by the JaCoCo CLI,
so tests running against these jars collect coverage data

The instrumented jar also contains the JaCoCo offline runtime (`org.jacoco.agent.rt`), because every instrumented class calls it.
This way a JVM that loads the jar without any JaCoCo JVM arguments does not fail with `NoClassDefFoundError`.
Process-isolated Gradle workers (kapt, Swift Export, Wasm dev server) are such JVMs: Gradle starts them with an empty environment.
They get no `jacoco-agent.*` properties either, so they write their data to `jacoco.exec` in their working directory
(`build/testKitCache/workers` for the integration tests). This file is not part of the coverage report.

## `kgp-jacoco-on-the-fly`

Required for projects with sources where you want to measure test coverage,
tests that can be handled by JaCoCo on the fly (basically without TestKit) or both.
The plugin sets up `jacoco` gradle plugin, adds the `common` source set to `mainSourceElements` so its sources appear in aggregated reports.
You may also need to apply `kgp-jacoco-instrumenter` plugin if the coverage for the project is measured by tests with TestKit.

## `kgp-jacoco-offline`

Required for projects with tests where Gradle TestKit is used. So far, there is only KGP Integration Tests.
Passes the location of the JaCoCo agent runtime jar and the coverage output file (`build/jacoco/coverage.exec`)
to test JVMs via the `jacocoRuntimeJar`/`jacocoDestFile` system properties.

Also sets the `JAVA_TOOL_OPTIONS` environment variable of the test JVM to the same JaCoCo options.
Gradle builds that `xcodebuild` or `pod install` start get no JVM arguments from the tests, but they inherit the environment,
so their daemons write coverage to the same output file.
JaCoCo writes the data when a JVM exits, and the tests do not stop these daemons (they live in the default Gradle user home),
so their data is in the file only after they are stopped.
As a side effect, every JVM started by the tests prints `Picked up JAVA_TOOL_OPTIONS: ...` to stderr.
