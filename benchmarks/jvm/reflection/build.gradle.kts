import kotlinx.benchmark.gradle.BenchmarksPlugin
import kotlinx.benchmark.gradle.benchmark

plugins {
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
    alias(libs.plugins.kotlinx.benchmark)
}

dependencies {
    testImplementation(kotlinStdlib())
    testImplementation(testFixtures(project(":compiler:tests-integration")))
    testImplementation(libs.kotlinx.benchmark.runtime)
}

// Examples: `KClassMembersHierarchyBenchmark\.kotlinHierarchy`, `KClassMembersHierarchyBenchmark`, `java`
val requestedInclude = providers.gradleProperty("include").orNull

// `-Pimplementation=new` to select the new implementation, `-Pimplementation=k1` to select the K1 implementation (cold benchmarks only).
val requestedImplementation = providers.gradleProperty("implementation").orNull?.also {
    if (it != "new" && it != "k1") error("Unknown implementation '$it': expected 'new' or 'k1'")
}

sourceSets {
    "main" { none() }
    "test" { projectDefault() }
}

benchmark {
    configurations {
        register("cold") {
            requestedInclude?.let { include(it) }

            requestedImplementation?.let { param("reflectImplementation", it) }

            iterationTime = 1
            iterationTimeUnit = "sec"

            warmups = 0
            iterations = 1
            advanced("jvmForks", 30)
        }

        register("warm") {
            mode = "avgt"
            outputTimeUnit = "ms"

            requestedInclude?.let { include(it) }

            param("reflectImplementation", "new")

            iterationTime = 1
            iterationTimeUnit = "sec"

            warmups = 5
            iterations = 5
            advanced("jvmForks", 3)
        }

        // `main` is added by the plugin and creates a `benchmark` task that ignores settings above.
        // Instead, we add the `benchmark` task manually below that runs both cold and warm benchmarks.
        remove(getByName("main"))
    }
    targets {
        register("test")
    }
}

tasks.register("benchmark") {
    group = BenchmarksPlugin.BENCHMARKS_TASK_GROUP
    description = "Runs all benchmarks, first cold and then warm"
    dependsOn("coldBenchmark")
    if (requestedImplementation != "k1") {
        dependsOn("warmBenchmark")
    }
}

// The reflection benchmarks measure kotlin-reflect built from this working tree. They get it the same
// way the FE compiler tests do: as jar paths, which `StandardLibrariesPathProviderForKotlinProject` loads
// into a dedicated class loader that also selects the K1 or the new implementation. Nothing of
// kotlin-reflect goes on the benchmark's own classpath.
tasks.withType<JavaExec>().configureEach {
    if (name == "testWarmBenchmark") {
        if (requestedImplementation == "k1") {
            doFirst {
                error("Warm benchmarks only support the new kotlin-reflect implementation; remove -Pimplementation=k1")
            }
        }

        // Do not run benchmarks in parallel.
        mustRunAfter("testColdBenchmark")

        jvmArgs(
            "-Xms2g",
            "-Xmx2g",
            "-XX:+UseParallelGC",
            "-XX:SoftRefLRUPolicyMSPerMB=0",
            "-XX:+AlwaysPreTouch",
        )
    }

    addJarPathProperty(TestCompilePaths.KOTLIN_FULL_STDLIB_PATH, project.dependencies.project(":kotlin-stdlib"))
    addJarPathProperty(TestCompilePaths.KOTLIN_REFLECT_JAR_PATH, project.dependencies.project(":kotlin-reflect"))
    // The benchmarks never touch these two, but `getOrCreateClassLoader` resolves all four jars
    // unconditionally and fails on a missing property. They are built for this module anyway.
    addJarPathProperty(TestCompilePaths.KOTLIN_SCRIPT_RUNTIME_PATH, project.dependencies.project(":kotlin-script-runtime"))
    addJarPathProperty(TestCompilePaths.KOTLIN_TEST_JAR_PATH, project.dependencies.project(":kotlin-test"))
}
