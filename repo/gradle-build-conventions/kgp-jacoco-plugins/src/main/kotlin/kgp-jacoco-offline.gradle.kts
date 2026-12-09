import org.gradle.kotlin.dsl.withType

val versionCatalog = extensions.getByType(VersionCatalogsExtension::class.java).named("libs")
val jacocoAgentDependency = versionCatalog.findLibrary("jacoco-agent").get()

// Resolves the JaCoCo agent for TestKit subprocess instrumentation.
val jacocoAgentRuntime = configurations.dependencyScope("jacocoAgentRuntime")
val jacocoAgentRuntimeResolver = configurations.resolvable(jacocoAgentRuntime.name + "Resolver") {
    extendsFrom(jacocoAgentRuntime)
    attributes {
        attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_RUNTIME))
    }
}

dependencies {
    jacocoAgentRuntime(jacocoAgentDependency.get()) { artifact { classifier = "runtime" } }
}

val kgpTestCoverageEnabled: Boolean = kotlinBuildProperties.kgpTestCoverageEnabled.get()

tasks.withType<Test>().configureEach {
    systemProperty("kgp.jacoco.enabled", kgpTestCoverageEnabled)
    if (kgpTestCoverageEnabled) {

        // Don't abort the build on test failures — the report still needs the partial `.exec`.
        ignoreFailures = true

        val jacocoRuntimeJar = jacocoAgentRuntimeResolver.map { it.incoming.files.singleFile }
        val jacocoDestFile = layout.buildDirectory.file("jacoco/coverage.exec")

        inputs.files(jacocoAgentRuntimeResolver).withNormalizer(ClasspathNormalizer::class)
        outputs.upToDateWhen { jacocoDestFile.get().asFile.exists() }

        val jacocoJvmArgs = jacocoRuntimeJar.zip(jacocoDestFile) { runtimeJar, destFile ->
            listOf(
                "-Xbootclasspath/a:${runtimeJar.absolutePath}",
                "-Djacoco-agent.destfile=${destFile.asFile.absolutePath}",
                "-Djacoco-agent.append=true",
                "-Djacoco-agent.output=file",
            )
        }

        // The test JVM itself also loads offline-instrumented KGP classes,
        // so it needs the JaCoCo offline runtime too.
        jvmArgumentProviders.add(CommandLineArgumentProvider { jacocoJvmArgs.get() })

        doFirst {
            // pass values to set up the classpath for integration tests to use offline instrumentation
            systemProperty("jacocoRuntimeJar", jacocoRuntimeJar.get().absolutePath)
            systemProperty("jacocoDestFile", jacocoDestFile.get().asFile.absolutePath)

            // Gradle builds started by `xcodebuild` or `pod install` get no JVM arguments from the tests,
            // but they inherit the environment of the test JVM, and every JVM reads options from `JAVA_TOOL_OPTIONS`.
            // Process-isolated Gradle workers start with an empty environment, so this does not reach them:
            // for them the runtime is embedded into the instrumented jars, see `kgp-jacoco-instrumenter`.
            val jacocoToolOptions = jacocoJvmArgs.get()
            check(jacocoToolOptions.none { option -> option.any(Char::isWhitespace) }) {
                "JAVA_TOOL_OPTIONS is split on whitespace, so the paths in it must not contain any: $jacocoToolOptions"
            }
            environment(
                "JAVA_TOOL_OPTIONS",
                (listOfNotNull(environment["JAVA_TOOL_OPTIONS"]) + jacocoToolOptions).joinToString(" "),
            )

            // Overwrite value from kgp-it/build.gradle.kts to take up less space
            // With test coverage, we run all KGP integration tests.
            // The number of failing tests (for different reasons) could pass the threshold
            // when temdirs fill up all the disk space and, leading to
            // "No space left on device" errors on agents
            systemProperty("junit.jupiter.tempdir.cleanup.mode.default", "always")
        }
    }
}
