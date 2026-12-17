import org.jetbrains.kotlin.konan.target.HostManager
import org.jetbrains.kotlin.konan.target.KonanTarget

// KLIB-based Kotlin/Native tests, some of which require platform libraries.
// Tests which don't require them belong to `:native:native.tests:klib-ir-inliner`, which doesn't depend on building platform libraries.

plugins {
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
    id("java-test-fixtures")
    id("test-inputs-check")
}

val llvmDevBinaryDataUsage = configurations.create("llvmDevBinaryDataUsage") {
    isCanBeConsumed = false
    isCanBeResolved = true
}

dependencies {
    testFixturesApi(platform(libs.junit.bom))
    testFixturesApi(libs.junit.jupiter.api)
    testRuntimeOnly(libs.junit.jupiter.engine)

    testFixturesApi(testFixtures(project(":native:native.tests:klib-ir-inliner")))
    testImplementation(project(":kotlin-util-klib-metadata"))
    testImplementation(project(":native:cinterop.deserialization"))
    testImplementation(project(":compiler:cli-metadata"))

    if (project.kotlinBuildProperties.isKotlinNativeEnabled.get()) {
        llvmDevBinaryDataUsage(project(":kotlin-native:dependencies", configuration = "llvmDevBinaryData"))
    }
}

sourceSets {
    "main" { none() }
    "test" { projectDefault() }
    "testFixtures" { projectDefault() }
}

projectTests {
    testData(project(":compiler").isolated, "testData/diagnostics")
    testData(project(":native:native.tests").isolated, "testData/codegen")
    testData(project(":native:native.tests").isolated, "testData/klib")

    withStdlibCommon()

    fun commonBackendTestTask(taskName: String, tag: String? = null) = nativeTestTask(
        taskName,
        tag = tag,
        allowParallelExecution = true,
        requirePlatformLibs = true,
        enableGroupingTestEngine = true,
        maxHeapSize = testMaxHeapSizeLarge
    ) {
        groupingEngineSettings(batchSize = 20, simultaneousBatches = 4)

        val testTarget = providers.gradleProperty("kotlin.internal.native.test.target")
            .orElse(providers.gradleProperty("kn.target"))
            .map { KonanTarget.predefinedTargets[it] ?: error("Test target $it is not defined") }
            .orNull ?: HostManager.hostOrNull
        if (testTarget?.family?.isAppleFamily != true) {
            // KT-85080: make sure Llvm-dev native dependency is downloaded, so Clang tool is available
            // Clang is used via `compileWithClangToStaticLibrary()` in ObjCInteropFacade for CInterop tests with source files of types: c, cpp m, mm
            // Note: For Apple targets, clang is invoked from XCode toolchain instead, see `Settings.defaultClangDistribution()` in Clang.kt
            inputs.files(llvmDevBinaryDataUsage)
                .withPropertyName("llvmDevBinaryDataUsage")
                .withPathSensitivity(PathSensitivity.NONE)
        }

        // To workaround KTI-2421, we make these tests run on JDK 11 instead of the project-default JDK 8.
        // Kotlin test infra uses reflection to access JDK internals.
        // With JDK 11, some JVM args are required to silence the warnings caused by that:
        jvmArgs("--add-opens=java.base/java.io=ALL-UNNAMED")

        systemProperty("user.dir", layout.buildDirectory.asFile.get().absolutePath)

        // See [org.jetbrains.kotlin.konan.test.klib.AbstractFirKlibCrossCompilationIdentityTestBase.FULL_CROSS_DIST_ENABLED_PROPERTY]
        // See also kotlin-native/build-tools/src/main/kotlin/org/jetbrains/kotlin/nativeFullCrossDist.kt
        systemProperty(
            "kotlin.native.internal.fullCrossDistEnabled",
            kotlinBuildProperties.stringProperty("kotlin.native.pathToDarwinDist").orNull != null
        )
    }

    commonBackendTestTask("test")
    // Windows-specific subset of `test` for pre-merge checks: only explicitly host-dependent tests.
    // All tests, including the rest of `test`, are run on Windows nightly, which reveals tests that should be tagged `host-dependent`.
    commonBackendTestTask("commonBackendTestOnWindows", tag = "host-dependent")

    testGenerator("org.jetbrains.kotlin.generators.tests.GenerateKlibNativeTestsWithPlatformLibsKt", generateTestsInBuildDirectory = true) {
        javaLauncher.set(project.getToolchainLauncherFor(JdkMajorVersion.JDK_11_0))
    }
}
